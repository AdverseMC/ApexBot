package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Crafts logs into planks, which bots build with. A stack of logs becomes four stacks, so it makes only as many as there is room for,
 * and goes on when some have been used up. It never throws anything away for them.
 */
final class Planks {
	private static final int PAUSE = 20;
	/** For what the bot picks up in the fight. */
	private static final int FREE_SLOTS = 1;

	private final ApexBot bot;
	private long nextAt;
	/** Looking for a recipe takes a while, so the last one is remembered. */
	private @Nullable Item knownLog;
	private ItemStack knownPlanks = ItemStack.EMPTY;

	Planks(final ApexBot bot) {
		this.bot = bot;
	}

	/** Only when no item is waiting in some slot for something the bot is in the middle of. One stack at a time. */
	void tick() {
		if (this.bot.now() < this.nextAt || !this.bot.rule(Gamerule.CRAFTING)) {
			return;
		}

		this.nextAt = this.bot.now() + PAUSE;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			ItemStack logs = this.bot.item(slot);
			if (BotItems.LOG.test(logs) && !this.bot.moves().needs(logs)) {
				ItemStack planks = this.planksFrom(slot);
				int count = BotItems.PLANKS.test(planks) && !Boolean.TRUE.equals(this.bot.junkRule(planks)) ? this.roomFor(logs, planks) : 0;
				if (count > 0 && this.bot.controls().craft(1, List.of(logs.copyWithCount(1)), count)) {
					return;
				}
			}
		}
	}

	/** What one log becomes. */
	private ItemStack planksFrom(final int slot) {
		Item log = this.bot.item(slot).getItem();
		if (log != this.knownLog) {
			this.knownLog = log;
			this.knownPlanks = this.bot.controls().craftingResult(1, List.of(this.bot.item(slot).copyWithCount(1)));
		}

		return this.knownPlanks;
	}

	/** How many of these logs can be crafted without filling up the inventory. */
	private int roomFor(final ItemStack logs, final ItemStack planks) {
		int empty = 0;
		int onStacks = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			ItemStack stack = this.bot.item(slot);
			if (stack.isEmpty()) {
				empty++;
			} else if (ItemStack.isSameItemSameComponents(stack, planks)) {
				onStacks += stack.getMaxStackSize() - stack.getCount();
			}
		}

		int keep = Math.max(FREE_SLOTS, Restock.slotsFor(this.bot));
		int stackSize = planks.getMaxStackSize();
		// All of them leave their own slot empty
		int newStacks = Math.ceilDiv(Math.max(0, logs.getCount() * planks.getCount() - onStacks), stackSize);
		if (empty + 1 - newStacks >= Math.min(keep, empty)) {
			return logs.getCount();
		}

		return Math.min(logs.getCount() - 1, (onStacks + Math.max(0, empty - keep) * stackSize) / planks.getCount());
	}
}
