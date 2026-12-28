package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The fight itself: getting to the target, aiming, strafing, blocking, and hitting at the right moment. */
final class Melee {
	/** Everything about this tick that several decisions depend on. */
	private record Situation(LivingEntity target, Vec3 aimPoint, double distance, Vec3 towards, Navigator.Route route, boolean aligned) {
	}

	/** So soon after a hit, the sword has to charge anyway. */
	private static final int AFTER_HIT = 1;
	/** This far out of reach, there is time for something else before the next hit. */
	private static final double OUT_OF_REACH = 1.0;
	/** From the jump to the moment when a chained hit should be possible: a little after the fall begins. */
	private static final int CHARGE_IN_FLIGHT = 2;
	/** Chained jumps start this far outside of its reach, because the bot flies towards the target. */
	private static final double LEAP = 1.2;
	/** With the target further away than this, the bot sprints until it has to fall. */
	private static final double SPRINT_LEAP = 2.5;
	private static final double RISING = 0.2;
	/** Between the web at the feet of a target and the top of its head, even if it sneaks. */
	private static final double ABOVE_WEB = 1.3;
	private static final double FEET = 0.1;
	/** Further away than this, it does not matter yet. */
	private static final double WEB_CHECK_DISTANCE = 6.0;

	private final ApexBot bot;
	private final TotemSwap totem;
	private final WebBreak webBreak;

	private final AttributeSwap swap;
	private final Footwork footwork;

	private @Nullable Vec3 aim;

	private long lastAttackAt = -1000L;
	private boolean wantsCrit;
	/** Jumps again as soon as it lands, so that the sword charges in the air. */
	private boolean chaining;
	private long critReadyAt;
	private long critJumpAt = -1000L;
	private long comboHitAt = -1000L;

	private boolean blocking;
	/** Until the next hit. */
	private boolean wantsBlock;
	private long blockingSince;
	private long noBlockUntil;

	/** When to look whether the last hit did anything, or -1. */
	private long checkHitAt = -1L;
	private float healthBeforeHit;
	private boolean checkedHitWasSword;
	private boolean breakShield;
	private long noAxeUntil;
	private int hits;

	Melee(final ApexBot bot, final TotemSwap totem, final WebBreak webBreak) {
		this.bot = bot;
		this.totem = totem;
		this.webBreak = webBreak;
		this.footwork = new Footwork(bot);
		this.swap = new AttributeSwap(bot);
		this.swap.decide();
	}

	/** How often the bot has struck. */
	int hits() {
		return this.hits;
	}

	/** Whether the bot can take something else in hand for a moment without missing a hit. */
	boolean canSpareItsHands(final LivingEntity target) {
		return this.bot.now() - this.lastAttackAt <= AFTER_HIT
			|| this.bot.player().getEyePosition().distanceTo(this.aimPoint(target)) > this.bot.tuning().reach + OUT_OF_REACH;
	}

	/** Something else took over for a while. */
	void interrupt() {
		this.blocking = false;
		this.checkHitAt = -1L;
	}

	void reset() {
		this.interrupt();
		this.aim = null;
		this.breakShield = false;
		this.chaining = false;
	}

	/** Where to aim: the chest, or whatever part is not covered by cobwebs. They catch hits like any other block. */
	Vec3 aimPoint(final LivingEntity target) {
		Vec3 usual = target.position().add(0.0, this.webBreak.shouldAimLow() ? FEET : 0.9, 0.0);
		Vec3 eye = this.bot.player().getEyePosition();
		if (!eye.closerThan(usual, WEB_CHECK_DISTANCE) || !Webs.isBetween(this.bot.terrain(), eye, usual)) {
			return usual;
		}

		Vec3 high = target.position().add(0.0, ABOVE_WEB, 0.0);
		return Webs.isBetween(this.bot.terrain(), eye, high) ? target.position().add(0.0, FEET, 0.0) : high;
	}

