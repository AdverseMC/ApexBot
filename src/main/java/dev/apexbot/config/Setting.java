package dev.apexbot.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** A number or switch that can be changed in {@code config.json}, by the name of its field in snake_case, and on the config screen. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@interface Setting {
	/** Its name on the config screen. */
	String label();

	/** What it does, for whoever edits the file. */
	String value();

	/** What a higher or lower value changes, for the config screen. */
	String effect();

	Unit unit() default Unit.NONE;

	double min() default 0.0;

	/** The mod refuses anything above this. */
	double max() default NO_MAX;

	/**
	 * Where its slider ends: what vanilla Minecraft allows, such as 20 health, or for times, where more makes no sense. Higher numbers
	 * can still be typed in. Has to be given unless there is a {@link #max}.
	 */
	double slider() default NO_MAX;

	double NO_MAX = 1_000_000.0;
}
