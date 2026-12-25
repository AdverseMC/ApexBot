package dev.apexbot.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Starts a category on the config screen: this {@link Setting} and all that follow, up to the next one with a group. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@interface Group {
	String value();

	/** The only combat modes it makes a difference in. Empty for all. */
	String[] modes() default {};

	/** False if these are about a bot as a whole. Then the config screen only offers them for all combat modes together. */
	boolean perMode() default true;
}
