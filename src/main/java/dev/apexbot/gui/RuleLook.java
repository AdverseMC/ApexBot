package dev.apexbot.gui;

import dev.apexbot.config.ApprenticeRule;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Toggle;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What a {@link RuleBox} shows besides the name. @param text short enough for one line, because the whole explanation is there when the mouse stays on it */
record RuleLook(Item icon, String text) {
	static RuleLook of(final Toggle rule) {
		return switch (rule) {
			case Gamerule gamerule -> of(gamerule);
			case ApprenticeRule apprentice -> of(apprentice);
			default -> new RuleLook(Items.PAPER, rule.explanation());
		};
	}

	private static RuleLook of(final Gamerule rule) {
		return switch (rule) {
			case SHIELDING -> new RuleLook(Items.SHIELD, "Block with a shield.");
			case AXE_SWAP -> new RuleLook(Items.DIAMOND_AXE, "Axe when the enemy blocks.");
			case ATTRIBUTE_SWAP -> new RuleLook(Items.MACE, "Change weapons during a hit.");
			case CRIT_JUMP -> new RuleLook(Items.DIAMOND_SWORD, "Jump to land critical hits.");
			case COMBO -> new RuleLook(Items.WIND_CHARGE, "Keep the target in the air.");
			case STRAFING -> new RuleLook(Items.FEATHER, "Move sideways while fighting.");
			case REVENGE -> new RuleLook(Items.IRON_SWORD, "Attack whoever hits them.");
			case XBOW -> new RuleLook(Items.CROSSBOW, "Shoot at TNT minecarts.");
			case TAUGHT_MOVES -> new RuleLook(Items.WRITABLE_BOOK, "Use the moves you taught them.");
			case TOTEM -> new RuleLook(Items.TOTEM_OF_UNDYING, "Totem into the offhand.");
			case EATING -> new RuleLook(Items.GOLDEN_APPLE, "Eat golden apples to heal.");
			case POTION_USE -> new RuleLook(Items.SPLASH_POTION, "Throw potions at themselves.");
			case MENDING -> new RuleLook(Items.EXPERIENCE_BOTTLE, "Bottles o' enchanting for armor.");
			case RESTOCK -> new RuleLook(Items.SHULKER_SHELL, "Get supplies out of a box.");
			case PEARLING -> new RuleLook(Items.ENDER_PEARL, "To chase and to get away.");
			case WEB_BUBBLE -> new RuleLook(Items.COBWEB, "Cover themselves to heal.");
			case WEB_BREAK -> new RuleLook(Items.WATER_BUCKET, "With a water bucket.");
			case WEB_TRAP -> new RuleLook(Items.COBWEB, "Hold the target in place.");
			case PATHFINDING -> new RuleLook(Items.COMPASS, "Walk around obstacles.");
			case DOORS -> new RuleLook(Items.OAK_DOOR, "Open doors in their way.");
			case BUILDING -> new RuleLook(Items.BRICK, "Use blocks to reach a target.");
			case CRAFTING -> new RuleLook(Items.CRAFTING_TABLE, "Craft what they need.");
			case CLEANUP -> new RuleLook(Items.BUCKET, "Drop what they do not need.");
			case FRIENDLY_FIRE -> new RuleLook(Items.ARROW, "Teammates can hurt each other.");
		};
	}

	private static RuleLook of(final ApprenticeRule rule) {
		return switch (rule) {
			case KNOCKBACK_RESISTANCE -> new RuleLook(Items.IRON_SWORD, "Your hits do not push it.");
			case EXPLOSION_RESISTANCE -> new RuleLook(Items.TNT_MINECART, "Explosions do not push it.");
			case NO_GRAVITY -> new RuleLook(Items.FEATHER, "It does not fall.");
			case GLOWING -> new RuleLook(Items.NETHER_STAR, "An outline seen through walls.");
		};
	}
}
