package dev.apexbot.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What the server's admin wants different from the defaults. {@code config.json} only holds the differences, so better
 * defaults in a new version of the mod still arrive. {@code config-defaults.json}, written anew at every start, has the same
 * layout and lists everything there is, with explanations.
 */
public final class Config {
	public static final String FILE = "config.json";
	public static final String TUNING = "tuning";
	static final String SERVER = "server";
	private static final String EXPLANATIONS = "explanations";
	private static final String HELP = "_help";
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");

	private final Path folder;
	private final JsonFile file;
	/** Of a world with bot settings of its own. Null if it has none. */
	private @Nullable Path worldFolder;
	private ServerSettings server = new ServerSettings();
	private Profiles profiles;
	private List<String> problems = List.of();

	public Config(final Path folder) {
		this.folder = folder;
		new JsonFile(folder.resolve("config-defaults.json")).write(defaults());
		this.file = new JsonFile(folder.resolve(FILE));
		this.use(new JsonObject());
		if (this.file.exists()) {
			this.reload();
		} else {
			this.file.write(template(this.profiles));
		}
	}

	/** Takes effect with {@link #reload()}. @param newWorldFolder for a world with bot settings of its own, which then count instead. Null if it has none */
	public void useWorld(final @Nullable Path newWorldFolder) {
		this.worldFolder = newWorldFolder;
	}

	/** Whether the world has bot settings of its own. */
	public boolean isOfWorld() {
		return this.worldFolder != null;
	}

	/**
	 * Reads the file again. Whatever is wrong in it is skipped, and if it cannot be read at all, everything stays as it was.
	 * The file itself is never changed.
	 *
	 * @return what was wrong
	 */
	public List<String> reload() {
		JsonObject json = this.file.read();
		String problem = this.file.problem();
		if (problem == null && this.worldFolder != null) {
			JsonFile ofWorld = new JsonFile(this.worldFolder.resolve(FILE));
			JsonObject worldJson = ofWorld.read();
			problem = ofWorld.problem();
			json = json == null ? new JsonObject() : json;
			json.add(TUNING, worldJson == null || worldJson.get(TUNING) == null ? new JsonObject() : worldJson.get(TUNING));
		}

		if (problem != null) {
			this.problems = List.of(problem);
		} else {
			this.use(json == null ? new JsonObject() : json);
		}

		this.problems.forEach(found -> LOGGER.warn("In config.json: {}", found));
		return this.problems;
	}

	private void use(final JsonObject json) {
		// The same mistake is found once for every profile it applies to
		Set<String> found = new LinkedHashSet<>();
		ServerSettings newServer = new ServerSettings();
		Settings.apply(newServer, section(json, SERVER, "", found), SERVER, found);
		this.server = newServer;
		this.profiles = new Profiles(section(json, TUNING, "", found), found);
		reportUnknown(json, Set.of(SERVER, TUNING, EXPLANATIONS), "the file", "section", found);
		this.problems = List.copyOf(found);
	}

	/** Whether the mod should do anything. For when there is no config, because it does not. */
	public static boolean isEnabled(final Path folder) {
		JsonObject json = new JsonFile(folder.resolve(FILE)).read();
		ServerSettings settings = new ServerSettings();
		if (json != null) {
			// What is wrong in it is reported when it is read for real
			Settings.apply(settings, section(json, SERVER, "", new LinkedHashSet<>()), SERVER, new LinkedHashSet<>());
		}

		return settings.enabled;
	}

	public ServerSettings server() {
		return this.server;
	}

	public Profiles profiles() {
		return this.profiles;
	}

	/** What was wrong in the file when it was last read. */
	public List<String> problems() {
		return this.problems;
	}

	/** Reads the file anew, to change it. What is saved is only used after {@link #reload()}. */
	public ConfigEditor editor() {
		return new ConfigEditor(this.folder, this.worldFolder);
	}

