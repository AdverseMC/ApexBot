package dev.apexbot.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Moves values between JSON and the public fields of an object. In JSON, their names are in snake_case. */
final class Settings {
	/** From older versions. Files that still have them are fine, but they do nothing. */
	private static final Set<String> REMOVED = Set.of("taught_move_frequency");

	private Settings() {
	}

	private static Map<String, Field> fields(final Class<?> type) {
		Map<String, Field> fields = new LinkedHashMap<>();
		for (Field field : type.getFields()) {
			fields.put(field.getName().replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT), field);
		}

		return fields;
	}

	/** In the order they are declared, each with the group it belongs to. */
	static List<SettingInfo> all(final Class<?> type) {
		List<SettingInfo> all = new ArrayList<>();
		Group group = null;
		for (Map.Entry<String, Field> field : fields(type).entrySet()) {
			Group next = field.getValue().getAnnotation(Group.class);
			group = next != null ? next : group;
			if (group == null) {
				throw new IllegalStateException(field.getKey() + " has no group");
			}

			all.add(new SettingInfo(field.getKey(), field.getValue(), group));
		}

		return all;
	}

	/** Skips every value that is wrong, and says why in {@code problems}. */
	static void apply(final Object target, final JsonObject json, final String where, final Collection<String> problems) {
		Map<String, Field> fields = fields(target.getClass());
		json.asMap().forEach((name, value) -> {
			Field field = fields.get(name);
			if (field == null) {
				if (!Config.isComment(name) && !REMOVED.contains(name)) {
					problems.add(where + ": there is no setting " + name);
				}

				return;
			}

			try {
				set(field, target, convert(value, field));
			} catch (IllegalArgumentException e) {
				problems.add(where + ": " + name + " must be " + e.getMessage() + ", not " + value);
			}
		});
	}

	/** @throws IllegalArgumentException saying what it should have been */
	static Object convert(final JsonElement json, final Field field) {
		JsonPrimitive value = json instanceof JsonPrimitive primitive ? primitive : new JsonPrimitive("");
		if (field.getType() == boolean.class) {
			if (!value.isBoolean()) {
				throw new IllegalArgumentException("true or false");
			}

			return value.getAsBoolean();
		}

		// Without limits for the numbers players never see
		Setting setting = field.getAnnotation(Setting.class);
		double min = setting != null ? setting.min() : 0.0;
		double max = setting != null ? setting.max() : Setting.NO_MAX;
		boolean whole = field.getType() == int.class;
		double number = value.isNumber() ? value.getAsDouble() : Double.NaN;
		// Written so that NaN fails too
		if (!(number >= min && number <= max) || whole && number != Math.rint(number)) {
			throw new IllegalArgumentException((whole ? "a whole number" : "a number") + " from " + trim(min) + " to " + trim(max));
		}

		if (whole) {
			return (int)number;
		}

		return number;
	}

	private static Number trim(final double number) {
		if (number == Math.rint(number)) {
			return (long)number;
		}

		return number;
	}

	static JsonObject toJson(final Object source) {
		JsonObject json = new JsonObject();
		fields(source.getClass()).forEach((name, field) -> json.add(name, get(field, source) instanceof Boolean value ? new JsonPrimitive(value) : new JsonPrimitive((Number)get(field, source))));
		return json;
	}

	static Object get(final Field field, final Object source) {
		try {
			return field.get(source);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Rounds if the field is a whole number. */
	static void set(final Field field, final Object target, final Object value) {
		try {
			field.set(target, field.getType() == int.class ? (Object)(int)Math.round(((Number)value).doubleValue()) : value);
		} catch (IllegalAccessException e) {
			throw new IllegalStateException(e);
		}
	}

	static Map<String, String> explanations(final Class<?> type) {
		Map<String, String> explanations = new LinkedHashMap<>();
		fields(type).forEach((name, field) -> explanations.put(name, field.getAnnotation(Setting.class).value()));
		return explanations;
	}
}
