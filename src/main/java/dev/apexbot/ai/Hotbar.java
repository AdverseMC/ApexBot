package dev.apexbot.ai;

import net.minecraft.world.entity.player.Inventory;

/** Where a bot keeps things. What the modes do not have in common is in {@link Sorter.Layout}. */
final class Hotbar {
	static final int SWORD = 0;
	static final int XP_BOTTLE = 1;
	static final int AXE = 2;
	static final int APPLE = 3;
	static final int POTION = 4;
	static final int PEARL = 5;
	/** A totem, or a shield while the totem is in the offhand. */
	static final int TOTEM = 6;
	static final int COBWEB = 7;
	static final int WATER = 8;

	// Mace mode
	static final int MACE = 1;
	/** Shared with potions, which are thrown before an attack. */
	static final int WIND_CHARGE = POTION;
	static final int ROCKET = 7;
	/** Shared with fireworks, which are not needed after a jump with a wind charge. */
	static final int SPEAR = ROCKET;

	// Crystal mode
	static final int ANCHOR = 1;
	static final int GLOWSTONE = 4;
	static final int OBSIDIAN = 7;
	static final int CRYSTAL = 8;

	// Minecart mode
	static final int RAIL = 1;
	/** Shared with potions. */
	static final int CART = POTION;
	/** Shared with the shulker box while it is being placed. */
	static final int FLINT = 7;
	/** A bow or a crossbow, whichever is needed next. */
	static final int BOW = 8;

	static final int MAIN_START = 9;
	static final int MAIN_END = 36;
	static final int FEET = 36;
	static final int LEGS = 37;
	static final int CHEST = 38;
	static final int HEAD = 39;
	static final int OFFHAND = Inventory.SLOT_OFFHAND;

	private Hotbar() {
	}
}
