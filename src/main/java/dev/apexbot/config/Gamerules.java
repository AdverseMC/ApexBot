package dev.apexbot.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** A set of gamerule values. A bot has its own, which falls back to the one shared by all bots. */
public final class Gamerules {
	private static final String AUTOMATIC = "auto";

	private final @Nullable Gamerules parent;
	private final Runnable onChange;
	private final Map<Gamerule, @Nullable Boolean> values = new EnumMap<>(Gamerule.class);

	/** @param onChange called after every change */
	public Gamerules(final @Nullable Gamerules parent, final Runnable onChange) {
		this.parent = parent;
		this.onChange = onChange;
	}

	/** Null means automatic. */
	public @Nullable Boolean get(final Gamerule rule) {
		if (this.isSet(rule)) {
			return this.values.get(rule);
		}

		return this.parent != null ? this.parent.get(rule) : rule.defaultValue();
	}

	public boolean isSet(final Gamerule rule) {
		return this.values.containsKey(rule);
	}

	public void set(final Gamerule rule, final @Nullable Boolean value) {
		this.values.put(rule, value);
		this.onChange.run();
	}

	/** Forgets every value, so all rules go back to the shared or default ones. */
	public void reset() {
		this.values.clear();
		this.onChange.run();
	}

	/** Only the rules that were set. */
	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		this.values.forEach((rule, value) -> {
			if (value == null) {
				json.addProperty(rule.id(), AUTOMATIC);
			} else {
				json.addProperty(rule.id(), value);
			}
		});
		return json;
	}

	/** Skips rules that do not exist, and values that make no sense. */
	public void read(final JsonObject json) {
		json.asMap().forEach((id, value) -> {
			Gamerule rule = Gamerule.byId(id);
			if (rule != null && value instanceof JsonPrimitive primitive) {
				if (primitive.isBoolean()) {
					this.values.put(rule, primitive.getAsBoolean());
				} else if (rule.canBeAutomatic() && primitive.getAsString().equals(AUTOMATIC)) {
					this.values.put(rule, null);
				}
			}
		});
	}
}
