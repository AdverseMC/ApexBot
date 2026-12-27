package dev.apexbot.kit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.StringReader;
import dev.apexbot.config.IconFile;
import dev.apexbot.config.JsonFile;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The kits people have made, by name. The mod comes with none. They are in a file shared by all worlds, which appears
 * with the first kit. It may be edited or replaced at any time: changes are picked up when a kit is next used.
 */
public final class Kits {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");

	/** Commands cannot read spaces, so to them "My sword" is Mysword. That is why both are the same kit. */
	static final Comparator<String> NAME_ORDER = Comparator.comparing(Kits::commandName, String.CASE_INSENSITIVE_ORDER);
	/** On the screen. Commands take longer ones too. */
	public static final int MAX_NAME_LENGTH = 32;
	private static final String DEFAULT_ICON = "minecraft:chest";

	private final JsonFile file;
	private final IconFile icons;
	private final KitFormat format;
	/** Names keep the spaces and the case they were made with, but are found without them. */
	private final Map<String, Entry> kits = new TreeMap<>(NAME_ORDER);

	/** Either a kit, or what is wrong with it. The original is kept, so that saving never loses a kit that cannot be read. */
	private record Entry(JsonElement json, @Nullable Kit kit, @Nullable String problem) {
	}

	public Kits(final Path path, final HolderLookup.Provider registries) {
		this.file = new JsonFile(path);
		this.icons = new IconFile(path.resolveSibling("kit_icons.json"), NAME_ORDER);
		this.format = new KitFormat(registries);
		this.refresh();
	}

	private void refresh() {
		if (!this.file.hasChanged()) {
			return;
		}

		JsonObject json = this.file.read();
		if (this.file.problem() != null) {
			// Probably a typo while editing, so carry on with the kits as they were
			return;
		}

		this.kits.clear();
		if (json != null) {
			json.asMap().forEach((name, kit) -> {
				String free = name;
				// Only if somebody has written two into the file that commands cannot tell apart
				while (this.kits.containsKey(free)) {
					free += "_2";
				}

				this.kits.put(free, this.parse(free, kit));
			});
			LOGGER.info("Loaded {} kits", this.kits.size());
		}
	}

	private Entry parse(final String name, final JsonElement json) {
		try {
			return new Entry(json, this.format.read(json), null);
		} catch (IllegalArgumentException e) {
			LOGGER.warn("Kit {} cannot be used, {}", name, e.getMessage());
			return new Entry(json, null, e.getMessage());
		}
	}

	private boolean save() {
		JsonObject json = new JsonObject();
		this.kits.forEach((name, entry) -> json.add(name, entry.json));
		return this.file.write(json);
	}

	/** Null if there is none, or it cannot be used, see {@link #problem(String)}. */
	public @Nullable Kit get(final String name) {
		this.refresh();
		Entry entry = this.kits.get(name);
		return entry == null ? null : entry.kit;
	}

	/** What is wrong with a kit that is in the file, or with the file itself. Null if nothing is. */
	public @Nullable String problem(final String name) {
		Entry entry = this.kits.get(name);
		return entry == null ? this.file.problem() : entry.problem;
	}

	public boolean contains(final String name) {
		this.refresh();
		return this.kits.containsKey(name);
	}

	/**
	 * Adds or replaces a kit.
	 *
	 * @return false if it could not be saved, so it will be gone after a restart
	 */
	public boolean put(final String name, final Kit kit) {
		this.refresh();
		this.kits.put(name, new Entry(this.format.write(kit), kit, null));
		return this.save();
	}

	/** @return false if this could not be saved */
	public boolean remove(final String name) {
		this.refresh();
		this.kits.remove(name);
		return this.icons.set(name, null) & this.save();
	}

	/**
	 * Gives a kit that is there another name, which nobody else has. The icon stays.
	 *
	 * @return false if this could not be saved
	 */
	public boolean rename(final String name, final String newName) {
		this.refresh();
		String icon = this.icons.get(name);
		this.kits.put(newName, this.kits.remove(name));
		return this.icons.set(name, null) & this.icons.set(newName, icon) & this.save();
	}

	/** Like {@link #rename}, but the old one stays too. */
	public boolean duplicate(final String name, final String newName) {
		this.refresh();
		this.kits.put(newName, this.kits.get(name));
		return this.icons.set(newName, this.icons.get(name)) & this.save();
	}

	/** The id of the item that stands for a kit: the one that was chosen, or else the first one in it. */
	public String icon(final String name) {
		String chosen = this.icons.get(name);
		Kit kit = this.get(name);
		if (chosen != null || kit == null) {
			return chosen != null ? chosen : DEFAULT_ICON;
		}

		return kit.items().stream().filter(item -> !item.isEmpty()).findFirst().map(item -> BuiltInRegistries.ITEM.getKey(item.getItem()).toString()).orElse(DEFAULT_ICON);
	}

	/** @return false if this could not be saved */
	public boolean setIcon(final String name, final String item) {
		return this.icons.set(name, item);
	}

	/** Whether commands can read it as one word, once the spaces are gone. */
	public static boolean isValidName(final String name) {
		String word = commandName(name);
		return !word.isEmpty() && name.equals(name.strip()) && name.length() <= MAX_NAME_LENGTH && word.chars().allMatch(c -> StringReader.isAllowedInUnquotedString((char)c));
	}

	/** How to type it in a command. */
	public static String commandName(final String name) {
		return name.replace(" ", "");
	}

	public static boolean isSameName(final String name, final String other) {
		return NAME_ORDER.compare(name, other) == 0;
	}

	public Set<String> names() {
		this.refresh();
		return Collections.unmodifiableSet(this.kits.keySet());
	}
}
