package dev.apexbot.gui;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.config.JsonFile;
import net.fabricmc.loader.api.FabricLoader;

/** {@code menu.json}: what was chosen on the {@link CustomizeScreen} about the menu itself, and what is drawn over the game. */
final class MenuFile {
	private static final JsonFile FILE = new JsonFile(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("menu.json"));

	private MenuFile() {
	}

	/** Empty if nothing was chosen. */
	static String get(final String key) {
		JsonObject json = FILE.read();
		return json != null && json.get(key) instanceof JsonPrimitive value ? value.getAsString() : "";
	}

	static void set(final String key, final String value) {
		JsonObject known = FILE.read();
		JsonObject json = known == null ? new JsonObject() : known;
		json.addProperty(key, value);
		FILE.write(json);
	}
}
