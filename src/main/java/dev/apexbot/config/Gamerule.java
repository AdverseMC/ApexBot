package dev.apexbot.config;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Things a bot can be told not to do, for all bots or for one, and {@link #FRIENDLY_FIRE}, for all teams or for one. */
public enum Gamerule {
	/** Block with a shield. */
	SHIELDING,
	/** Throw ender pearls, to chase and to get away. */
	PEARLING,
	/** Put cobwebs between itself and the enemy when getting away. */
	WEB_BUBBLE,
	/** Wash away the cobwebs an enemy is hiding in. */
	WEB_BREAK,
	/** Put a cobweb on the enemy, to hold it in place. */
	WEB_TRAP,
	/** Swap a totem into the offhand when health is low. */
	TOTEM,
	/** Eat golden apples. */
	EATING,
	/** Throw splash potions. */
	POTION_USE,
	/** Use an axe against a shield. */
	AXE_SWAP,
	/** Jump for critical hits. */
	CRIT_JUMP,
	STRAFING,
	/** Fight back against players who hit the bot or its team. */
	REVENGE,
	/** Repair armor with XP bottles. */
	MENDING,
	/** Get supplies out of a shulker box when they run out, in TNT minecart mode. */
	RESTOCK,
	/** Shoot at TNT minecarts with a crossbow too, in TNT minecart mode on the difficulties that do so. */
	XBOW,
	/** Keep the target in the air with sprint hits, in sword mode. Automatic means: depends on the difficulty. */
	COMBO(null),
	/** Walk around obstacles, and stay away from cliffs and lava. */
	PATHFINDING,
	/** Open doors and gates that are in the way. */
	DOORS,
	/** Get to a target that cannot be reached otherwise with blocks from the inventory: bridges and pillars. */
	BUILDING,
	/** Craft logs into planks. */
	CRAFTING,
	/** Throw away items the bot has no use for. */
	CLEANUP,
	/** Use the moves the bot was taught. */
	TAUGHT_MOVES,
	/** Lets teammates hurt each other. Bots do not attack them either way. */
	FRIENDLY_FIRE(false);

	private final @Nullable Boolean defaultValue;

	Gamerule() {
		this(true);
	}

	Gamerule(final @Nullable Boolean defaultValue) {
		this.defaultValue = defaultValue;
	}

	/** Null means automatic. */
	public @Nullable Boolean defaultValue() {
		return this.defaultValue;
	}

	public boolean canBeAutomatic() {
		return this.defaultValue == null;
	}

	/** Set for teams instead of bots. */
	public boolean isForTeams() {
		return this == FRIENDLY_FIRE;
	}

	/** The rules a single bot can have. */
	public static List<Gamerule> ofBots() {
		return Arrays.stream(values()).filter(rule -> !rule.isForTeams()).toList();
	}

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	public static @Nullable Gamerule byId(final String id) {
		return Arrays.stream(values()).filter(rule -> rule.id().equalsIgnoreCase(id)).findFirst().orElse(null);
	}

	public static List<String> ids() {
		return Arrays.stream(values()).map(Gamerule::id).toList();
	}
}