	void tick(final LivingEntity target) {
		Tuning tuning = this.bot.tuning();
		Situation situation = this.look(target);
		this.checkLastHit(target);
		boolean recovering = this.isRecovering();
		boolean hotbarShield = (recovering || !this.totem.isActive()) && this.bot.has(Hotbar.TOTEM, BotItems.SHIELD) && !this.bot.has(Hotbar.OFFHAND, BotItems.SHIELD);

		// Weapon
		boolean hasAxe = this.bot.rule(Gamerule.AXE_SWAP) && this.bot.has(Hotbar.AXE, BotItems.AXE);
		// With a swap, the axe comes out only for the hit itself
		boolean axe = !recovering && this.breakShield && hasAxe && !this.swap.isWanted();
		int weapon = recovering ? Hotbar.TOTEM : axe ? Hotbar.AXE : Hotbar.SWORD;
		boolean shieldInHand = hotbarShield && this.blocking && weapon == Hotbar.SWORD;
		if (!shieldInHand && this.bot.controls().selectedSlot() != weapon) {
			this.bot.controls().selectSlot(weapon);
			// Changing weapons restarts the attack cooldown
			this.lastAttackAt = axe ? this.bot.now() - (tuning.axeCd - tuning.axeSwapDelay) : this.bot.now();
		}

		boolean combo = this.bot.mode() == CombatMode.SWORD && !recovering && !axe && this.isComboEnabled();
		int cooldown = axe ? tuning.axeCd : combo ? Math.max(tuning.swordCd, tuning.comboCd) : tuning.swordCd;
		boolean ready = !recovering && this.bot.now() - this.lastAttackAt >= cooldown;

		int forward = this.forward(situation, combo, recovering);
		Footwork.Step step = this.footwork.choose(situation.route, situation.towards, forward, situation.distance <= 5.0);
		forward = step.forward();
		// With water or a pearl it would be getting out already. Without, it walks, and goes on hitting
		Vec3 outOfWeb = Webs.wayOut(this.bot.terrain(), this.bot.player());
		if (outOfWeb != null) {
			step = this.footwork.keysFor(outOfWeb);
			forward = step.forward();
		}

		boolean chain = this.chaining && !combo && !axe && !recovering && this.bot.rule(Gamerule.CRIT_JUMP) && this.canCrit();
		// Strafing would cost it the ground it has to make up after each hit. But it is the way around a cobweb right ahead
		int left = forward > 0 && outOfWeb == null && chain && situation.distance > SPRINT_LEAP ? 0 : step.left();
		boolean jump = this.footwork.mustJump(situation.route, situation.towards, forward);
		boolean block = !chain && this.shouldBlock(situation, ready, recovering, combo, hotbarShield, weapon);

		if (chain && this.bot.player().onGround() && !this.blocking && situation.aligned && situation.distance <= tuning.reach + (forward > 0 ? LEAP : 0.0)
			&& cooldown - (this.bot.now() - this.lastAttackAt) <= tuning.critJumpDelay + CHARGE_IN_FLIGHT && this.canLeap(situation, forward)) {
			jump = true;
			this.startLeap(situation);
		}

		// Attack
		boolean attack = false;
		int swapTo = -1;
		if (ready && situation.aligned && situation.distance <= tuning.reach) {
			boolean go = true;
			boolean onGround = this.bot.player().onGround();
			if (this.wantsCrit && !combo && this.bot.rule(Gamerule.CRIT_JUMP) && this.canCrit()) {
				if (jump && this.critJumpAt == this.bot.now()) {
					go = false;
				} else if (onGround && this.bot.now() >= this.critReadyAt && this.canLeap(situation, forward)) {
					jump = true;
					go = false;
					// Holding the shield up would slow the leap down, and delay the hit
					block = false;
					this.startLeap(situation);
				} else if (!onGround && this.bot.player().getKnownMovement().y > -0.03) {
					go = false;
				}
			}

			if (go && this.blocking) {
				// The shield has to come down first
				this.noBlockUntil = this.bot.now() + 6L;
				block = false;
				go = false;
			}

			if (go && this.bot.now() - this.critJumpAt >= tuning.critJumpDelay) {
				attack = true;
				block = false;
				boolean mayBreak = hasAxe && !axe && this.bot.now() >= this.noAxeUntil;
				int breaker = mayBreak && this.bot.controls().selectedSlot() == Hotbar.SWORD ? this.swap.againstShield(target) : -1;
				swapTo = breaker >= 0 || axe ? breaker : this.swap.forDamage(target);
				this.onAttack(target, combo, axe || breaker >= 0, hotbarShield);
			}
		}

		if (hotbarShield && weapon == Hotbar.SWORD && block != this.blocking) {
			this.bot.controls().selectSlot(block ? Hotbar.TOTEM : Hotbar.SWORD);
			if (!block) {
				this.lastAttackAt = this.bot.now();
				attack = false;
			}
		}

		if (block && !this.blocking) {
			this.blockingSince = this.bot.now();
		}

		this.blocking = block;
		// A crit needs the bot to not be sprinting, which only ends by letting go of forward
		boolean critJump = this.bot.now() - this.critJumpAt < critFlight(tuning) && !combo;
		boolean catchUp = chain && situation.distance > SPRINT_LEAP && (this.bot.player().onGround() || this.bot.player().getKnownMovement().y > RISING);
		if (critJump && !catchUp && !this.bot.player().onGround() && this.bot.player().isSprinting()) {
			forward = 0;
		}

		this.bot.press(forward, left, jump, forward > 0 && (!critJump || catchUp));
		if (attack) {
			this.swap.hit(swapTo);
		} else if (block) {
			this.bot.holdUse();
		}
	}

