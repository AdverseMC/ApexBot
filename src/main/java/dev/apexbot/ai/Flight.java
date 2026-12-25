package dev.apexbot.ai;

import dev.apexbot.ai.MovePlan.Beat;
import dev.apexbot.ai.MovePlan.Kind;
import dev.apexbot.ai.MovePlan.Step;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flies the part of a taught move that is done with an elytra. Fireworks burn for a random time and nobody presses a key twice at the same moment, so
 * repeating the keys would end somewhere else each time. Instead, the bot follows the recorded path around its opponent on the way out, and on the
 * way in it aims at them, wherever it comes from.
 */
final class Flight {
	/** How far ahead on the recorded path the bot aims, in ticks. */
	private static final int AHEAD = 8;
	private static final float MAX_CORRECTION_SIDEWAYS = 40.0F;
	private static final float MAX_CORRECTION_UP = 20.0F;
	/** Closer than this, a spear has to point right at them. Before that, the bot looks past them to correct its course. */
	private static final double AIM_DISTANCE = 7.0;
	private static final double COURSE_CORRECTION = 0.6;
	private static final int MAX_LEAD = 15;
	/** Rising faster than this after a jump, it is too early to open the elytra. */
	private static final double RISING = 0.15;
	private static final double LOOK_AHEAD = 10.0;
	private static final float OVER_OBSTACLES = -45.0F;
	private static final float LANDING_PITCH = 10.0F;

	private final ApexBot bot;
	private final MovePlan plan;
	private final LivingEntity target;
	/** By how much the recording is turned, in degrees. */
	private float turned;

	Flight(final ApexBot bot, final MovePlan plan, final LivingEntity target) {
		this.bot = bot;
		this.plan = plan;
		this.target = target;
	}

	/** Turns the recorded path so that the opponent is where they were in this beat. */
	void begin(final int beat) {
		Vec3 recorded = this.beat(beat).offset().scale(-1.0);
		this.turned = MovePlan.yawTo(this.target.position().subtract(this.bot.position())) - MovePlan.yawTo(recorded);
	}

	/** After flying past the opponent, the way out goes on in the same direction. */
	void goOn(final int beat) {
		Vec3 recorded = this.beat(beat + 1).offset().subtract(this.beat(beat).offset());
		Vec3 velocity = this.bot.body().velocity();
		if (velocity.horizontalDistance() > 0.3 && recorded.horizontalDistance() > 0.1) {
			this.turned = MovePlan.yawTo(velocity) - MovePlan.yawTo(recorded);
		} else {
			this.begin(beat);
		}
	}

	private Beat beat(final int index) {
		return this.plan.beats.get(Math.clamp(index, 0, this.plan.beats.size() - 1));
	}

	boolean isGliding() {
		return this.bot.player().isFallFlying();
	}

	/** The middle of the opponent, seen from the bot's eyes. */
	Vec3 way() {
		return this.target.getBoundingBox().getCenter().subtract(this.bot.player().getEyePosition());
	}

	/** Whether the bot has turned around, to fly at the opponent. */
	boolean isApproaching(final int clock, final @Nullable Step next) {
		return next != null && next.kind() == Kind.CHARGE && clock + 1 >= this.plan.turnBefore(next);
	}

	// ---- Looking ----

	/** Where to look, as yaw and pitch. */
	Vec2 view(final int clock, final @Nullable Step next) {
		int charge = this.plan.nextCharge(clock + 1);
		boolean approaching = this.isApproaching(clock, next) || charge >= 0 && clock + 1 >= this.plan.turnBefore(this.plan.steps.get(charge));
		return approaching ? this.towardsTarget() : this.alongPath(clock, charge);
	}

	private Vec2 towardsTarget() {
		Vec3 velocity = this.bot.body().velocity();
		double speed = velocity.length();
		Vec3 way = this.way();
		double ticks = Math.min(way.length() / Math.max(speed, 0.5), MAX_LEAD);
		way = way.add(this.target.getKnownMovement().multiply(ticks, 0.0, ticks));
		Vec3 direction = way.normalize();
		if (way.length() > AIM_DISTANCE && speed > 0.3 && this.isGliding()) {
			direction = direction.add(direction.subtract(velocity.scale(1.0 / speed)).scale(COURSE_CORRECTION)).normalize();
		}

		return new Vec2(MovePlan.yawTo(direction), pitchOf(direction));
	}

	/** Looks where they looked, and a bit to the side if the bot has drifted off the path. */
	private Vec2 alongPath(final int clock, final int charge) {
		Beat now = this.beat(clock + 1);
		float yaw = now.view().x + this.turned;
		float pitch = now.view().y;
		int last = charge < 0 ? this.plan.beats.size() - 1 : this.plan.turnBefore(this.plan.steps.get(charge));
		int later = Math.min(clock + 1 + AHEAD, last);
		if (!this.bot.player().onGround() && later > clock + 3) {
			Vec3 recorded = this.beat(later).offset().subtract(now.offset()).yRot(-this.turned * Mth.DEG_TO_RAD);
			Vec3 needed = this.target.position().add(this.beat(later).offset().yRot(-this.turned * Mth.DEG_TO_RAD)).subtract(this.bot.position());
			if (recorded.horizontalDistance() > 2.0 && needed.horizontalDistance() > 2.0) {
				yaw += Math.clamp(Mth.wrapDegrees(MovePlan.yawTo(needed) - MovePlan.yawTo(recorded)), -MAX_CORRECTION_SIDEWAYS, MAX_CORRECTION_SIDEWAYS);
				pitch += Math.clamp(pitchOf(needed) - pitchOf(recorded), -MAX_CORRECTION_UP, MAX_CORRECTION_UP);
			}
		}

		Vec3 eye = this.bot.player().getEyePosition();
		Vec3 ahead = Vec3.directionFromRotation(Math.min(pitch, 0.0F), yaw).scale(LOOK_AHEAD);
		if (this.isGliding() && !this.bot.terrain().isClear(eye, eye.add(ahead), 2 * (int)LOOK_AHEAD)) {
			pitch = Math.min(pitch, OVER_OBSTACLES);
		}

		return new Vec2(yaw, Math.clamp(pitch, -90.0F, 90.0F));
	}

	/** The recording is over, but the bot is still in the air. */
	Vec2 landing() {
		return new Vec2(this.bot.player().getYRot(), LANDING_PITCH);
	}

	private static float pitchOf(final Vec3 way) {
		return (float)(-Mth.atan2(way.y, way.horizontalDistance()) * 180.0 / Math.PI);
	}

	// ---- Keys ----

	/** @param mustGlide what comes next works only while gliding */
	void press(final int clock, final boolean mustGlide) {
		Beat beat = this.beat(clock + 1);
		Input keys = beat.keys();
		boolean onGround = this.bot.player().onGround();
		boolean jump = onGround && keys.jump();
		if ((mustGlide || beat.gliding()) && !this.isGliding() && this.bot.has(Hotbar.CHEST, BotItems.GLIDER)) {
			// Holding the key does nothing: it has to be pressed again in the air
			boolean pressed = this.bot.controls().input().jump();
			jump = !pressed && (onGround || this.bot.body().velocity().y < RISING);
		}

		boolean forward = keys.forward() || mustGlide && onGround;
		if (jump) {
			this.bot.leap();
		}

		this.bot.press(new Input(forward, keys.backward(), keys.left(), keys.right(), jump, false, forward));
	}
}
