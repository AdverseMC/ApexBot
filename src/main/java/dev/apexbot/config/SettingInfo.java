package dev.apexbot.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Everything about one {@link Setting} but its value. Values are handled as text here, the way people write them: "13", "0.5", "true". */
public final class SettingInfo {
	private static final int SLIDER_STEPS = 100;
	private static final Pattern NUMBER = Pattern.compile("-?(\\d{1,9}(\\.\\d{0,9})?|\\.\\d{1,9})");

	private final String name;
	private final Field field;
	private final Setting setting;
	private final Group group;

	SettingInfo(final String name, final Field field, final Group group) {
		this.name = name;
		this.field = field;
		this.setting = field.getAnnotation(Setting.class);
		this.group = group;
	}

	/** As in {@code config.json}. */
	public String name() {
		return this.name;
	}

	public String label() {
		return this.setting.label();
	}

	public String explanation() {
		return this.setting.value();
	}

	/** What a higher or lower value changes. */
	public String effect() {
		return this.setting.effect();
	}

	public Unit unit() {
		return this.setting.unit();
	}

	public String group() {
		return this.group.value();
	}

	/** For the server as a whole, and so the same for every combat mode and difficulty. */
	public boolean isForServer() {
		return this.field.getDeclaringClass() == ServerSettings.class;
	}

	/** Whether it moves several numbers together, from slow to fast. */
	public boolean isDial() {
		return this.field.isAnnotationPresent(Dial.class);
	}

	/** Whether it matters in every combat mode. Then the config screen only offers it for all of them together. */
	public boolean isGlobal() {
		return this.isForServer() || this.group.modes().length == 0 && this.setting.modes().length == 0;
	}

	/** Whether it makes any difference in this combat mode. */
	boolean matters(final String mode) {
		return Stream.of(this.group.modes(), this.setting.modes()).allMatch(modes -> modes.length == 0 || List.of(modes).contains(mode));
	}

	/** Whether it makes sense to change it for this mode and difficulty. */
	public boolean belongsTo(final ConfigEditor.Place place) {
		if (this.isForServer()) {
			return place.equals(ConfigEditor.Place.EVERYWHERE);
		}

		return place.mode().equals(Profiles.ALL) || !this.isGlobal() && this.matters(place.mode());
	}

	public boolean isSwitch() {
		return this.field.getType() == boolean.class;
	}

	private boolean isWhole() {
		return this.field.getType() == int.class;
	}

	/** Which values are allowed, such as "a whole number from 1 to 20". */
	public String allowed() {
		if (this.isSwitch()) {
			return "true or false";
		}

		String kind = this.isWhole() ? "a whole number" : "a number";
		String min = text(BigDecimal.valueOf(this.setting.min()));
		return kind + " from " + min + " to " + text(BigDecimal.valueOf(this.setting.max()));
	}

	/** @throws IllegalArgumentException if this is not allowed */
	JsonPrimitive parse(final String text) {
		JsonPrimitive value;
		if (this.isSwitch()) {
			value = text.equals("true") || text.equals("false") ? new JsonPrimitive(text.equals("true")) : new JsonPrimitive(text);
		} else {
			String number = text.trim();
			value = NUMBER.matcher(number).matches() ? new JsonPrimitive(new BigDecimal(text(new BigDecimal(number)))) : new JsonPrimitive(text);
		}

		Settings.convert(value, this.field);
		return value;
	}

	/** @throws IllegalArgumentException if this is not allowed */
	String read(final JsonElement json) {
		Object value = Settings.convert(json, this.field);
		return value instanceof Number number ? text(new BigDecimal(number.toString())) : value.toString();
	}

	/** Without zeros at the end, and never as 1E+2. */
	static String text(final BigDecimal number) {
		return number.signum() == 0 ? "0" : number.stripTrailingZeros().toPlainString();
	}

	private BigDecimal sliderEnd() {
		return BigDecimal.valueOf(Math.min(this.setting.slider(), this.setting.max()));
	}

	/** Allowed, but more than makes sense in vanilla Minecraft. */
	public boolean isBeyondSlider(final String value) {
		return !this.isSwitch() && new BigDecimal(value).compareTo(this.sliderEnd()) > 0;
	}

	/** From where to where the slider goes, in words. */
	public String sliderRange() {
		return text(BigDecimal.valueOf(this.setting.min())) + " to " + text(this.sliderEnd());
	}

	/** With steps that are fine enough for these defaults. */
	public Slider slider(final Iterable<String> defaults) {
		BigDecimal min = BigDecimal.valueOf(this.setting.min());
		BigDecimal max = this.sliderEnd();
		BigDecimal step = powerOfTen(max.subtract(min).divide(BigDecimal.valueOf(SLIDER_STEPS)));
		for (String value : defaults) {
			while (new BigDecimal(value).remainder(step).signum() != 0) {
				step = step.movePointLeft(1);
			}
		}

		return new Slider(min, max, this.isWhole() ? step.max(BigDecimal.ONE) : step);
	}

	private static BigDecimal powerOfTen(final BigDecimal number) {
		return BigDecimal.ONE.scaleByPowerOfTen(number.precision() - number.scale() - 1);
	}

	/** A range in steps. Positions go from 0 to 1. */
	public record Slider(BigDecimal min, BigDecimal max, BigDecimal step) {
		public double position(final String value) {
			return Math.clamp((Double.parseDouble(value) - this.min.doubleValue()) / this.max.subtract(this.min).doubleValue(), 0.0, 1.0);
		}

		public String value(final double position) {
			// Multiples of the step, but the ends are always possible
			BigDecimal value = this.min.add(this.max.subtract(this.min).multiply(BigDecimal.valueOf(position)));
			return position >= 1.0 ? text(this.max) : this.round(value);
		}

		/** One step up or down from any value. */
		public String next(final String value, final boolean up) {
			return this.round(new BigDecimal(value).add(up ? this.step : this.step.negate()));
		}

		private String round(final BigDecimal value) {
			return text(value.divide(this.step, 0, RoundingMode.HALF_UP).multiply(this.step).max(this.min).min(this.max));
		}
	}
}
