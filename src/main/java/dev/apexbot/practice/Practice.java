package dev.apexbot.practice;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Everything that can be practised against a bot made for it. Each has a box on the Practice page, in this order. To add one, give it an entry here,
 * what its bot carries at first in {@link PracticeSetup}, and what it does in {@link dev.apexbot.ai.Drill}.
 */
public enum Practice {
	STUN_SLAM(
		"Stun slam", "Stunslammer", "minecraft:netherite_axe", "The Stunslammer always holds a shield up", "Always holds up its shield. Fall towards it, disable the shield with an axe, and hit with the mace right after.",
		"After each hit, you read above your hotbar how many hearts it takes through its armor, whether it was a stun slam, or that the shield has blocked it. The number does not depend on how much health the bot has left or whether it can die.",
		List.of(
			PracticeSetting.SHIELD_DELAY, PracticeSetting.EXPLOSION_RESISTANCE, PracticeSetting.KNOCKBACK_RESISTANCE, PracticeSetting.HEALTH, PracticeSetting.LOOKS_AT_YOU, PracticeSetting.MOVES, PracticeSetting.SNEAKS,
			PracticeSetting.RETURNS, PracticeSetting.HEALS, PracticeSetting.CANNOT_DIE, PracticeSetting.COMES_BACK, PracticeSetting.KEEPS_ITEMS, PracticeSetting.REPORTS_HITS
		)
	),
	/** Not called COMBO, because nobody could tell its id from the name of its first bot. */
	COMBOS(
		"Combo", "Combo", "minecraft:diamond_sword", "Combo runs at you and never hits back", "Runs at you and never hits back. Keep hitting it, so that it does not get to you. The hit report counts your hits.",
		"After each hit, you read above your hotbar how many hits your combo has. Once it is over, you read how long it was, and your longest one since the bot was spawned.",
		List.of(
			PracticeSetting.RUNS_AT_YOU, PracticeSetting.FOLLOW_DISTANCE, PracticeSetting.MOVES, PracticeSetting.JUMPS, PracticeSetting.COMBO_TIME, PracticeSetting.HEALTH, PracticeSetting.HEALS, PracticeSetting.CANNOT_DIE,
			PracticeSetting.COMES_BACK, PracticeSetting.KEEPS_ITEMS, PracticeSetting.REPORTS_HITS
		)
	);

	private final String label;
	private final String botName;
	private final String icon;
	private final String summary;
	private final String explanation;
	private final String reportExplanation;
	private final List<PracticeSetting> settings;

	Practice(
		final String label, final String botName, final String icon, final String summary, final String explanation, final String reportExplanation, final List<PracticeSetting> settings
	) {
		this.label = label;
		this.botName = botName;
		this.icon = icon;
		this.summary = summary;
		this.explanation = explanation;
		this.reportExplanation = reportExplanation;
		this.settings = settings;
	}

	/** In files and commands. Commands also take the names of bots, so it has to be different from those, and not only in upper and lower case. */
	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	public String label() {
		return this.label;
	}

	/** Of its first bot. The others have a number behind it. No two have the same, and it is short enough for that. */
	public String botName() {
		return this.botName;
	}

	/** The id of an item. */
	public String icon() {
		return this.icon;
	}

	/** Short, because there is little room for it. */
	public String summary() {
		return this.summary;
	}

	public String explanation() {
		return this.explanation;
	}

	/** What one of its settings does. Each practice has a hit report of its own. */
	public String explanation(final PracticeSetting setting) {
		return setting == PracticeSetting.REPORTS_HITS ? this.reportExplanation : setting.explanation();
	}

	/** What can be changed about the bot. */
	public List<PracticeSetting> settings() {
		return this.settings;
	}

	public static @Nullable Practice byId(final String id) {
		return Arrays.stream(values()).filter(practice -> practice.id().equalsIgnoreCase(id)).findFirst().orElse(null);
	}
}
