package dev.apexbot.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/** Which items are junk for bots and which are not, for all worlds or for one. Only what somebody has chosen: about all others, the bots decide themselves. */
public final class JunkRules {
	private static final String JUNK = "junk";
	private static final String KEEP = "keep";

	private JsonFile file;
	/** By the ids of the items. True means junk. */
	private final Map<String, Boolean> values = new TreeMap<>();

	/** @param path where it is remembered */
	public JunkRules(final Path path) {
		this.open(path);
	}

	/** Goes on with another file, or reads the same one again. */
	public void open(final Path path) {
		this.file = new JsonFile(path);
		this.read();
	}

	/** Only if somebody has edited the file. */
	public void reload() {
		if (this.file.hasChanged()) {
			this.read();
		}
	}

	private void read() {
		this.values.clear();
		JsonObject json = this.file.read();
		if (json != null) {
			json.asMap().forEach((id, value) -> {
				String text = value instanceof JsonPrimitive ? value.getAsString() : "";
				if (text.equalsIgnoreCase(JUNK) || text.equalsIgnoreCase(KEEP)) {
					// As in commands, Minecraft's own items need no more than their name
					this.values.put(id.contains(":") ? id : "minecraft:" + id, text.equalsIgnoreCase(JUNK));
				}
			});
		}
	}

	/** True if it is junk, false if bots have to keep it, and null if nobody has chosen. */
	public @Nullable Boolean get(final String id) {
		return this.values.get(id);
	}

	public boolean isEmpty() {
		return this.values.isEmpty();
	}

	public Map<String, Boolean> all() {
		return Collections.unmodifiableMap(this.values);
	}

	/** @param changes nothing means that bots decide again @return false if it could not be saved. The reason is in the log. */
	public boolean set(final Map<String, Optional<Boolean>> changes) {
		changes.forEach((id, value) -> value.ifPresentOrElse(isJunk -> this.values.put(id, isJunk), () -> this.values.remove(id)));
		JsonObject json = new JsonObject();
		this.values.forEach((id, isJunk) -> json.addProperty(id, isJunk ? JUNK : KEEP));
		return this.file.write(json);
	}
}
