package dev.apexbot.ai;

import dev.apexbot.config.Tuning;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * TNT minecart PvP: blows the target up with {@link MinecartAttack} and uses the sword in between. When supplies run low, it
 * gets away and takes more out of a shulker box.
 */
final class MinecartBrain extends ExplosiveBrain {
	/** Always eats for this long after a retreat. */
	private static final int HEAL_TICKS = 100;
	/** So that two bots do not start by throwing a pearl at each other in the same tick, and swap places. */
	private static final int FIRST_CHASE_TICKS = 20;
	/** If a pearl did not get the bot any further than this, the next one will not either, for this many ticks. */
	private static final double USELESS_PEARL = 5.0;
	private static final int USELESS_PEARL_TICKS = 400;

	/** How far a pearl brings the bot to where it can try again. */
	private static final double HOP = 8.0;

	private final MinecartAttack attack;
	private final Buffs buffs;
	private final Mending mending;
	private final Restock restock;

	private long healUntil;
	private long nextChaseAt;
	private long chasedAt;
	private @Nullable Vec3 chasedFrom;

	MinecartBrain(final ApexBot bot) {
		super(bot, Sorter.Layout.MINECART);
		this.attack = new MinecartAttack(bot);
		this.buffs = new Buffs(bot);
		this.mending = new Mending(bot, this.pearls, null, this.eating, null);
		this.restock = new Restock(bot, this.pearls, this.footwork, this.buffs, this.eating);
		this.nextChaseAt = bot.now() + bot.random().nextInt(FIRST_CHASE_TICKS);
	}

	@Override
	protected boolean continueChore() {
		return this.restock.tick() || !this.attack.isBusy() && !this.eating.isActive() && this.mending.tick();
	}

	@Override
	protected boolean continueAttack(final LivingEntity target) {
		return this.attack.tick(target);
	}

	@Override
	protected boolean retreat(final LivingEntity target) {
		if (!this.pearls.retreatIfClear(target, this.bot.tuning().retreatDist)) {
			return false;
		}

		this.healUntil = this.bot.now() + HEAL_TICKS;
		return true;
	}

	@Override
	protected boolean mustEat() {
		return this.bot.now() < this.healUntil || this.bot.health() <= this.bot.tuning().retreatHp;
	}

	@Override
	protected boolean prepare(final LivingEntity target, final Vec3 chest, final double distance) {
		if (!this.attack.isBusy() && (this.restock.start() || this.buffs.tick())) {
			return true;
		}

		if (this.wantsChase(target, chest, distance)) {
			this.attack.stop();
			this.pearls.throwAfter(target, chest);
			int pause = this.bot.tuning().tmChaseCd;
			this.chasedAt = this.bot.now();
			this.chasedFrom = this.bot.position();
			this.nextChaseAt = this.chasedAt + pause + this.bot.random().nextInt(pause / 2 + 1);
			return true;
		}

		if (!this.attack.isBusy() && this.attack.isStale() && this.pearls.throwOver(this.bot.awayFrom(target), HOP)) {
			return true;
		}

		this.attack.load(distance);
		return false;
	}

	private boolean wantsChase(final LivingEntity target, final Vec3 chest, final double distance) {
		Tuning tuning = this.bot.tuning();
		if (distance < tuning.pearlMinDist || this.bot.health() < tuning.pearlMinHp || this.bot.now() < this.nextChaseAt || !this.pearls.canThrow()) {
			return false;
		}

		// Someone with a pearl in the air is about to be somewhere else, quite likely here
		boolean onTheMove = target instanceof ServerPlayer player && !player.getEnderPearls().isEmpty();
		boolean useless = this.chasedFrom != null
			&& this.bot.now() - this.chasedAt < USELESS_PEARL_TICKS
			&& this.chasedFrom.closerThan(this.bot.position(), USELESS_PEARL);
		return !onTheMove && !useless && this.canThrowTowards(chest);
	}

	@Override
	protected boolean blowUp(final LivingEntity target, final double distance, final boolean clearing) {
		return this.attack.start(target, distance);
	}

	@Override
	protected boolean isIdle() {
		return this.attack.isIdle();
	}

	@Override
	protected boolean areHandsBusy() {
		return this.attack.isBusy();
	}

	@Override
	protected void freeHands() {
		this.attack.stop();
	}

	@Override
	protected boolean isChoreActive() {
		return this.restock.isActive() || this.mending.isActive();
	}

	@Override
	public int finished() {
		return this.attack.shots();
	}

	@Override
	protected double tooFar() {
		// With a minecart ready, stay out of its explosion. Otherwise get well inside the reach of the sword
		return this.attack.isReady() ? 4.1 : this.bot.tuning().reach - 0.3;
	}

	@Override
	protected double tooClose() {
		return this.attack.isReady() ? 3.0 : this.bot.tuning().reach - 1.4;
	}

	@Override
	public BotState state() {
		return this.restock.isActive() ? BotState.RESTOCKING : this.mending.isActive() ? BotState.MENDING : super.state();
	}

	@Override
	public void reset() {
		super.reset();
		this.mending.reset();
		this.restock.reset();
		this.chasedFrom = null;
	}

	@Override
	public void describe(final BotReport report) {
		this.attack.describe(report);
		super.describe(report);
		this.restock.describe(report);
		this.buffs.describe(report);
		this.mending.describe(report);
	}
}
