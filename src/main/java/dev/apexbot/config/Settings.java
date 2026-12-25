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

/** Moves values between JSON and the {@link Setting} fields of an object. */
final class Settings {
	private Settings() {
	}

	private static Map<String, Field> fields(final Class<?> type) {
		Map<String, Field> fields = new LinkedHashMap<>();
		for (Field field : type.getDeclaredFields()) {
			if (field.isAnnotationPresent(Setting.class)) {
				fields.put(field.getName().replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT), field);
			}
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
				if (!Config.isComment(name)) {
					problems.add(where + ": there is no setting " + name);
				}

				return;
			}

			try {
				field.set(target, convert(value, field));
			} catch (IllegalArgumentException e) {
				problems.add(where + ": " + name + " must be " + e.getMessage() + ", not " + value);
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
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

		Setting setting = field.getAnnotation(Setting.class);
		boolean whole = field.getType() == int.class;
		double number = value.isNumber() ? value.getAsDouble() : Double.NaN;
		// Written so that NaN fails too
		if (!(number >= setting.min() && number <= setting.max()) || whole && number != Math.rint(number)) {
			throw new IllegalArgumentException((whole ? "a whole number" : "a number") + " from " + trim(setting.min()) + " to " + trim(setting.max()));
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
		fields(source.getClass()).forEach((name, field) -> json.add(name, get(field, source)));
		return json;
	}

	private static JsonPrimitive get(final Field field, final Object source) {
		try {
			return field.get(source) instanceof Boolean value ? new JsonPrimitive(value) : new JsonPrimitive((Number)field.get(source));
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
