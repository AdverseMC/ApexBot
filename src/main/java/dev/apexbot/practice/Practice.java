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
		"Stun slam", "Stunslammer", "minecraft:mace", "The Stunslammer always holds a shield up", "Always holds up its shield. Fall towards it, disable the shield with an axe, and hit with the mace right after.",
		List.of(PracticeSetting.values())
	);

	private final String label;
	private final String botName;
	private final String icon;
	private final String summary;
	private final String explanation;
	private final List<PracticeSetting> settings;

	Practice(final String label, final String botName, final String icon, final String summary, final String explanation, final List<PracticeSetting> settings) {
		this.label = label;
		this.botName = botName;
		this.icon = icon;
		this.summary = summary;
		this.explanation = explanation;
		this.settings = settings;
	}

	/** In files and commands. */
	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	public String label() {
		return this.label;
	}

	/** Each has a bot of its own, so no two have the same name. */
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

	/** What can be changed about the bot. */
	public List<PracticeSetting> settings() {
		return this.settings;
	}

	public static @Nullable Practice byId(final String id) {
		return Arrays.stream(values()).filter(practice -> practice.id().equalsIgnoreCase(id)).findFirst().orElse(null);
	}
}
