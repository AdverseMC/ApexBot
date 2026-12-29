package dev.apexbot.config;

import org.jspecify.annotations.Nullable;

/** Something the menu shows as a box with a toggle. */
public interface Toggle {
	/** Its name in files and commands. */
	String id();

	/** The heading it is under in the menu. */
	String group();

	/** What the menu calls it. */
	String label();

	String explanation();

	/** What is different once it is turned off. */
	String whenOff();

	/** Null means automatic. */
	@Nullable Boolean defaultValue();

	default boolean canBeAutomatic() {
		return this.defaultValue() == null;
	}
}
