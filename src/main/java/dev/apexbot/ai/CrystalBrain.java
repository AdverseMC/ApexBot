package dev.apexbot.ai;

import dev.apexbot.config.Tuning;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Crystal PvP: blows the target up with {@link CrystalAttack}, and shoots slow falling arrows from further away. */
final class CrystalBrain extends ExplosiveBrain {
	private static final double TOO_FAR = 3.5;
	private static final double TOO_CLOSE = 2.5;

	private final SlowFallingShot shot;
	private final CrystalAttack attack;

	CrystalBrain(final ApexBot bot) {
		super(bot, Sorter.Layout.CRYSTAL);
		this.shot = new SlowFallingShot(bot);
		this.attack = new CrystalAttack(bot);
	}

	@Override
	protected boolean prepare(final LivingEntity target, final Vec3 chest, final double distance) {
		Tuning tuning = this.bot.tuning();
		if (distance >= tuning.pearlMinDist && this.bot.health() >= tuning.pearlMinHp && this.pearls.canChase() && this.canThrowTowards(chest)) {
			this.shot.stop();
			this.pearls.throwAfter(target, chest);
			return true;
		}

		return this.shot.tick(target, chest, distance);
	}

	@Override
	protected boolean blowUp(final LivingEntity target, final double distance, final boolean clearing) {
		return this.attack.tick(target, clearing);
	}

	@Override
	protected boolean isIdle() {
		return this.attack.isIdle();
	}

	@Override
	protected boolean areHandsBusy() {
		return this.shot.isActive();
	}

	@Override
	protected void freeHands() {
		this.shot.stop();
	}

	@Override
	public int finished() {
		return this.attack.explosions();
	}

	@Override
	protected double tooFar() {
		// With nothing to blow up, get close enough for the sword
		return this.attack.isStalled() ? Math.min(TOO_FAR, this.bot.tuning().reach - 0.2) : TOO_FAR;
	}

	@Override
	protected double tooClose() {
		return TOO_CLOSE;
	}

	@Override
	public void reset() {
		super.reset();
		this.attack.reset();
	}

	@Override
	public void describe(final BotReport report) {
		this.attack.describe(report);
		super.describe(report);
		this.shot.describe(report);
	}
}
