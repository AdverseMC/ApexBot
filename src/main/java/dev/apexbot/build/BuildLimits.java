package dev.apexbot.build;

import dev.apexbot.text.Paint;
import java.util.Locale;

/** How big a build can be, and what to warn about before that. The numbers come from measuring builds of up to a million blocks. */
public final class BuildLimits {
	/** Without air. */
	public static final int MAX_BLOCKS = 1_000_000;
	/** Including air. It needs no memory, but saving looks at all of it at once. */
	public static final int MAX_VOLUME = 10_000_000;
	/** From here on, the game stands still for a moment when it is saved or started. */
	private static final int BIG = 100_000;
	private static final int BIG_VOLUME = 1_000_000;
	/** What the game takes by itself, roughly. */
	private static final long MEMORY_OF_GAME = 1536L << 20;
	/** Saved, and while it is being built. That is half of it, the rest is room for everything in between. */
	private static final long MEMORY_PER_BLOCK = 1024L;

	private BuildLimits() {
	}

	/** Such as 1,000,000. */
	public static String number(final long number) {
		return String.format(Locale.ROOT, "%,d", number);
	}

	/** For something that is selected, but not saved yet. Empty if there is nothing to warn about. */
	public static String warning(final Selection selection) {
		if (selection.volume() > MAX_VOLUME) {
			return ". " + Paint.warning("Too big to save: at most " + number(MAX_VOLUME) + " blocks, including air");
		}

		return selection.volume() < BIG_VOLUME ? "" : stutters();
	}

	/** For a saved build. Empty if there is nothing to warn about. */
	public static String warning(final Build build) {
		return warning(build.blocks().size(), Runtime.getRuntime().maxMemory());
	}

	/** @param memory how much the game may use, in bytes */
	public static String warning(final int blocks, final long memory) {
		if (blocks < BIG) {
			return "";
		}

		long needed = MEMORY_OF_GAME + blocks * MEMORY_PER_BLOCK;
		return memory >= needed ? stutters() : ". " + Paint.warning("Not enough ram allocated! This needs about " + gigabytes(needed) + ", and the game has " + gigabytes(memory));
	}

	private static String stutters() {
		return ". " + Paint.caution("Choosing this much may cause stutters for a while");
	}

	private static String gigabytes(final long bytes) {
		return String.format(Locale.ROOT, "%.1f GB", bytes / (double)(1L << 30));
	}
}
