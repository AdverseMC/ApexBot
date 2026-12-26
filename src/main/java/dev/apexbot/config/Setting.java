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

	/** The only combat modes it makes a difference in, if that is not the same for its whole {@link Group}. Empty for all. */
	String[] modes() default {};

	double min() default 0.0;

	/** The mod refuses anything above this. */
	double max() default NO_MAX;

	/**
	 * Where its slider ends, if more than that makes no sense but is still allowed. Higher numbers
	 * can still be typed in. Has to be given unless there is a {@link #max}.
	 */
	double slider() default NO_MAX;

	double NO_MAX = 1_000_000.0;
}
