package dev.apexbot.world;

import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** What a world can have of its own. Anything else is about the person or the computer, such as the look of the menu, and never gets into a world. */
public enum Kind {
	KITS("kit", "kits"),
	MOVES("move", "moves"),
	BUILDS("build", "builds"),
	/** How good bots are, how new practice bots are set up, and the Apprentice. They only exist as a whole. */
	SETTINGS("settings", "settings");

	private final String one;
	private final String several;

	Kind(final String one, final String several) {
		this.one = one;
		this.several = several;
	}

	/** For commands. */
	public String id() {
		return this.several;
	}

	/** Such as "3 kits", or "settings". */
	public String describe(final int count) {
		return this == SETTINGS ? this.several : count + " " + (count == 1 ? this.one : this.several);
	}

	/** Null if there is none. */
	public static @Nullable Kind byId(final String id) {
		for (Kind kind : values()) {
			if (kind.several.equals(id.toLowerCase(Locale.ROOT))) {
				return kind;
			}
		}

		return null;
	}
}
