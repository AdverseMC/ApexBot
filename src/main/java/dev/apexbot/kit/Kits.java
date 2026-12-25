package dev.apexbot.kit;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.apexbot.config.JsonFile;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.HolderLookup;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The kits people have made, by name. The mod comes with none. They are in a file shared by all worlds, which appears
 * with the first kit. It may be edited or replaced at any time: changes are picked up when a kit is next used.
 */
public final class Kits {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");

	private final JsonFile file;
	private final KitFormat format;
	/** Names keep the case they were made with, but any case finds them. */
	private final Map<String, Entry> kits = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

	/** Either a kit, or what is wrong with it. The original is kept, so that saving never loses a kit that cannot be read. */
	private record Entry(JsonElement json, @Nullable Kit kit, @Nullable String problem) {
	}

	public Kits(final Path path, final HolderLookup.Provider registries) {
		this.file = new JsonFile(path);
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
			json.asMap().forEach((name, kit) -> this.kits.put(name, this.parse(name, kit)));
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
		return this.save();
	}

	public Set<String> names() {
		this.refresh();
		return Collections.unmodifiableSet(this.kits.keySet());
	}
}
