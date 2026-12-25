package dev.apexbot.config;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** What the number of a {@link Setting} counts. */
public enum Unit {
	NONE,
	/** 20 per second. */
	TICKS,
	BLOCKS,
	/** Half hearts. */
	HEALTH,
	/** From 0 to 1: a chance, or a part of something. */
	SHARE;

	/** The number in words, such as "30 ticks (1.5 seconds)". */
	public String describe(final String number) {
		return switch (this) {
			case NONE -> number;
			case TICKS -> number + " ticks (" + times(number, "0.05") + " seconds)";
			case BLOCKS -> number + " blocks";
			case HEALTH -> number + " health (" + times(number, "0.5") + " hearts)";
			case SHARE -> number + " (" + times(number, "100") + "%)";
		};
	}

	/** The same as people think of it, and short enough for a slider: "1.5 s". */
	public String describeBriefly(final String number) {
		return switch (this) {
			case NONE -> number;
			case TICKS -> times(number, "0.05") + " s";
			case BLOCKS -> number + " blocks";
			case HEALTH -> times(number, "0.5") + " hearts";
			case SHARE -> times(number, "100") + "%";
		};
	}

	private static String times(final String number, final String factor) {
		return SettingInfo.text(new BigDecimal(number).multiply(new BigDecimal(factor)).setScale(2, RoundingMode.HALF_UP));
	}
}
