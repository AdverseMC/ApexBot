package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * Repairs Mending armor with XP bottles before it breaks: gets away from the enemy, then throws bottles at its own feet.
 *
 * <p>Bottles are limited, so they go where they keep the whole set alive the longest. A piece that has had enough is
 * taken off while no enemy is near, so that it does not soak up experience the others need.
 */
final class Mending {
	private enum Step {
		IDLE, RUN, PEARL, THROW, COLLECT
	}

	/** Boots, leggings, chestplate, helmet: a broken chestplate hurts the most. */
	private static final double[] IMPORTANCE = {1.0, 1.1, 1.2, 1.0};
	private static final int PEARL_WAIT = 40;

	private final ApexBot bot;
	private final Pearls pearls;
	private final @Nullable WebDrop webDrop;
	private final Eating eating;
	private final @Nullable TotemSwap totem;
	private Step step = Step.IDLE;
	private long nextAt;
	private long stepAt;
	private long throwAt;
	private long stayUntil;
	private int burst;
	private int bottlesUsed;
	/** Armor slot to the durability it should get back to. */
	private final Map<Integer, Integer> goals = new HashMap<>();
	/** Armor slot to the inventory slot its piece is waiting in. */
	private final Map<Integer, Integer> parked = new HashMap<>();

	private record Piece(int slot, int left, int max, double wear) {
	}

	/**
	 * @param webDrop null if the mode does not use cobwebs
	 * @param totem null if it always has its totem in the offhand
	 */
	Mending(final ApexBot bot, final Pearls pearls, final @Nullable WebDrop webDrop, final Eating eating, final @Nullable TotemSwap totem) {
		this.bot = bot;
		this.pearls = pearls;
		this.webDrop = webDrop;
		this.eating = eating;
		this.totem = totem;
	}

	boolean isActive() {
		return this.step != Step.IDLE;
	}

	void reset() {
		if (this.isActive()) {
			this.finish(0);
		}
	}

	/** @return true while repairing */
	boolean tick() {
		long now = this.bot.now();
		Tuning tuning = this.bot.tuning();
		if (this.step == Step.IDLE) {
			if (now < this.nextAt || !this.bot.rule(Gamerule.MENDING)) {
				return false;
			}

			this.nextAt = now + tuning.mendingCheckInterval;
			if (!this.isAnyPieceWorn() || this.countBottles() == 0 || this.isTooDangerous()) {
				return false;
			}

			this.begin();
			return true;
		}

		if (!this.bot.rule(Gamerule.MENDING) || this.isTooDangerous()) {
			this.finish(PEARL_WAIT);
			return false;
		}

		LivingEntity threat = this.bot.target();
		boolean safe = !this.bot.targetWithin(tuning.mendingSafeDist);
		switch (this.step) {
			case RUN -> {
				if (safe || threat == null || now - this.stepAt >= tuning.mendingRetreatTimeout) {
					this.stayUntil = now + tuning.mendingThrowWindow;
					this.throwAt = now + 2L;
					this.go(Step.THROW);
				} else {
					this.bot.runFrom(threat);
				}
			}
			case PEARL -> {
				if (!this.pearls.isInFlight() || now - this.stepAt >= PEARL_WAIT) {
					this.go(Step.RUN);
				}
			}
			default -> {
				if (threat != null && now >= this.stayUntil && this.bot.targetWithin(tuning.mendingResumeDist)) {
					this.retreat(threat);
				} else {
					this.repair(safe);
				}
			}
		}

		return true;
	}

	private void begin() {
		this.bottlesUsed = 0;
		this.burst = 0;
		this.stayUntil = 0L;
		this.throwAt = this.bot.now() + 1L;
		this.plan();
		if (this.bot.target() != null && this.bot.targetWithin(this.bot.tuning().mendingSafeDist)) {
			this.retreat(this.bot.target());
		} else {
			this.go(Step.THROW);
		}
	}

	private void retreat(final LivingEntity threat) {
		this.wearEverything();
		Tuning tuning = this.bot.tuning();
		if (this.pearls.canRetreat() && this.bot.health() >= tuning.pearlMinHp && this.bot.health() < tuning.retreatHp) {
			this.pearls.retreatFrom(threat, tuning.mendingPearlDist);
			this.go(Step.PEARL);
			return;
		}

		if (this.webDrop != null && this.bot.targetWithin(tuning.retreatEnemyDist) && this.webDrop.isPossible()) {
			this.webDrop.start(0);
		}

		this.go(Step.RUN);
	}

	private void repair(final boolean safe) {
		long now = this.bot.now();
		Tuning tuning = this.bot.tuning();
		if (this.missing() <= 0) {
			this.finish(tuning.mendingCheckInterval);
			return;
		}

		this.takeOffWhatIsDone(safe);
		if (now < this.throwAt) {
			return;
		}

		if (this.bottlesUsed >= tuning.mendingMaxXp || !this.bot.fetch(Hotbar.XP_BOTTLE, BotItems.XP_BOTTLE)) {
			this.finish(tuning.mendingFailCooldown);
			return;
		}

		if (this.burst <= 0) {
			// The orbs of the last burst have landed: plan again with what is really left
			this.plan();
			int missing = this.missing();
			if (missing <= 0) {
				this.finish(tuning.mendingCheckInterval);
				return;
			}

			this.takeOffWhatIsDone(safe);
			this.burst = Math.clamp(missing / tuning.mendingAvgRepair, 1, tuning.mendingMaxBurst);
		}

		this.bot.lookDown();
		this.bot.useSlot(Hotbar.XP_BOTTLE);
		this.bottlesUsed++;
		this.burst--;
		this.throwAt = now + (this.burst > 0 ? tuning.mendingThrowDelay : tuning.mendingCollectDelay);
		this.go(this.burst > 0 ? Step.THROW : Step.COLLECT);
	}

