package dev.apexbot.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;

/** What was chosen about the Apprentice, for all worlds or for one. */
public final class ApprenticeRules {
	private JsonFile file;
	private final Map<ApprenticeRule, Boolean> values = new EnumMap<>(ApprenticeRule.class);

	/** @param path where it is remembered */
	public ApprenticeRules(final Path path) {
		this.open(path);
	}

	/** Goes on with another file, or reads the same one again. */
	public void open(final Path path) {
		this.file = new JsonFile(path);
		JsonObject json = this.file.read();
		for (ApprenticeRule rule : ApprenticeRule.values()) {
			boolean isKnown = json != null && json.get(rule.id()) instanceof JsonPrimitive value && value.isBoolean();
			this.values.put(rule, isKnown ? json.get(rule.id()).getAsBoolean() : rule.defaultValue());
		}
	}

	public boolean isOn(final ApprenticeRule rule) {
		return this.values.get(rule);
	}

	/** @return false if it could not be saved. The reason is in the log. */
	public boolean set(final Map<ApprenticeRule, Boolean> changes) {
		this.values.putAll(changes);
		JsonObject json = new JsonObject();
		this.values.forEach((rule, value) -> json.addProperty(rule.id(), value));
		return this.file.write(json);
	}
}
