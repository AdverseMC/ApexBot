package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Gets away from the enemy, puts down a shulker box, takes what it needs out of it, and takes the box along again. */
final class Restock {
	private enum Step {
		IDLE, FLY, RUN, PLACE, OPEN, TAKE, DIG, COLLECT
	}

	/** Gets more once there are only so many left. @param effect a potion counts only while its effect is missing too */
	private record Supply(Predicate<ItemStack> item, int low, int full, @Nullable Holder<MobEffect> effect) {
		static Supply of(final Predicate<ItemStack> item, final int low, final int full) {
			return new Supply(item, low, full, null);
		}

		static Supply potion(final Holder<MobEffect> effect, final int full) {
			return new Supply(stack -> effect.equals(Buffs.effectOf(stack)), 0, full, effect);
		}
	}

	private static final Supply CARTS = Supply.of(BotItems.CART, 2, 11);
	private static final List<Supply> SUPPLIES = List.of(
		Supply.of(BotItems.PEARL, 3, 32),
		CARTS,
		Supply.potion(MobEffects.STRENGTH, 3),
		Supply.potion(MobEffects.SPEED, 1),
		Supply.potion(MobEffects.FIRE_RESISTANCE, 1),
		Supply.of(BotItems.ARROW, 8, 64),
		Supply.of(BotItems.RAIL, 8, 64)
	);

