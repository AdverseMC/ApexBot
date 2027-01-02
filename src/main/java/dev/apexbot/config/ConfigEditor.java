package dev.apexbot.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Changes {@code config.json}, for the config screen. Nothing is written before {@link #save()}. As when it is edited by hand, only
 * what differs from the defaults ends up in the file, and comments and anything unknown in it stay.
 *
 * <p>If the world has bot settings of its own, these are in a second file, and everything else is still in the first.
 *
 * <p>For the file of a server somewhere else there is one of these on both sides: the server sends {@link #everythingSet()}, the
 * operator's game edits that, and sends back {@link #changes()} for the server to {@link #apply}.
 */
public final class ConfigEditor {
	/** The setting that turns the whole mod on and off. The menu has a button of its own for it. */
	public static final String ENABLED = "enabled";
	/** Instead of a mode or difficulty: applies to all of them. */
	public static final String ALL = Profiles.ALL;

	/** Where a value applies. */
	public record Place(String mode, String difficulty) {
		public static final Place EVERYWHERE = new Place(ALL, ALL);
	}

	/** One value in the file: which setting, by its name, and where. */
	public record Key(String setting, Place place) {
	}

	/** Null if the file is on a server somewhere else. */
	private final @Nullable JsonFile file;
	/** Null if the world has no bot settings of its own. */
	private final @Nullable JsonFile worldFile;
	/** What the first file says about the bots, which has to stay as it is. Only if there is a second one. */
	private JsonElement otherTuning = new JsonObject();
	/** Everything in the second file. */
	private JsonObject worldJson = new JsonObject();
	private final Profiles defaults = new Profiles(new JsonObject(), new LinkedHashSet<>());
	/** What is built in, by mode and difficulty, and for the server under {@link Place#EVERYWHERE}. */
	private final Map<Place, JsonObject> builtIn = new HashMap<>();
	private final List<SettingInfo> settings = Stream.of(ServerSettings.class, Options.class).flatMap(type -> Settings.all(type).stream()).toList();
	private JsonObject json;
	private @Nullable String problem;
	private Map<Key, String> saved;

	public ConfigEditor(final Path folder) {
		this(folder, null);
	}

	/** @param worldFolder of a world with bot settings of its own. Null if it has none */
	public ConfigEditor(final Path folder, final @Nullable Path worldFolder) {
		this(new JsonFile(folder.resolve(Config.FILE)), worldFolder == null ? null : new JsonFile(worldFolder.resolve(Config.FILE)));
		this.read();
	}

	private void read() {
		JsonObject read = this.file.read();
		this.problem = this.file.problem();
		if (read != null) {
			this.json = read;
		}

		if (this.worldFile != null) {
			JsonObject ofWorld = this.worldFile.read();
			this.problem = this.problem == null ? this.worldFile.problem() : this.problem;
			this.worldJson = ofWorld == null ? new JsonObject() : ofWorld;
			this.otherTuning = this.json.get(Config.TUNING) instanceof JsonElement tuning ? tuning : new JsonObject();
			this.json.add(Config.TUNING, this.worldJson.get(Config.TUNING) instanceof JsonObject tuning ? tuning : new JsonObject());
		}

		if (read != null || this.worldFile != null) {
			this.saved = this.everythingSet();
		}
	}

	/** For a file that is somewhere else, with what is set in it, and why it could not be read, or null. */
	public ConfigEditor(final Map<Key, String> values, final @Nullable String problem) {
		this((JsonFile)null, null);
		this.problem = problem;
		values.forEach((key, value) -> this.put(this.setting(key), key.place(), value));
		this.saved = this.everythingSet();
	}

	private ConfigEditor(final @Nullable JsonFile file, final @Nullable JsonFile worldFile) {
		this.builtIn.put(Place.EVERYWHERE, Settings.toJson(new ServerSettings()));
		for (String mode : this.modes()) {
			for (String level : this.difficulties()) {
				this.builtIn.put(new Place(mode, level), Settings.toJson(this.defaults.options(mode, level)));
			}
		}

		this.file = file;
		this.worldFile = worldFile;
		this.json = Config.template(this.defaults);
		this.saved = Map.of();
	}

	/** Another one for the same file, without any unsaved changes. */
	public ConfigEditor reopened() {
		if (this.file == null) {
			return new ConfigEditor(this.saved, this.problem);
		}

		ConfigEditor fresh = new ConfigEditor(this.file, this.worldFile);
		fresh.read();
		return fresh;
	}

	/** Whether what is set about the bots only counts in one world. */
	public boolean isOfWorld() {
		return this.worldFile != null;
	}

	/** Why the file could not be read, or null. Saving then replaces it, but keeps a copy. */
	public @Nullable String problem() {
		return this.problem;
	}

	/** In the order they belong in, with those of a group together. */
	public List<SettingInfo> settings() {
		return this.settings;
	}

	public List<String> modes() {
		return this.defaults.modes();
	}

	public List<String> difficulties() {
		return this.defaults.difficulties();
	}

	/** What is set for exactly this place, or null. */
	public @Nullable String own(final SettingInfo setting, final Place place) {
		JsonObject section = this.section(setting, place, false);
		if (section == null || !section.has(setting.name())) {
			return null;
		}

		try {
			return setting.read(section.get(setting.name()));
		} catch (IllegalArgumentException e) {
			// The mod skips it too
			return null;
		}
	}

	/** The values in use, by the places inside this one. */
	public Map<Place, String> values(final SettingInfo setting, final Place place) {
		return this.collect(setting, place, true);
	}

	/** The same without anything from the file. */
	public Map<Place, String> defaults(final SettingInfo setting, final Place place) {
		return this.collect(setting, place, false);
	}

	/** Places with a value of their own, which wins over what is set here. */
	public Map<Place, String> exceptions(final SettingInfo setting, final Place place) {
		Map<Place, String> exceptions = new LinkedHashMap<>();
		if (!setting.isForServer()) {
			List<Place> places = this.places();
			for (Place other : places.subList(places.indexOf(place) + 1, places.size())) {
				String own = this.own(setting, other);
				if (own != null && overlap(place, other) && !isHidden(setting, other)) {
					exceptions.put(other, own);
				}
			}
		}

		return exceptions;
	}

	/** @throws IllegalArgumentException if this value is not allowed. Then nothing changes. */
	public void set(final SettingInfo setting, final Place place, final String text) {
		String value = setting.read(setting.parse(text));
		this.reset(setting, place);
		// If it is that anyway, leave it out: then better defaults in a new version still arrive
		if (!this.values(setting, place).values().stream().allMatch(value::equals)) {
			this.put(setting, place, value);
		}
	}

	private void put(final SettingInfo setting, final Place place, final String text) {
		JsonPrimitive value = setting.parse(text);
		this.section(setting, place, true).add(setting.name(), value);
	}

	public boolean isModEnabled() {
		return this.values(this.setting(new Key(ENABLED, Place.EVERYWHERE)), Place.EVERYWHERE).containsValue("true");
	}

	public void enableMod(final boolean enabled) {
		this.set(this.setting(new Key(ENABLED, Place.EVERYWHERE)), Place.EVERYWHERE, String.valueOf(enabled));
	}

	/** Forgets what is set for exactly this place. */
	public void reset(final SettingInfo setting, final Place place) {
		for (Place other : this.places(setting)) {
			JsonObject section = other.equals(place) || isHidden(setting, other) && contains(place, other) ? this.section(setting, other, false) : null;
			if (section != null) {
				section.remove(setting.name());
			}
		}
	}

	/** Back to the defaults, for all modes and difficulties. The mod stays on or off. */
	public void resetAll() {
		boolean wasEnabled = this.isModEnabled();
		this.json = Config.template(this.defaults);
		this.enableMod(wasEnabled);
	}

	/** Whether {@link #resetAll} would do something. */
	public boolean hasAnySet() {
		return this.everythingSet().keySet().stream().anyMatch(key -> !key.setting().equals(ENABLED));
	}

	/** Also if the file is damaged, because saving repairs it. */
	public boolean hasUnsavedChanges() {
		return this.problem != null || !this.everythingSet().equals(this.saved);
	}

	/** What is different from when it was last saved. Empty: back to the default. */
	public Map<Key, Optional<String>> changes() {
		Map<Key, String> now = this.everythingSet();
		Map<Key, Optional<String>> changes = new LinkedHashMap<>();
		this.saved.keySet().stream().filter(key -> !now.containsKey(key)).forEach(key -> changes.put(key, Optional.empty()));
		now.entrySet().stream().filter(entry -> !entry.getValue().equals(this.saved.get(entry.getKey()))).forEach(entry -> changes.put(entry.getKey(), Optional.of(entry.getValue())));
		return changes;
	}

	/**
	 * Makes the {@link #changes()} of another editor here.
	 *
	 * @throws IllegalArgumentException if something in them is not allowed. Then do not save this one.
	 */
	public void apply(final Map<Key, Optional<String>> changes) {
		changes.forEach((key, value) -> {
			SettingInfo setting = this.setting(key);
			if (value.isPresent()) {
				this.put(setting, key.place(), value.get());
			} else {
				this.reset(setting, key.place());
			}
		});
	}

	/** Of what was last read or saved. Differs whenever something else is set, to notice that somebody else has changed the file. */
	public int revision() {
		return (this.problem + this.saved).hashCode();
	}

	/** Call when a server has saved this, with what {@link #everythingSet()} was when it was sent. There may be new changes since. */
	public void wasSaved(final Map<Key, String> values) {
		this.problem = null;
		this.saved = values;
	}

	/** @throws IllegalArgumentException if there is no such setting, or not there */
	private SettingInfo setting(final Key key) {
		return this.settings.stream()
			.filter(setting -> setting.name().equals(key.setting()) && this.places(setting).contains(key.place()))
			.findFirst().orElseThrow(() -> new IllegalArgumentException("there is no setting " + key.setting() + " for " + key.place().mode() + " " + key.place().difficulty()));
	}

	/** @return false if it could not be saved. The reason is in the log. */
	public boolean save() {
		if (this.file == null || !this.write()) {
			return false;
		}

		this.wasSaved(this.everythingSet());
		return true;
	}

	private boolean write() {
		if (this.worldFile == null) {
			return this.file.write(this.json);
		}

		JsonObject own = this.json.deepCopy();
		own.add(Config.TUNING, this.otherTuning);
		this.worldJson.add(Config.TUNING, this.json.get(Config.TUNING) instanceof JsonObject tuning ? tuning : new JsonObject());
		return this.worldFile.write(this.worldJson) && this.file.write(own);
	}

	/** Everything the file sets, apart from mistakes. */
	public Map<Key, String> everythingSet() {
		Map<Key, String> all = new LinkedHashMap<>();
		for (SettingInfo setting : this.settings) {
			for (Place place : this.places(setting)) {
				String own = this.own(setting, place);
				if (own != null) {
					all.put(new Key(setting.name(), place), own);
				}
			}
		}

		return all;
	}

	/** Where this setting can be set. */
	private List<Place> places(final SettingInfo setting) {
		return setting.isForServer() ? List.of(Place.EVERYWHERE) : this.places();
	}

	/** All there are. Where two overlap, the later one wins. */
	private List<Place> places() {
		return Stream.concat(Stream.of(ALL), this.modes().stream())
			.flatMap(mode -> Stream.concat(Stream.of(ALL), this.difficulties().stream()).map(level -> new Place(mode, level)))
			.toList();
	}

	/** The screen does not show what the file sets for one mode if it is about all of them. So that goes when something is set for all. */
	private static boolean isHidden(final SettingInfo setting, final Place place) {
		return setting.isGlobal() && !place.mode().equals(ALL);
	}

	/** Whether there are bots that both apply to. */
	private static boolean overlap(final Place one, final Place other) {
		return (one.mode().equals(ALL) || other.mode().equals(ALL) || one.mode().equals(other.mode()))
			&& (one.difficulty().equals(ALL) || other.difficulty().equals(ALL) || one.difficulty().equals(other.difficulty()));
	}

	private static boolean contains(final Place outer, final Place inner) {
		return (outer.mode().equals(ALL) || outer.mode().equals(inner.mode())) && (outer.difficulty().equals(ALL) || outer.difficulty().equals(inner.difficulty()));
	}

	private Map<Place, String> collect(final SettingInfo setting, final Place place, final boolean withFile) {
		if (setting.isForServer()) {
			String own = withFile ? this.own(setting, place) : null;
			return Map.of(Place.EVERYWHERE, own != null ? own : this.builtIn(setting, Place.EVERYWHERE));
		}

		return this.places().stream()
			.filter(inner -> !inner.mode().equals(ALL) && !inner.difficulty().equals(ALL) && contains(place, inner) && (!place.mode().equals(ALL) || setting.matters(inner.mode())))
			.collect(Collectors.toMap(inner -> inner, inner -> this.value(setting, inner, withFile), (one, other) -> one, LinkedHashMap::new));
	}

	/** For one mode and difficulty: the most specific value wins. */
	private String value(final SettingInfo setting, final Place place, final boolean withFile) {
		if (withFile) {
			for (Place outer : List.of(place, new Place(place.mode(), ALL), new Place(ALL, place.difficulty()), Place.EVERYWHERE)) {
				String own = this.own(setting, outer);
				if (own != null) {
					return own;
				}
			}
		}

		return this.builtIn(setting, place);
	}

	private String builtIn(final SettingInfo setting, final Place place) {
		return setting.read(this.builtIn.get(place).get(setting.name()));
	}

	/** The part of the file for this place. Null if there is none and it should not be created. */
	private @Nullable JsonObject section(final SettingInfo setting, final Place place, final boolean create) {
		List<String> path = setting.isForServer() ? List.of(Config.SERVER)
			: place.equals(Place.EVERYWHERE) ? List.of(Config.TUNING, ALL)
			: List.of(Config.TUNING, place.mode(), place.difficulty());
		JsonObject section = this.json;
		for (String name : path) {
			if (section.get(name) instanceof JsonObject inner) {
				section = inner;
			} else if (create) {
				JsonObject inner = new JsonObject();
				section.add(name, inner);
				section = inner;
			} else {
				return null;
			}
		}

		return section;
	}
}
