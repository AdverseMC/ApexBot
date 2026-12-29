package dev.apexbot.config;

import java.util.Arrays;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** What can be turned on and off about the Apprentice, the opponent in recordings of moves. The menu shows them in this order. */
public enum ApprenticeRule implements Toggle {
	KNOCKBACK_RESISTANCE("Knockback resistance", "Your hits do not push the Apprentice.", "They push it as they would push anyone.", false),
	EXPLOSION_RESISTANCE("Explosion resistance", "Explosions, such as those of wind charges and Wind Burst, do not push the Apprentice.", "They push it away, maybe out of your reach.", true),
	NO_GRAVITY("No gravity", "The Apprentice does not fall. What is hit into the air stays there.", "It falls as everyone does.", false),
	GLOWING("Glowing", "The Apprentice has a bright outline, which can be seen through walls.", "It looks as always.", false);

	private final String label;
	private final String explanation;
	private final String whenOff;
	private final boolean isOnAtFirst;

	ApprenticeRule(final String label, final String explanation, final String whenOff, final boolean isOnAtFirst) {
		this.label = label;
		this.explanation = explanation;
		this.whenOff = whenOff;
		this.isOnAtFirst = isOnAtFirst;
	}

	@Override
	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	@Override
	public String group() {
		return "Your opponent while you record a move";
	}

	@Override
	public String label() {
		return this.label;
	}

	@Override
	public String explanation() {
		return this.explanation;
	}

	@Override
	public String whenOff() {
		return this.whenOff;
	}

	@Override
	public Boolean defaultValue() {
		return this.isOnAtFirst;
	}

	public static @Nullable ApprenticeRule byId(final String id) {
		return Arrays.stream(values()).filter(rule -> rule.id().equals(id)).findFirst().orElse(null);
	}
}
