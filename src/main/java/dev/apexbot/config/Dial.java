package dev.apexbot.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** On a percentage in {@link Options} that moves several numbers together, along a {@link Ladder}. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
@interface Dial {
	/** The fields of {@link Tuning} it moves. If two dials move the same one, the higher dial counts. */
	String[] value();
}
