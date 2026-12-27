package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.RespawnAnchorBlock;

/** Which combat modes a bot has the items for. To change what a mode needs, change it here. */
final class Arsenal {
	/** The modes with an attack of their own. If a bot could use several, the first is what it is ready for before a fight. */
	private static final List<CombatMode> SPECIAL = List.of(CombatMode.TNT_MINECART, CombatMode.CPVP, CombatMode.MACE);
	/** With this many kinds of them, it is a kit for diamond SMP. */
	private static final int ENOUGH_TOOLS = 2;

	private final ApexBot bot;

	Arsenal(final ApexBot bot) {
		this.bot = bot;
	}

	/** Every special mode the bot can fight in right now, best first. */
	List<CombatMode> special() {
		return SPECIAL.stream().filter(this::allows).toList();
	}

	/** How it fights in between, or with nothing special. */
	CombatMode melee() {
		return this.allows(CombatMode.DIAMOND_SMP) ? CombatMode.DIAMOND_SMP : CombatMode.SWORD;
	}

	boolean allows(final CombatMode mode) {
		return switch (mode) {
			case SWORD -> true;
			case DIAMOND_SMP -> Stream.of(BotItems.SHIELD, BotItems.AXE, BotItems.WATER.or(BotItems.BUCKET), BotItems.PEARL, BotItems.COBWEB).filter(this::has).count() >= ENOUGH_TOOLS;
			case MACE -> this.has(BotItems.MACE) && (this.has(BotItems.WIND_CHARGE) || this.has(BotItems.ELYTRA) && this.has(BotItems.ROCKET));
			case CPVP -> this.has(BotItems.CRYSTAL) && this.has(BotItems.OBSIDIAN) || this.has(BotItems.ANCHOR) && this.has(BotItems.GLOWSTONE) && this.canAnchorsExplode();
			case TNT_MINECART -> this.hasOrStored(BotItems.CART) && this.hasOrStored(BotItems.RAIL) && this.hasOrStored(BotItems.ARROW) && (this.has(BotItems.FLAME_BOW) || this.hasCrossbow());
		};
	}

	private boolean hasCrossbow() {
		return this.bot.rule(Gamerule.XBOW) && this.has(BotItems.CROSSBOW) && this.has(BotItems.FLINT_AND_STEEL) && this.has(BotItems.COVER);
	}

	/** Not in the Nether. */
	private boolean canAnchorsExplode() {
		return !RespawnAnchorBlock.canSetSpawn(this.bot.player().level(), this.bot.player().blockPosition());
	}

	/** Anywhere, also worn or in the offhand. */
	private boolean has(final Predicate<ItemStack> what) {
		return this.bot.find(what, 0, Hotbar.OFFHAND + 1) >= 0;
	}

	/** Or in a shulker box it could take it out of. */
	private boolean hasOrStored(final Predicate<ItemStack> what) {
		return this.has(what) || this.bot.rule(Gamerule.RESTOCK) && this.has(stack -> BotItems.SHULKER_BOX.test(stack)
			&& stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().anyMatch(what));
	}
}