	/** Has its totem in the offhand, and keeps away until it feels better. */
	private boolean isRecovering() {
		return this.totem.isActive() && !this.bot.tuning().fightWithTotem;
	}

	private void startLeap(final Situation situation) {
		Tuning tuning = this.bot.tuning();
		this.noBlockUntil = this.bot.now() + critFlight(tuning);
		this.critJumpAt = this.bot.now();
		this.critReadyAt = this.bot.now() + (situation.distance > 2.0 ? tuning.critJumpCdFar : tuning.critJumpCdNear);
	}

	private static int critFlight(final Tuning tuning) {
		return tuning.critJumpDelay + 8;
	}

	private boolean isComboEnabled() {
		Boolean rule = this.bot.rules().get(Gamerule.COMBO);
		return rule != null ? rule : this.bot.tuning().comboByDefault;
	}

	// ---- Aiming ----

	private Situation look(final LivingEntity target) {
		Tuning tuning = this.bot.tuning();
		Vec3 pos = this.bot.position();
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 point = this.aimPoint(target);
		Vec3 towards = this.bot.awayFrom(target).reverse();
		Navigator navigator = this.bot.navigator();
		Navigator.Route route = this.bot.rule(Gamerule.PATHFINDING) && !this.isRecovering()
			? this.footwork.findRoute(target)
			: Navigator.Route.DIRECT;

		boolean aligned = false;
		if (route == Navigator.Route.FOLLOW) {
			// Face the waypoint exactly: smoothing would swing the bot over edges
			Vec3 waypoint = navigator.waypoint();
			this.aim = new Vec3(waypoint.x, eye.y, waypoint.z);
		} else {
			if (this.aim == null) {
				this.aim = point;
			}

			// Two steps, so that the aim keeps up with a fast target
			for (int i = 0; i < 2; i++) {
				Vec3 noisy = point.add(this.jitter(), this.jitter(), this.jitter());
				this.aim = this.aim.lerp(noisy, tuning.aimSpeed);
			}

			aligned = this.aim.distanceToSqr(point) < 0.25;
		}

		this.bot.lookAt(this.aim);
		return new Situation(target, point, eye.distanceTo(point), towards, route, aligned);
	}

	private double jitter() {
		return (this.bot.random().nextDouble() * 2.0 - 1.0) * this.bot.tuning().aimJitter;
	}

	// ---- Hitting ----

	private void onAttack(final LivingEntity target, final boolean combo, final boolean axe, final boolean hotbarShield) {
		Tuning tuning = this.bot.tuning();
		long now = this.bot.now();
		this.hits++;
		this.critJumpAt = -1000L;
		if (combo) {
			this.comboHitAt = now;
		}

		this.lastAttackAt = now;
		this.swap.decide();
		this.checkHitAt = now + tuning.hitCheck;
		this.healthBeforeHit = target.getHealth() + target.getAbsorptionAmount();
		this.checkedHitWasSword = !axe;
		this.noBlockUntil = now + (hotbarShield ? 1L : 4L);
		this.wantsCrit = this.bot.random().nextDouble() < tuning.critChance;
		this.chaining = this.wantsCrit && this.bot.random().nextDouble() < tuning.critChain;
		this.wantsBlock = this.bot.random().nextDouble() < tuning.blockChance;
		if (axe) {
			this.breakShield = false;
			this.noAxeUntil = now + tuning.axeLockout;
		}
	}

