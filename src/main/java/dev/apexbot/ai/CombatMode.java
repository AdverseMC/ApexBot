package dev.apexbot.ai;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The styles of fighting. To add one, give it a {@link Brain} here numbers in {@code profiles.json}, and what it needs in {@link Arsenal}. */
public enum CombatMode {
	SWORD(bot -> new MeleeBrain(bot, true, false, false, new Sorter(bot, Sorter.Layout.MELEE))),
	DIAMOND_SMP(bot -> new MeleeBrain(bot, true, true, true, new Sorter(bot, Sorter.Layout.MELEE))),
	MACE(MaceBrain::new),
	CPVP(CrystalBrain::new),
	TNT_MINECART(MinecartBrain::new);

	/** What a bot without anything uses. */
	public static final CombatMode DEFAULT = SWORD;
	/** In commands, instead of a mode: whichever ones the bot has the items for. See {@link Director}. */
	public static final String AUTO = "auto";

	private final Function<ApexBot, Brain> brain;

	CombatMode(final Function<ApexBot, Brain> brain) {
		this.brain = brain;
	}

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	/** Explosions leave so much fire that bots in these modes walk right through. */
	boolean isExplosive() {
		return this == CPVP || this == TNT_MINECART;
	}

	Brain createBrain(final ApexBot bot) {
		return this.brain.apply(bot);
	}

	public static @Nullable CombatMode byId(final String id) {
		return Arrays.stream(values()).filter(mode -> mode.id().equalsIgnoreCase(id)).findFirst().orElse(null);
	}

	/** Everything a bot can be set to. */
	public static List<String> choices() {
		return Stream.concat(Stream.of(AUTO), Arrays.stream(values()).map(CombatMode::id)).toList();
	}
}
