package dev.apexbot.practice;

import java.util.Arrays;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** What can be changed about the bots of the Practice page, in the order of the menu. Every value is a whole number. For those that are only on or off, it is 1 or 0. */
public enum PracticeSetting {
	SHIELD_DELAY("Shield delay", Unit.SECONDS, 0, 200, 5, 100, "minecraft:shield", "", "How long it waits with its shield after an axe has disabled it. In the game, that is 5 seconds. After that, a shield always takes another quarter of a second until it blocks."),
	EXPLOSION_RESISTANCE("Explosion resistance", Unit.PERCENT, 0, 100, 5, 0, "minecraft:wind_charge", "", "How much less explosions push it, such as those of wind charges and Wind Burst. At 100%, they do not push it at all."),
	KNOCKBACK_RESISTANCE("Knockback resistance", Unit.PERCENT, 0, 100, 5, 0, "minecraft:netherite_chestplate", "", "How much less hits push it, on top of what its armor does."),
	HEALTH("Health", Unit.HEARTS, 1, 50, 1, 10, "minecraft:apple", "", "How many hearts it has. Players have 10."),
	RUNS_AT_YOU("Runs at you", true, "minecraft:golden_boots", "Like a real opponent", "It sprints towards the closest player, also right after a hit. Otherwise it stays where it is, and only looks at you."),
	FOLLOW_DISTANCE("Follows you up to", Unit.BLOCKS, 4, 32, 1, 16, "minecraft:lead", "", "If you are further away than this, it stops running at you, and waits where it is."),
	COMBO_TIME("Combo ends after", Unit.SECONDS, 10, 40, 2, 20, "minecraft:clock", "", "The longest break between two of your hits. If you take longer, the combo is over, and your next hit is the first of a new one."),
	LOOKS_AT_YOU("Looks at you", true, "minecraft:ender_eye", "Always turns to you", "It keeps turning to the closest player, so that its shield is always in your way. Otherwise it keeps looking where it does, and you can get behind the shield."),
	MOVES("Moves", false, "minecraft:leather_boots", "From side to side", "It walks from side to side, which makes it harder to hit."),
	JUMPS("Jumps", false, "minecraft:rabbit_foot", "Now and then", "It jumps every now and then, so that you have to time your hits differently."),
	SNEAKS("Sneaks", false, "minecraft:iron_boots", "Always", "It sneaks all the time."),
	RETURNS("Returns", true, "minecraft:compass", "Walks back to its place", "If it was pushed away, it walks back to its place after two seconds."),
	HEALS("Heals", true, "minecraft:golden_apple", "Between your tries", "It has all its health again once nobody has hit it for three seconds. Only matters if it can die."),
	CANNOT_DIE("Cannot die", true, "minecraft:totem_of_undying", "Takes no damage", "It has endless Resistance 255 without particles, so hits only push it. Only the void and /kill still kill it."),
	COMES_BACK("Comes back", true, "minecraft:respawn_anchor", "After it has died", "When it dies, a new one appears in the same place a second later."),
	KEEPS_ITEMS("Keeps its items", true, "minecraft:chest", "Nothing wears out", "Its items do not wear out, and what it uses up is replaced at once, such as a totem."),
	REPORTS_HITS("Hit report", true, "minecraft:spyglass", "Says what your hit did", "After each hit, you read above your hotbar what it did.");

	/** How a value is shown. */
	private enum Unit {
		/** The value is in ticks. */
		SECONDS,
		PERCENT,
		HEARTS,
		BLOCKS,
		SWITCH
	}

	private static final int TICKS_PER_SECOND = 20;

	private final String label;
	private final Unit unit;
	private final int min;
	private final int max;
	private final int step;
	private final int atFirst;
	private final String icon;
	private final String text;
	private final String explanation;

	PracticeSetting(
		final String label, final Unit unit, final int min, final int max, final int step, final int atFirst, final String icon, final String text, final String explanation
	) {
		this.label = label;
		this.unit = unit;
		this.min = min;
		this.max = max;
		this.step = step;
		this.atFirst = atFirst;
		this.icon = icon;
		this.text = text;
		this.explanation = explanation;
	}

	PracticeSetting(final String label, final boolean isOnAtFirst, final String icon, final String text, final String explanation) {
		this(label, Unit.SWITCH, 0, 1, 1, isOnAtFirst ? 1 : 0, icon, text, explanation);
	}

	/** In files and commands. */
	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	public String label() {
		return this.label;
	}

	/** Whether it is only on or off. */
	public boolean isSwitch() {
		return this.unit == Unit.SWITCH;
	}

	public int min() {
		return this.min;
	}

	public int max() {
		return this.max;
	}

	/** From one value of the slider to the next. */
	public int step() {
		return this.step;
	}

	public int defaultValue() {
		return this.atFirst;
	}

	/** The id of an item. */
	public String icon() {
		return this.icon;
	}

	/** A few words below the name of a switch. */
	public String text() {
		return this.text;
	}

	public String explanation() {
		return this.explanation;
	}

	/** The closest one that is allowed. */
	public int clamp(final int value) {
		return Math.clamp(value, this.min, this.max);
	}

	/** For people. */
	public String show(final int value) {
		return switch (this.unit) {
			case SECONDS -> String.format(Locale.ROOT, "%.2f s", (double)value / TICKS_PER_SECOND);
			case PERCENT -> value + "%";
			case HEARTS -> value + (value == 1 ? " heart" : " hearts");
			case BLOCKS -> value + (value == 1 ? " block" : " blocks");
			case SWITCH -> value == 0 ? "off" : "on";
		};
	}

	/** What may be typed in a command, such as "0 to 10 seconds". */
	public String range() {
		return switch (this.unit) {
			case SECONDS -> seconds(this.min) + " to " + seconds(this.max) + " seconds";
			case PERCENT -> this.min + " to " + this.max + " percent";
			case HEARTS -> this.min + " to " + this.max + " hearts";
			case BLOCKS -> this.min + " to " + this.max + " blocks";
			case SWITCH -> "true or false";
		};
	}

	/** Without needless zeros, such as "0.5" or "10". */
	private static String seconds(final int ticks) {
		return ticks % TICKS_PER_SECOND == 0 ? String.valueOf(ticks / TICKS_PER_SECOND) : String.valueOf((double)ticks / TICKS_PER_SECOND);
	}

	/** Reads what somebody typed in a command. Null if it makes no sense or is not allowed. */
	public @Nullable Integer parse(final String typed) {
		if (this.isSwitch()) {
			return typed.equalsIgnoreCase("true") ? Integer.valueOf(1) : typed.equalsIgnoreCase("false") ? Integer.valueOf(0) : null;
		}

		if (!typed.matches("[0-9]{1,6}(\\.[0-9]{1,6})?")) {
			return null;
		}

		int value = (int)Math.round(Double.parseDouble(typed) * (this.unit == Unit.SECONDS ? TICKS_PER_SECOND : 1));
		return value == this.clamp(value) ? Integer.valueOf(value) : null;
	}

	public static @Nullable PracticeSetting byId(final String id) {
		return Arrays.stream(values()).filter(setting -> setting.id().equalsIgnoreCase(id)).findFirst().orElse(null);
	}
}
