package dev.apexbot.config;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** The items people have chosen to stand for their kits, moves or builds in the menu. In a file of their own, so that these themselves stay as they are. */
public final class IconFile {
	private final JsonFile file;
	private final Map<String, String> icons;

	/** @param nameOrder says which names are the same */
	public IconFile(final Path path, final Comparator<String> nameOrder) {
		this.file = new JsonFile(path);
		this.icons = new TreeMap<>(nameOrder);
	}

	private void refresh() {
		if (!this.file.hasChanged()) {
			return;
		}

		JsonObject json = this.file.read();
		this.icons.clear();
		if (json != null) {
			json.asMap().forEach((name, item) -> {
				if (item.isJsonPrimitive()) {
					this.icons.put(name, item.getAsString());
				}
			});
		}
	}

	/** The id of an item, or null if none was chosen. */
	public @Nullable String get(final String name) {
		this.refresh();
		return this.icons.get(name);
	}

	/**
	 * @param item null to forget it
	 * @return false if this could not be saved
	 */
	public boolean set(final String name, final @Nullable String item) {
		this.refresh();
		if (item == null && !this.icons.containsKey(name)) {
			return true;
		}

		this.icons.remove(name);
		if (item != null) {
			this.icons.put(name, item);
		}

		JsonObject json = new JsonObject();
		this.icons.forEach(json::addProperty);
		return this.file.write(json);
	}
}