package dev.apexbot.config;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/**
 * Things a bot can be told not to do, for all bots, for a team or for one, and {@link #FRIENDLY_FIRE}, for all teams or for one.
 * The menu shows them in this order, so those of a group have to stay together.
 */
public enum Gamerule implements Toggle {
	SHIELDING("Fighting", "Shields", "Bots block with a shield.", "They never raise it."),
	AXE_SWAP("Fighting", "Shield-disables", "Bots switch to an axe when the enemy blocks with a shield.", "They keep hitting the shield with their weapon."),
	ATTRIBUTE_SWAP("Fighting", "Attribute swaps", "Bots change weapons in the tick of a hit: an axe against a shield, a mace with Breach against armor, the mace for a smash.", "They hit only with the weapon they hold. Taught moves with a swap still have it."),
	CRIT_JUMP("Fighting", "Critical hits", "Bots jump to land critical hits.", "They stay on the ground, and hit less hard."),
	/** Automatic means: depends on the difficulty. */
	COMBO("Fighting", "Combos", "Bots keep the target in the air with sprint hits, in sword mode. Auto: it depends on the difficulty.", "They hit without knocking the target around.", null),
	STRAFING("Fighting", "Strafing", "Bots move sideways while they fight, which makes them harder to hit.", "They walk straight at their target."),
	REVENGE("Fighting", "Revenge", "Bots attack whoever hits them or their team.", "They only attack the targets you give them."),
	XBOW("Fighting", "Xbow-carting", "Bots also shoot at TNT minecarts with a crossbow, in TNT minecart mode on the difficulties that do so.", "They need a bow for it."),
	TAUGHT_MOVES("Fighting", "Taught moves", "Bots use the moves you have taught them.", "They remember them, but do not use them."),
	TOTEM("Healing", "Totems", "Bots put a totem into their offhand when their health is low.", "They only use a totem that is there already."),
	EATING("Healing", "Golden apples", "Bots eat golden apples to heal.", "They never eat."),
	POTION_USE("Healing", "Potions", "Bots throw splash potions at themselves.", "They keep their potions."),
	MENDING("Healing", "Repairing armor", "Bots repair their armor with bottles o' enchanting.", "Their armor breaks sooner."),
	RESTOCK("Healing", "Restock shulkers", "Bots get supplies out of a shulker box when they run out, in TNT minecart mode.", "They only use what they carry."),
	PEARLING("Cobwebs and pearls", "Ender pearls", "Bots throw ender pearls, to chase and to get away.", "They only walk."),
	WEB_BUBBLE("Cobwebs and pearls", "Web bubbles", "Bots cover themselves with cobwebs to heal, or leave some behind when they run away.", "They heal and run without cobwebs."),
	WEB_BREAK("Cobwebs and pearls", "Washing cobwebs away", "Bots wash away the cobwebs an enemy hides in, with a water bucket.", "Enemies are safe in there for longer."),
	WEB_TRAP("Cobwebs and pearls", "Web trapping", "Bots put a cobweb on their target, to hold it in place.", "They do not trap anyone."),
	PATHFINDING("Movement", "Pathfinding", "Bots walk around obstacles, and stay away from cliffs and lava.", "They run straight at their target, and also cannot jump gaps or climb."),
	DOORS("Movement", "Doors", "Bots open the doors and gates in their way.", "Closed ones stop them."),
	BUILDING("Movement", "Bridges & Towers", "Bots use the blocks in their inventory to get to a target they cannot reach otherwise.", "They stay where they cannot walk any further."),
	CRAFTING("Items", "Crafting", "Bots craft what they need out of what they carry: logs into planks to build with, and whatever their taught moves take, such as planks into pressure plates, buttons or doors.", "They only use what they have been given."),
	CLEANUP("Items", "Junk management", "Bots throw away the items they have no use for. Which ones those are can be changed in Settings, Junk config.", "They keep everything."),
	/** Bots do not attack their teammates either way. */
	FRIENDLY_FIRE("Teams", "Friendly fire", "Teammates can hurt each other. Bots never attack their own team on purpose.", "Hits on teammates do nothing.", false);

	private final String group;
	private final String label;
	private final String explanation;
	private final String whenOff;
	private final @Nullable Boolean defaultValue;

	Gamerule(final String group, final String label, final String explanation, final String whenOff) {
		this(group, label, explanation, whenOff, true);
	}

	Gamerule(final String group, final String label, final String explanation, final String whenOff, final @Nullable Boolean defaultValue) {
		this.group = group;
		this.label = label;
		this.explanation = explanation;
		this.whenOff = whenOff;
		this.defaultValue = defaultValue;
	}

	@Override
	public String group() {
		return this.group;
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
	public @Nullable Boolean defaultValue() {
		return this.defaultValue;
	}

	/** Set for teams instead of bots. */
	public boolean isForTeams() {
		return this == FRIENDLY_FIRE;
	}

	/** The rules a single bot can have. */
	public static List<Gamerule> ofBots() {
		return Arrays.stream(values()).filter(rule -> !rule.isForTeams()).toList();
	}

	@Override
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