	/** A hit that did nothing to someone holding a shield means: get the axe. */
	private void checkLastHit(final LivingEntity target) {
		if (this.checkHitAt < 0L || this.bot.now() < this.checkHitAt) {
			return;
		}

		this.checkHitAt = -1L;
		if (target.getHealth() + target.getAbsorptionAmount() < this.healthBeforeHit) {
			this.breakShield = false;
		} else if (this.checkedHitWasSword && BotItems.holdsShield(target) && this.bot.now() >= this.noAxeUntil) {
			this.breakShield = true;
		}
	}

	/** Vanilla allows no critical hits there, and waiting to fall could take forever. */
	private boolean canCrit() {
		return Webs.atFeet(this.bot.terrain(), this.bot.player()) == null && !this.bot.player().isInWater() && !this.bot.player().isInLava() && !this.bot.player().onClimbable();
	}

	private boolean canLeap(final Situation situation, final int forward) {
		return forward <= 0
			|| !this.bot.rule(Gamerule.PATHFINDING)
			|| this.bot.terrain().isSafe(this.bot.position(), situation.towards.x, situation.towards.z, 2.5, this.bot.tuning().maxDrop);
	}

	// ---- Moving ----

	private int forward(final Situation situation, final boolean combo, final boolean recovering) {
		if (situation.route == Navigator.Route.FOLLOW) {
			return 1;
		} else if (situation.route == Navigator.Route.HOLD) {
			return 0;
		} else if (combo) {
			// Keep sprinting into the target, letting go briefly after each hit
			return this.bot.now() - this.comboHitAt <= this.bot.tuning().comboReset ? 0 : situation.distance > 1.2 ? 1 : -1;
		} else if (recovering) {
			return situation.distance < 8.0 ? -1 : 0;
		}

		return situation.distance > 2.7 ? 1 : situation.distance < 1.9 ? -1 : 0;
	}

	// ---- Blocking ----

	private boolean shouldBlock(
		final Situation situation, final boolean ready, final boolean recovering, final boolean combo, final boolean hotbarShield, final int weapon
	) {
		Tuning tuning = this.bot.tuning();
		if (!this.bot.rule(Gamerule.SHIELDING) || !hotbarShield && !BotItems.holdsShield(this.bot.player())) {
			return false;
		}

		if (recovering) {
			return true;
		}

		// A hotbar shield replaces the sword, so only block right after a hit or while still closing in
		if (hotbarShield
			&& (weapon != Hotbar.SWORD || this.bot.now() - this.lastAttackAt >= tuning.hotbarShieldWindow && situation.distance <= tuning.reach + 1.0)) {
			return false;
		}

		// Once the bot can hit again, it goes in. Behind a shield it would be too slow to ever get there
		if (situation.route == Navigator.Route.FOLLOW || combo || ready || !this.wantsBlock) {
			return false;
		}

		if (this.blocking && this.bot.now() - this.blockingSince < tuning.shieldMinHold) {
			return true;
		}

		Vec3 soon = situation.aimPoint.add(situation.target.getKnownMovement().scale(tuning.shieldPredictTicks));
		double distanceSoon = this.bot.player().getEyePosition().distanceTo(soon);
		return this.bot.now() >= this.noBlockUntil
			&& distanceSoon < tuning.blockDist + (this.blocking ? tuning.shieldHysteresis : 0.0);
	}

	void describe(final BotReport report) {
		report.topic("Melee")
			.add(this.blocking ? "blocking" : "not blocking")
			.addIf(this.wantsCrit, "wants a critical hit")
			.addIf(this.chaining, "chaining")
			.addIf(this.breakShield, "wants to break a shield")
			.addIf(this.swap.isWanted(), "wants to swap")
			.ready("crit jump", this.critReadyAt)
			.ready("axe", this.noAxeUntil)
			.until("no blocking", this.noBlockUntil);
		this.footwork.describe(report);
		if (this.lastAttackAt >= 0L) {
			report.since("last swing", this.lastAttackAt);
		}
	}
}