	/** Puts the box down with the enemy this far away, or after this many ticks of trying. */
	private static final double SAFE_DISTANCE = 20.0;
	private static final int RUN_TICKS = 60;
	/** Running gets the bot at least this far in that time, unless it is stuck in a crater. */
	private static final int STUCK_TICKS = 15;
	private static final double STUCK_DISTANCE = 1.0;
	/** Packs up when the enemy gets this close. */
	private static final double ABORT_DISTANCE = 8.0;
	private static final double WALK_DISTANCE = 4.2;
	private static final int PLACE_TICKS = 40;
	private static final int OPEN_TICKS = 24;
	private static final int OPEN_AGAIN_TICKS = 6;
	private static final int TAKE_DELAY = 3;
	private static final int DIG_TICKS = 120;
	private static final int COLLECT_TICKS = 140;
	private static final int PAUSE = 100;
	private static final int STUCK_PAUSE = 400;
	private static final int[][] PLACES = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};

	private final ApexBot bot;
	private final Pearls pearls;
	private final Footwork footwork;
	private final Buffs buffs;
	private final Eating eating;
	private final Blasts blasts;
	private Step step = Step.IDLE;
	private long stepAt;
	private long actAt;
	private long checkAt;
	private Vec3 checkedAt = Vec3.ZERO;
	private long nextAt;
	private BlockPos cell = BlockPos.ZERO;
	private int taken;

	Restock(final ApexBot bot, final Pearls pearls, final Footwork footwork, final Buffs buffs, final Eating eating) {
		this.bot = bot;
		this.pearls = pearls;
		this.footwork = footwork;
		this.buffs = buffs;
		this.eating = eating;
		this.blasts = new Blasts(bot);
	}

	boolean isActive() {
		return this.step != Step.IDLE;
	}

	/** The box may be somewhere in the world. */
	private boolean isBoxOut() {
		return this.step.compareTo(Step.OPEN) >= 0 || this.step == Step.PLACE && this.isPlaced();
	}

	/** Even if the fight is over, the bot does not leave its box behind. */
	void reset() {
		if (this.isBoxOut()) {
			this.packUp();
		} else {
			this.step = Step.IDLE;
		}
	}

	// ---- What is needed ----

	private int count(final Supply supply) {
		return count(this.bot, supply);
	}

	private static int count(final ApexBot bot, final Supply supply) {
		int count = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			count += bot.has(slot, supply.item) ? bot.item(slot).getCount() : 0;
		}

		return count;
	}

	/** How many slots everything takes that a bot would get out of its shulker boxes by now. */
	static int slotsFor(final ApexBot bot) {
		if (bot.find(BotItems.SHULKER_BOX) < 0) {
			return 0;
		}

		int slots = 0;
		for (Supply supply : SUPPLIES) {
			int missing = supply.full - count(bot, supply);
			int inBoxes = 0;
			int stackSize = 1;
			for (int slot = 0; slot < Hotbar.MAIN_END && missing > 0; slot++) {
				if (bot.has(slot, BotItems.SHULKER_BOX)) {
					for (ItemStack stack : bot.item(slot).getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().filter(supply.item).toList()) {
						inBoxes += stack.getCount();
						stackSize = stack.getMaxStackSize();
					}
				}
			}

			slots += Math.ceilDiv(Math.clamp(missing, 0, inBoxes), stackSize);
		}

		return slots;
	}

	private int emptySlots() {
		int count = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			count += this.bot.item(slot).isEmpty() ? 1 : 0;
		}

		return count;
	}

	private boolean isNeeded(final Supply supply) {
		return this.count(supply) <= supply.low && (supply.effect == null || this.bot.rule(Gamerule.POTION_USE) && this.buffs.isMissing(supply.effect));
	}

	/** The slot of a shulker box with something that is needed, or -1. Minecarts come first. */
	private int findBox() {
		if (this.bot.find(BotItems.SHULKER_BOX) < 0) {
			return -1;
		}

		if (this.isNeeded(CARTS)) {
			int box = this.findBoxWith(CARTS);
			if (box >= 0) {
				return box;
			}
		}

		for (Supply supply : SUPPLIES) {
			int box = supply != CARTS && this.isNeeded(supply) ? this.findBoxWith(supply) : -1;
			if (box >= 0) {
				return box;
			}
		}

		return -1;
	}

	private int findBoxWith(final Supply supply) {
		return this.bot.find(stack -> BotItems.SHULKER_BOX.test(stack)
			&& stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().anyMatch(supply.item));
	}

	private boolean isUnsafe() {
		return this.bot.health() <= this.bot.tuning().totemHp || this.eating.isWanted();
	}

	// ---- Step by step ----

	/** @return true if something has run out, and there is more of it in a box */
	boolean start() {
		long now = this.bot.now();
		if (now < this.nextAt || !this.bot.rule(Gamerule.RESTOCK)) {
			return false;
		}

		this.nextAt = now + this.bot.tuning().refillInterval;
		// One free slot for supplies, besides the one the box was in
		if (this.isUnsafe() || this.emptySlots() == 0 || this.findBox() < 0) {
			return false;
		}

		this.taken = 0;
		LivingEntity threat = this.bot.target();
		if (threat == null || !this.bot.targetWithin(SAFE_DISTANCE)) {
			this.go(Step.PLACE);
		} else if (this.pearls.canThrow() && this.bot.health() >= this.bot.tuning().pearlMinHp && this.pearls.retreatIfClear(threat, this.bot.tuning().mendingPearlDist)) {
			this.go(Step.FLY);
		} else {
			this.go(Step.RUN);
		}

		return true;
	}

	/** @return true while at it */
	boolean tick() {
		if (this.step == Step.IDLE) {
			return false;
		}

		if (!this.isBoxOut() && this.isUnsafe()) {
			this.finish(PAUSE);
			return false;
		}

		long now = this.bot.now();
		long time = now - this.stepAt;
		LivingEntity threat = this.bot.target();
		switch (this.step) {
			case FLY -> {
				if (!this.pearls.isInFlight()) {
					this.go(Step.RUN);
				}
			}
			case RUN -> {
				if (threat == null || !this.bot.targetWithin(SAFE_DISTANCE) || time >= RUN_TICKS && !this.bot.targetWithin(ABORT_DISTANCE)) {
					this.go(Step.PLACE);
				} else if (time >= RUN_TICKS) {
					// Cannot shake them off
					this.finish(PAUSE);
				} else if (now >= this.checkAt && this.checkedAt.closerThan(this.bot.position(), STUCK_DISTANCE)) {
					this.finish(STUCK_PAUSE);
				} else {
					if (now >= this.checkAt) {
						this.checkAt = now + STUCK_TICKS;
						this.checkedAt = this.bot.position();
					}

					this.bot.runFrom(threat);
				}
			}
			case PLACE -> this.place(threat, time);
			case OPEN -> {
				if (this.bot.targetWithin(ABORT_DISTANCE) || !this.isPlaced() || time >= OPEN_TICKS) {
					this.packUp();
				} else if (!this.bot.controls().openContainer().isEmpty()) {
					this.actAt = now + TAKE_DELAY;
					this.go(Step.TAKE);
				} else if (now >= this.actAt && this.blasts.canClick(this.cell, 0.5)) {
					// The box has just left this slot, so there is nothing in the hand that could do something else
					this.bot.useSlot(Hotbar.FLINT);
					this.actAt = now + OPEN_AGAIN_TICKS;
				}
			}
			case TAKE -> {
				if (this.bot.targetWithin(ABORT_DISTANCE) || now >= this.actAt && !this.takeNext()) {
					this.packUp();
				}
			}
			case DIG -> this.dig(time);
			case COLLECT -> this.collect(time);
			default -> {
			}
		}

		return true;
	}

	private void go(final Step next) {
		this.step = next;
		this.stepAt = this.bot.now();
		this.checkAt = this.stepAt + STUCK_TICKS;
		this.checkedAt = this.bot.position();
	}

	private void finish(final int pause) {
		this.step = Step.IDLE;
		this.nextAt = this.bot.now() + pause;
	}

	private void packUp() {
		this.bot.controls().closeContainer();
		this.go(Step.DIG);
	}

	private void place(final @Nullable LivingEntity threat, final long time) {
		if (this.isPlaced()) {
			this.actAt = this.bot.now();
			this.go(Step.OPEN);
			return;
		}

		if (time >= PLACE_TICKS) {
			this.finish(PAUSE);
			return;
		}

		if (!this.bot.player().onGround()) {
			return;
		}

		// There may be a box in that slot already, but the wrong one
		int box = this.findBox();
		if (box < 0 || box != Hotbar.FLINT && !this.bot.controls().swapItems(box, Hotbar.FLINT)) {
			this.finish(PAUSE);
			return;
		}

		BlockPos place = this.findPlace();
		if (place != null) {
			this.cell = place;
			this.bot.useSlot(Hotbar.FLINT);
		} else if (threat != null) {
			this.bot.runFrom(threat);
		}
	}

	/** A free place on the floor in reach and in sight, with room above for the lid. */
	private @Nullable BlockPos findPlace() {
		BlockPos feet = BlockPos.containing(this.bot.position().add(0.0, 0.5, 0.0));
		for (int[] offset : PLACES) {
			BlockPos place = feet.offset(offset[0], 0, offset[1]);
			if (this.blasts.isFree(place) && this.blasts.state(place.above()).isAir() && this.blasts.isEmpty(new AABB(place).deflate(0.01)) && this.blasts.canPlaceAt(place)) {
				return place;
			}
		}

		return null;
	}

	private boolean isPlaced() {
		return this.blasts.state(this.cell).is(BlockTags.SHULKER_BOXES);
	}

	/** @return false if the bot has all it needs, or no room for more */
	private boolean takeNext() {
		// One slot stays free for the box
		if (this.emptySlots() < 2) {
			return false;
		}

		List<ItemStack> contents = this.bot.controls().openContainer();
		for (Supply supply : SUPPLIES) {
			if (this.count(supply) < supply.full) {
				for (int slot = 0; slot < contents.size(); slot++) {
					if (supply.item.test(contents.get(slot))) {
						this.bot.controls().takeItem(slot);
						this.taken++;
						this.actAt = this.bot.now() + TAKE_DELAY;
						return true;
					}
				}
			}
		}

		return false;
	}

	private void dig(final long time) {
		if (!this.isPlaced()) {
			this.go(Step.COLLECT);
		} else if (time >= DIG_TICKS) {
			this.finish(PAUSE);
		} else if (!this.bot.player().getEyePosition().closerThan(Vec3.atCenterOf(this.cell), WALK_DISTANCE)) {
			// Knocked away from it
			this.walkTo(Vec3.atBottomCenterOf(this.cell));
		} else {
			this.bot.fetch(Hotbar.SWORD, BotItems.PICKAXE);
			this.bot.controls().selectSlot(Hotbar.SWORD);
			if (this.blasts.canClick(this.cell, 0.5)) {
				this.bot.holdAttack();
			}
		}
	}

	private void collect(final long time) {
		Vec3 pos = this.bot.position();
		ItemEntity box = this.bot.player().level()
			.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(Vec3.atCenterOf(this.cell), 10.0, 8.0, 10.0), item -> BotItems.SHULKER_BOX.test(item.getItem()))
			.stream()
			.min(Comparator.comparingDouble(item -> item.distanceToSqr(pos)))
			.orElse(null);
		if (box == null || time >= COLLECT_TICKS) {
			this.finish(this.taken > 0 ? PAUSE / 2 : 2 * PAUSE);
		} else {
			this.walkTo(box.position());
		}
	}

	private void walkTo(final Vec3 point) {
		Vec3 way = point.subtract(this.bot.position());
		this.bot.lookAt(point.add(0.0, 0.2, 0.0));
		this.footwork.walk(way, way.horizontalDistanceSqr() > 1.0E-6 && this.bot.mustStepUp(way.multiply(1.0, 0.0, 1.0).normalize()));
	}

	void describe(final BotReport report) {
		report.topic("Restocking");
		if (this.isActive()) {
			report.add("step", this.step).since("started", this.stepAt).add(this.taken + " stacks taken");
		} else {
			report.add("no").ready("next look", this.nextAt);
		}
	}
}