	private void go(final Step next) {
		this.step = next;
		this.stepAt = this.bot.now();
	}

	private void finish(final int pause) {
		this.wearEverything();
		this.step = Step.IDLE;
		this.nextAt = this.bot.now() + pause;
	}

	private boolean isTooDangerous() {
		return this.bot.health() <= this.bot.tuning().totemHp || this.totem != null && this.totem.isActive() || this.eating.isActive() || this.eating.isWanted();
	}

	private int countBottles() {
		int count = 0;
		for (int slot = 0; slot < Hotbar.MAIN_END; slot++) {
			if (this.bot.has(slot, BotItems.XP_BOTTLE)) {
				count += this.bot.item(slot).getCount();
			}
		}

		return count;
	}

	// ---- Which piece needs how much ----

	private boolean isAnyPieceWorn() {
		for (int slot = Hotbar.FEET; slot <= Hotbar.HEAD; slot++) {
			ItemStack piece = this.bot.item(slot);
			if (piece.isDamaged()
				&& piece.getMaxDamage() - piece.getDamageValue() <= this.bot.tuning().mendingThreshold * piece.getMaxDamage()
				&& BotItems.hasMending(piece)) {
				return true;
			}
		}

		return false;
	}

	private List<Piece> pieces() {
		Holder<Enchantment> unbreaking = this.bot.player().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING);
		return IntStream.rangeClosed(Hotbar.FEET, Hotbar.HEAD).mapToObj(slot -> {
			ItemStack stack = this.bot.item(this.parked.getOrDefault(slot, slot));
			if (!BotItems.hasMending(stack)) {
				return null;
			}

			// How fast it wears out: Unbreaking makes armor lose durability on only 60% + 40% / (level + 1) of hits
			double wear = (0.6 + 0.4 / (EnchantmentHelper.getItemEnchantmentLevel(unbreaking, stack) + 1)) * IMPORTANCE[slot - Hotbar.FEET];
			return new Piece(slot, stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage(), wear);
		}).filter(Objects::nonNull).toList();
	}

	/** Finds the longest time that all pieces can be made to last with the bottles there are. */
	private void plan() {
		this.goals.clear();
		List<Piece> pieces = this.pieces();
		if (pieces.isEmpty()) {
			return;
		}

		Tuning tuning = this.bot.tuning();
		int budget = Math.min(this.countBottles(), tuning.mendingMaxXp - this.bottlesUsed) * tuning.mendingAvgRepair;
		double shortest = Double.MAX_VALUE;
		double atLeast = 0.0;
		for (Piece piece : pieces) {
			double full = piece.max / piece.wear;
			shortest = Math.min(shortest, full);
			// Never aim right at the point where repairing starts again
			atLeast = Math.max(atLeast, 2.0 * tuning.mendingThreshold * full);
		}

		double low = 0.0;
		double high = Math.max(tuning.mendingReserve * shortest, atLeast);
		for (int i = 0; i < 12; i++) {
			double middle = (low + high) / 2.0;
			double cost = 0.0;
			for (Piece piece : pieces) {
				cost += Math.max(0.0, Math.min(piece.max, middle * piece.wear) - piece.left);
			}

			if (cost > budget) {
				high = middle;
			} else {
				low = middle;
			}
		}

		for (Piece piece : pieces) {
			this.goals.put(piece.slot, (int)Math.min(piece.max, low * piece.wear));
		}
	}

	private int missing() {
		int missing = 0;
		for (Piece piece : this.pieces()) {
			missing += Math.max(0, this.goals.getOrDefault(piece.slot, 0) - piece.left);
		}

		return missing;
	}

	// ---- Taking pieces off so that they stop taking experience ----

	private void takeOffWhatIsDone(final boolean safe) {
		if (!safe) {
			this.wearEverything();
			return;
		}

		for (Piece piece : this.pieces()) {
			boolean done = piece.left >= this.goals.getOrDefault(piece.slot, 0) && piece.left < piece.max;
			if (done) {
				this.takeOff(piece.slot);
			} else {
				this.putOn(piece.slot);
			}
		}

		ItemStack offhand = this.bot.item(Hotbar.OFFHAND);
		if (offhand.isDamaged() && BotItems.hasMending(offhand)) {
			this.takeOff(Hotbar.OFFHAND);
		}
	}

	private void takeOff(final int slot) {
		int free = this.bot.find(ItemStack::isEmpty, Hotbar.MAIN_START, Hotbar.MAIN_END);
		if (free >= 0 && !this.parked.containsKey(slot) && this.bot.controls().swapItems(slot, free)) {
			this.parked.put(slot, free);
		}
	}

	private void putOn(final int slot) {
		Integer from = this.parked.remove(slot);
		if (from != null) {
			this.bot.controls().swapItems(from, slot);
		}
	}

	private void wearEverything() {
		List.copyOf(this.parked.keySet()).forEach(this::putOn);
	}

	void describe(final BotReport report) {
		report.topic("Mending").add(this.isActive() ? "step " + this.step : "no").add(this.countBottles() + " bottles");
		if (this.isActive()) {
			report.add("used", this.bottlesUsed).add("goals by slot", this.goals).add("taken off by slot", this.parked);
		} else {
			report.ready("next check", this.nextAt);
		}
	}
}
