package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import java.util.UUID;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Throws ender pearls: after a target that got away, or away from one when health is low, leaving cobwebs behind. */
final class Pearls {
	private static final int WEBS = 3;
	private static final double MAX_AIM_DISTANCE = 45.0;
	/** Blocks per tick. */
	private static final double PEARL_SPEED = 1.5;
	/** A pearl thrown almost straight up is in the air for about 84 ticks. With drag, its sideways speed carries it 57 times as far as in the first. */
	private static final double STEEP_RANGE = PEARL_SPEED * 57.0;
	private static final int OPEN_SKY = 16;
	private static final int NO_CHASE_TICKS = 100;
	private static final int CLEAR_FLIGHT = 12;
	private static final int[] RETREAT_ANGLES = {0, 45, -45, 90, -90};
	private static final int[] ESCAPE_ANGLES = {0, 45, -45, 90, -90, 135, -135, 180};

	private final ApexBot bot;
	private final @Nullable WebEscape webEscape;
	private long nextAt;
	private long nextRetreatAt;
	private long thrownAt = -1L;
	private @Nullable Vec3 lastPosition;
	private int websToPlace;

	private @Nullable UUID followed;
	private Vec3 followedAt = Vec3.ZERO;
	private long chaseUntil;
	private long noChaseUntil;

	/** @param webEscape has to leave the cobwebs alone that cover a retreat. Null if the bot does not place any */
	Pearls(final ApexBot bot, final @Nullable WebEscape webEscape) {
		this.bot = bot;
		this.webEscape = webEscape;
	}

	void reset() {
		this.websToPlace = 0;
		this.thrownAt = -1L;
		this.followed = null;
	}

	boolean hasPearl() {
		return this.bot.has(Hotbar.PEARL, BotItems.PEARL);
	}

	boolean canThrow() {
		return this.bot.rule(Gamerule.PEARLING)
			&& this.thrownAt < 0L
			&& this.bot.now() >= this.nextAt
			&& this.hasPearl()
			&& !this.bot.player().getCooldowns().isOnCooldown(this.bot.item(Hotbar.PEARL));
	}

	/** Can throw one soon. */
	boolean isWaiting() {
		return this.bot.rule(Gamerule.PEARLING) && this.hasPearl() && !this.canThrow();
	}

	/** Throws at a point. The point must already allow for the pearl's arc. */
	void throwAt(final Vec3 aim) {
		this.bot.lookAt(aim);
		this.bot.useSlot(Hotbar.PEARL);
		this.nextAt = this.bot.now() + this.bot.tuning().pearlCd;
		this.thrownAt = this.bot.now();
	}

	boolean isInFlight() {
		return this.thrownAt >= 0L;
	}

	// ---- Getting away ----

	boolean canRetreat() {
		return this.bot.now() >= this.nextRetreatAt && this.canThrow();
	}

	/** Low on health with an enemy close. */
	boolean wantsRetreat() {
		Tuning tuning = this.bot.tuning();
		return this.bot.health() < tuning.retreatHp && this.bot.targetWithin(tuning.retreatEnemyDist) && this.canRetreat();
	}

	void retreatFrom(final LivingEntity threat, final double distance) {
		this.nextRetreatAt = this.bot.now() + this.bot.tuning().retreatCd;
		this.throwAt(this.bot.player().getEyePosition().add(this.bot.awayFrom(threat).scale(distance)).add(0.0, distance * this.bot.tuning().retreatUp, 0.0));
	}

	/**
	 * The same, but not into a wall: to a side if need be.
	 *
	 * @return false if the bot is cornered
	 */
	boolean retreatIfClear(final LivingEntity threat, final double distance) {
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 away = this.bot.awayFrom(threat);
		for (int angle : RETREAT_ANGLES) {
			Vec3 aim = eye.add(away.yRot(angle * Mth.DEG_TO_RAD).scale(distance)).add(0.0, distance * this.bot.tuning().retreatUp, 0.0);
			if (this.bot.terrain().isClear(eye, eye.add(aim.subtract(eye).normalize().scale(CLEAR_FLIGHT)), 2 * CLEAR_FLIGHT)) {
				this.nextRetreatAt = this.bot.now() + this.bot.tuning().retreatCd;
				this.throwAt(aim);
				return true;
			}
		}

		return false;
	}

	/**
	 * Away from a point while flying up. Thrown level and against that movement, because the pearl has to land before the bot does.
	 *
	 * @return false if there are walls all around
	 */
	boolean retreatInTheAir(final Vec3 threat) {
		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 gap = new Vec3(eye.x - threat.x, 0.0, eye.z - threat.z);
		Vec3 away = gap.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0.0F, this.bot.player().getYRot()) : gap.normalize();
		Vec3 own = this.bot.player().getKnownMovement();
		for (int angle : ESCAPE_ANGLES) {
			Vec3 way = away.yRot(angle * Mth.DEG_TO_RAD);
			if (this.bot.terrain().isClear(eye, eye.add(way.scale(2.0 * CLEAR_FLIGHT)), 2 * CLEAR_FLIGHT)) {
				this.nextRetreatAt = this.bot.now() + this.bot.tuning().retreatCd;
				this.throwAt(eye.add(way.scale(PEARL_SPEED).add(0.0, 0.15, 0.0).subtract(own).scale(10.0)));
				return true;
			}
		}