	/** The same wherever the mod has the same settings and defaults. */
	public static int fingerprint() {
		JsonObject defaults = defaults();
		defaults.remove(EXPLANATIONS);
		return defaults.toString().hashCode();
	}

	/** Every setting there is, with what it does. */
	public static Map<String, String> explanations() {
		Map<String, String> all = new LinkedHashMap<>(Settings.explanations(ServerSettings.class));
		all.putAll(Settings.explanations(Options.class));
		return all;
	}

	/** The value a setting has now, by the place it applies to: {@code server}, or a mode and difficulty. */
	public Map<String, String> values(final String setting) {
		Map<String, String> values = new LinkedHashMap<>();
		JsonElement value = Settings.toJson(this.server).get(setting);
		if (value != null) {
			values.put(SERVER, value.getAsString());
		}

		for (String mode : this.profiles.modes()) {
			for (String difficulty : this.profiles.difficulties()) {
				value = Settings.toJson(this.profiles.options(mode, difficulty)).get(setting);
				if (value != null) {
					values.put(mode + " " + difficulty, value.getAsString());
				}
			}
		}

		return values;
	}

	// ---- What the files look like ----

	private static JsonObject defaults() {
		JsonObject explanations = new JsonObject();
		explanations().forEach(explanations::addProperty);
		JsonObject tuning = new JsonObject();
		Profiles profiles = new Profiles(new JsonObject(), new LinkedHashSet<>());
		for (String mode : profiles.modes()) {
			JsonObject levels = new JsonObject();
			profiles.difficulties().forEach(level -> levels.add(level, Settings.toJson(profiles.options(mode, level))));
			tuning.add(mode, levels);
		}

		JsonObject json = new JsonObject();
		json.addProperty(HELP, "All settings and their defaults, to look up. Changes here do nothing: copy what you want to change to the same place in config.json. "
			+ "Speeds and the like go from 0 to 100, where easy bots have 25, medium 50, hard 75 and extreme 100. Times are in ticks (20 per second), distances in blocks, health in half hearts.");
		json.add(EXPLANATIONS, explanations);
		json.add(SERVER, Settings.toJson(new ServerSettings()));
		json.add(TUNING, tuning);
		return json;
	}

	static JsonObject template(final Profiles profiles) {
		JsonObject tuning = new JsonObject();
		JsonObject forAllModes = new JsonObject();
		profiles.difficulties().forEach(level -> forAllModes.add(level, new JsonObject()));
		tuning.add(Profiles.ALL, forAllModes);
		for (String mode : profiles.modes()) {
			JsonObject levels = new JsonObject();
			levels.add(Profiles.ALL, new JsonObject());
			profiles.difficulties().forEach(level -> levels.add(level, new JsonObject()));
			tuning.add(mode, levels);
		}

		JsonObject json = new JsonObject();
		json.addProperty(HELP, "Put only what you want to change here. config-defaults.json lists and explains every setting. "
			+ "A mode and difficulty beats all. Then run /apexbot config reload.");
		json.add(SERVER, new JsonObject());
		json.add(TUNING, tuning);
		return json;
	}

	static boolean isComment(final String name) {
		return name.startsWith("_");
	}

	/** An empty section if it is missing, or not a section. */
	static JsonObject section(final JsonObject json, final String name, final String where, final Collection<String> problems) {
		JsonElement section = json.get(name);
		if (section instanceof JsonObject object) {
			return object;
		} else if (section != null) {
			problems.add((where.isEmpty() ? "" : where + ".") + name + " must be a section in { }");
		}

		return new JsonObject();
	}

	static void reportUnknown(final JsonObject json, final Set<String> known, final String where, final String kind, final Collection<String> problems) {
		for (String name : json.keySet()) {
			if (!known.contains(name) && !name.equals(Profiles.ALL) && !isComment(name)) {
				problems.add(where + ": there is no " + kind + " " + name);
			}
		}
	}
}
