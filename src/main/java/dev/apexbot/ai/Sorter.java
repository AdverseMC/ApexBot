package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;

/**
 * Keeps the inventory in order, whatever kit the bot was given: the best armor on, the offhand filled, everything on
 * the hotbar where the bot expects it, and refills from the main inventory.
 */
final class Sorter {
	enum Layout {
		/** The offhand holds the shield, and a totem only in need. */
		MELEE,
		/** The offhand holds a totem, and the shield waits on the hotbar. */
		MACE,
		/** Like that, but the brain itself refills the offhand. */
		CRYSTAL,
		/** The same. */
		MINECART
	}

	private static final int SLOTS = Hotbar.OFFHAND + 1;

	private final ApexBot bot;
	private final Layout layout;
	private final boolean[] used = new boolean[SLOTS];
	private long nextAt;
	private int sortedContents;
	private boolean totemPreferred;

	Sorter(final ApexBot bot, final Layout layout) {
		this.bot = bot;
		this.layout = layout;
	}

	/** In the modes with explosions: whether the slot of the shield should rather hold a spare totem. */
	void preferTotem(final boolean preferred) {
		if (preferred != this.totemPreferred) {
			this.totemPreferred = preferred;
			this.sortedContents = 0;
		}
	}

	void tick() {
		if (this.bot.now() < this.nextAt) {
			return;
		}

		this.nextAt = this.bot.now() + this.bot.tuning().refillInterval;
		if (this.contents() == this.sortedContents) {
			return;
		}

		Arrays.fill(this.used, false);
		this.claim(Hotbar.HEAD, stack -> stack.is(ItemTags.HEAD_ARMOR));
		this.claim(Hotbar.CHEST, BotItems.CHESTPLATE);
		this.claim(Hotbar.LEGS, stack -> stack.is(ItemTags.LEG_ARMOR));
		this.claim(Hotbar.FEET, stack -> stack.is(ItemTags.FOOT_ARMOR));
		boolean mace = this.layout == Layout.MACE;
		boolean crystal = this.layout == Layout.CRYSTAL;
		boolean minecart = this.layout == Layout.MINECART;
		if (crystal || minecart) {
			// Whatever is there now, so that nothing else takes it away
			this.used[Hotbar.OFFHAND] = true;
		} else {
			this.claim(Hotbar.OFFHAND, mace ? BotItems.TOTEM : BotItems.SHIELD);
		}

		this.claim(Hotbar.SWORD, BotItems.SWORD);
		if (mace) {
			this.claim(Hotbar.MACE, BotItems.MACE);
			this.claim(Hotbar.ROCKET, BotItems.ROCKET);
			this.claim(Hotbar.TOTEM, BotItems.SHIELD);
			// In a fight, a potion there is about to be thrown
			if (!this.bot.isFighting() || !this.bot.has(Hotbar.POTION, BotItems.POTION)) {
				this.claim(Hotbar.WIND_CHARGE, BotItems.WIND_CHARGE);
			}
		} else if (crystal) {
			this.claim(Hotbar.ANCHOR, BotItems.ANCHOR);
			this.claim(Hotbar.GLOWSTONE, BotItems.GLOWSTONE);
			this.claimGuard();
			this.claim(Hotbar.OBSIDIAN, BotItems.OBSIDIAN);
			this.claim(Hotbar.CRYSTAL, BotItems.CRYSTAL);
		} else if (minecart) {
			this.claim(Hotbar.RAIL, BotItems.RAIL);
			// In a fight, a potion there is about to be thrown
			if (!this.bot.isFighting() || !this.bot.has(Hotbar.POTION, BotItems.POTION)) {
				this.claim(Hotbar.CART, BotItems.CART);
			}

			this.claimGuard();
			this.claim(Hotbar.FLINT, BotItems.FLINT_AND_STEEL);
			this.claim(Hotbar.BOW, BotItems.FLAME_BOW, BotItems.CROSSBOW);
		} else {
			this.claim(Hotbar.XP_BOTTLE, BotItems.XP_BOTTLE);
			this.claim(Hotbar.TOTEM, BotItems.TOTEM, BotItems.SHIELD);
			this.claim(Hotbar.COBWEB, BotItems.COBWEB);
		}

		this.claim(Hotbar.AXE, BotItems.AXE);
		this.claim(Hotbar.APPLE, BotItems.APPLE);
		if (!crystal && !minecart) {
			this.claim(Hotbar.POTION, BotItems.POTION);
			this.claim(Hotbar.WATER, BotItems.WATER, BotItems.BUCKET);
		}

		this.claim(Hotbar.PEARL, BotItems.PEARL);
		// No shield for the offhand: a spare totem will do
		this.claim(Hotbar.OFFHAND, BotItems.TOTEM);
		if (this.bot.rule(Gamerule.ATTRIBUTE_SWAP) && !mace) {
			this.claimForSwaps();
		}

		if (this.bot.isFighting()) {
			this.clearRest();
		}

		this.sortedContents = this.contents();
	}

	/** A mace with Breach gets a slot that nothing else needs, because a swap works only from the hotbar. */
	private void claimForSwaps() {
		for (int slot = 0; slot < Hotbar.MAIN_START; slot++) {
			if (!this.used[slot]) {
				this.claim(slot, BotItems.BREACHING);
				return;
			}
		}
	}

	private void claimGuard() {
		if (this.totemPreferred) {
			this.claim(Hotbar.TOTEM, BotItems.TOTEM, BotItems.SHIELD);
		} else {
			this.claim(Hotbar.TOTEM, BotItems.SHIELD, BotItems.TOTEM);
		}
	}

	/** Which item is in which slot and whether there is a fight, as one number. Cheap to compare, so an unchanged inventory costs next to nothing. */
	private int contents() {
		// Before a fight, there is more to do
		int contents = this.bot.isFighting() ? 2 : 1;
		for (int slot = 0; slot < SLOTS; slot++) {
			contents = contents * 31 + this.bot.item(slot).getItem().hashCode();
		}

		return contents;
	}

	/** Fills a slot with the best item of the first kind there is any of. What is already there wins a tie. */
	@SafeVarargs
	private void claim(final int slot, final Predicate<ItemStack>... kinds) {
		if (this.used[slot]) {
			return;
		}

		for (Predicate<ItemStack> kind : List.of(kinds)) {
			int best = -1;
			double bestQuality = -1.0;
			for (int i = -1; i < SLOTS; i++) {
				int from = i < 0 ? slot : i;
				ItemStack stack = this.bot.item(from);
				boolean worn = from >= Hotbar.FEET && from <= Hotbar.HEAD && from != slot;
				if (!this.used[from] && !worn && !stack.isEmpty() && kind.test(stack)) {
					double quality = BotItems.quality(stack);
					if (quality > bestQuality) {
						best = from;
						bestQuality = quality;
					}
				}
			}

			if (best >= 0) {
				if (best == slot || this.bot.controls().swapItems(best, slot)) {
					this.used[slot] = true;
				}

				return;
			}
		}
	}

	/** Moves whatever does not belong on the hotbar out of the way. Without a fight, someone may have put it there for {@code /bot use}. */
	private void clearRest() {
		for (int slot = 0; slot < Hotbar.MAIN_START; slot++) {
			if (!this.used[slot] && !this.bot.item(slot).isEmpty()) {
				int free = this.bot.find(ItemStack::isEmpty, Hotbar.MAIN_START, Hotbar.MAIN_END);
				if (free < 0) {
					return;
				}

				this.bot.controls().swapItems(slot, free);
			}
		}
	}
}