		return false;
	}

	/** Also covers the retreat with cobwebs, placed where the bot stands until the pearl lands. */
	void retreatBehindWebs(final LivingEntity threat) {
		this.retreatFrom(threat, this.bot.tuning().retreatDist);
		this.websToPlace = this.bot.rule(Gamerule.WEB_BUBBLE) ? WEBS : 0;
	}

	/** @return true while placing cobwebs */
	boolean placeWebs() {
		if (this.websToPlace == 0) {
			return false;
		}

		if (!this.bot.fetch(Hotbar.COBWEB, BotItems.COBWEB)) {
			this.websToPlace = 0;
			return false;
		}

		this.websToPlace--;
		if (this.webEscape != null) {
			this.webEscape.pauseUntil(this.bot.now() + 40L);
		}

		this.bot.lookDown();
		this.bot.useSlot(Hotbar.COBWEB);
		return true;
	}

	/** Notices when the pearl has landed. */
	void watchFlight() {
		Vec3 pos = this.bot.position();
		if (this.thrownAt >= 0L
			&& (this.lastPosition != null && pos.distanceToSqr(this.lastPosition) >= 4.0 || this.bot.now() - this.thrownAt > this.bot.tuning().pearlTimeout)) {
			this.thrownAt = -1L;
		}

		this.lastPosition = pos;
	}

	// ---- Chasing ----

	/** @return true if the bot threw one after the target */
	boolean chase(final LivingEntity target, final Vec3 chest) {
		Tuning tuning = this.bot.tuning();
		long now = this.bot.now();
		Vec3 velocity = target.getKnownMovement();
		if (target.getUUID().equals(this.followed) && target.position().distanceToSqr(this.followedAt) >= tuning.pearlJump * tuning.pearlJump) {
			this.chaseUntil = now + tuning.pearlWindow;
			velocity = Vec3.ZERO;
		}

		this.followed = target.getUUID();
		this.followedAt = target.position();
		double distance = this.bot.player().getEyePosition().distanceTo(chest);
		if (distance >= tuning.flyDist && this.isFarAboveGround(target)) {
			this.chaseUntil = now + tuning.pearlWindow;
		}

		if (now >= this.chaseUntil || now < this.noChaseUntil || distance < tuning.pearlMinDist || this.bot.health() < tuning.pearlMinHp || !this.canThrow()) {
			return false;
		}

		if (this.bot.random().nextDouble() >= tuning.pearlChaseChance && this.bot.find(BotItems.ELYTRA) >= 0 && this.bot.find(BotItems.ROCKET) >= 0) {
			// Deciding anew every tick would make even a small chance a certainty
			this.noChaseUntil = now + NO_CHASE_TICKS;
			return false;
		}

		this.throwAfter(target, chest, velocity);
		return true;
	}

	/** Throws one to where the target should be by then. */
	void throwAfter(final LivingEntity target, final Vec3 chest) {
		this.throwAfter(target, chest, target.getKnownMovement());
	}

	private void throwAfter(final LivingEntity target, final Vec3 chest, final Vec3 velocity) {
		Tuning tuning = this.bot.tuning();
		double aimDistance = Math.min(this.bot.player().getEyePosition().distanceTo(chest), MAX_AIM_DISTANCE);
		// A pearl also gets the movement of whoever throws it, except up and down while on the ground
		Vec3 own = this.bot.player().getKnownMovement();
		Vec3 drift = new Vec3(own.x, this.bot.player().onGround() ? 0.0 : own.y, own.z);
		this.throwAt(
			chest.add(velocity.scale(tuning.pearlLead).subtract(drift).scale(aimDistance / PEARL_SPEED)).add(0.0, tuning.pearlArc * aimDistance * aimDistance, 0.0)
		);
	}

	/**
	 * Out of a crater: almost straight up, to come down about that many blocks away, or less if the edge is in the way.
	 *
	 * @return false if there is no pearl or no open sky
	 */
	boolean throwOver(final Vec3 direction, final double range) {
		if (this.bot.health() < this.bot.tuning().pearlMinHp || !this.canThrow()) {
			return false;
		}

		Vec3 eye = this.bot.player().getEyePosition();
		double farthest = Math.min(range / STEEP_RANGE, 0.5);
		for (double sideways = farthest; sideways > farthest / 5.0; sideways /= 2.0) {
			for (Vec3 way : new Vec3[] {direction, direction.reverse()}) {
				Vec3 aim = way.scale(sideways).add(0.0, Math.sqrt(1.0 - sideways * sideways), 0.0);
				if (this.bot.terrain().isClear(eye, eye.add(aim.scale(OPEN_SKY)), 2 * OPEN_SKY)) {
					this.throwAt(eye.add(aim.scale(10.0)));
					return true;
				}
			}
		}

		return false;
	}

	private boolean isFarAboveGround(final LivingEntity target) {
		for (int depth = 1; depth <= 3; depth++) {
			if (this.bot.terrain().isSolid(target.getX(), target.getY() - depth, target.getZ())) {
				return false;
			}
		}

		return true;
	}

	void describe(final BotReport report) {
		report.topic("Pearls")
			.add(this.isInFlight() ? "in the air" : this.hasPearl() ? "has some" : "none")
			.ready("throw", this.nextAt)
			.ready("retreat", this.nextRetreatAt)
			.until("chasing", this.chaseUntil)
			.addIf(this.websToPlace > 0, this.websToPlace + " cobwebs to place");
	}
}
