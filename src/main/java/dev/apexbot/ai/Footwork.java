package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Tuning;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Where the feet go during a fight: the way to the target, strafing, staying off dangerous ground, and stepping up. */
final class Footwork {
	/** Which way to go, as seen when facing the target: 1 is forward and left, -1 back and right. */
	record Step(int forward, int left) {
	}

	/** The sine of 22.5 degrees. Beyond that, a second key gets closer to the wanted direction. */
	private static final double DIAGONAL = 0.3827;

	private final ApexBot bot;
	private int strafe = 1;
	private long strafeUntil;

	Footwork(final ApexBot bot) {
		this.bot = bot;
	}

	Navigator.Route findRoute(final LivingEntity target) {
		return this.findRoute(target.position(), this.bot.tuning().reach, this.bot.tuning().maxDrop);
	}

	/** @param closeEnough within this distance, no route is needed */
	Navigator.Route findRoute(final Vec3 target, final double closeEnough, final int maxDrop) {
		Tuning tuning = this.bot.tuning();
		return this.bot.navigator()
			.update(
				this.bot.terrain(), this.bot.position(), this.bot.player().onGround() || this.bot.player().onClimbable(), target, closeEnough, maxDrop, tuning.pathNodes,
				tuning.pathReplan, this.bot.now()
			);
	}

	/** Adds strafing, and leaves out whatever is not safe. */
	Step choose(final Navigator.Route route, final Vec3 towards, final int wantedForward, final boolean strafing) {
		return this.keepSafe(route, towards, wantedForward, route == Navigator.Route.DIRECT && strafing ? this.strafe(towards) : 0);
	}

	/** The same step, or as much of it as is safe. Strafes the other way if only that is. */
	Step keepSafe(final Navigator.Route route, final Vec3 towards, final int wantedForward, final int wantedLeft) {
		int forward = wantedForward;
		int left = wantedLeft;
		if (route == Navigator.Route.DIRECT && this.bot.rule(Gamerule.PATHFINDING)) {
			if (forward != 0 && !this.isSafe(towards.scale(forward))) {
				forward = 0;
			}

			if (left != 0 && !this.isSafe(leftOf(towards).scale(left))) {
				left = -left;
				this.strafe = left;
				if (!this.isSafe(leftOf(towards).scale(left))) {
					left = 0;
				}
			}

			// Both keys together move diagonally, so check that too
			if (forward != 0 && left != 0 && !this.isSafe(towards.scale(forward).add(leftOf(towards).scale(left)).normalize())) {
				left = 0;
			}
		}

		return new Step(forward, left);
	}

	private int strafe(final Vec3 towards) {
		Tuning tuning = this.bot.tuning();
		if (this.bot.rule(Gamerule.STRAFING)) {
			RandomSource random = this.bot.random();
			if (this.bot.now() >= this.strafeUntil) {
				if (random.nextDouble() < tuning.strafeFlipChance) {
					this.strafe = -this.strafe;
				}

				this.strafeUntil = this.bot.now() + tuning.strafeMinTicks + random.nextInt(tuning.strafeExtraTicks);
			}

			Vec3 side = this.bot.position().add(leftOf(towards).scale(this.strafe * 0.9));
			if (this.bot.terrain().isSolid(side.x, side.y + 0.5, side.z)) {
				this.strafe = -this.strafe;
			}

			return this.strafe;
		}

		return 0;
	}

	static Vec3 leftOf(final Vec3 direction) {
		return new Vec3(direction.z, 0.0, -direction.x);
	}

	private boolean isSafe(final Vec3 direction) {
		return this.bot.terrain().isSafe(this.bot.position(), direction.x, direction.z, Navigator.STEP_AHEAD, this.bot.tuning().maxDrop);
	}

	/** Steps up, and out of water. */
	boolean mustJump(final Navigator.Route route, final Vec3 towards, final int forward) {
		Terrain terrain = this.bot.terrain();
		Vec3 pos = this.bot.position();
		boolean onGround = this.bot.player().onGround();
		if (route == Navigator.Route.FOLLOW) {
			Vec3 waypoint = this.bot.navigator().waypoint();
			boolean stepAhead = waypoint.y > pos.y + 0.6 && waypoint.subtract(pos).horizontalDistanceSqr() < 2.25;
			return terrain.isLiquid(pos) || onGround && (stepAhead || this.bot.navigator().isStuck());
		}

		if (forward <= 0) {
			return false;
		}

		Vec3 ahead = pos.add(towards.scale(0.9));
		return terrain.isLiquid(pos)
			|| onGround
				&& terrain.isSolid(ahead.x, ahead.y + 0.3, ahead.z)
				&& !terrain.isSolid(ahead.x, ahead.y + 1.3, ahead.z)
				&& !terrain.isSolid(ahead.x, ahead.y + 2.3, ahead.z);
	}

	/** Presses whichever keys lead in a direction, wherever the bot is looking. */
	void walk(final Vec3 direction, final boolean jump) {
		Step step = this.keysFor(direction);
		this.bot.press(step.forward, step.left, jump, step.forward > 0);
	}

	/** The same slowly, and without falling off anything. */
	void sneak(final Vec3 direction) {
		Step step = this.keysFor(direction);
		this.bot.pressSneaking(step.forward, step.left);
	}

	Step keysFor(final Vec3 direction) {
		if (direction.horizontalDistanceSqr() < 1.0E-6) {
			return new Step(0, 0);
		}

		Vec3 facing = Vec3.directionFromRotation(0.0F, this.bot.player().getYRot());
		Vec3 wanted = direction.multiply(1.0, 0.0, 1.0).normalize();
		return new Step(key(wanted.dot(facing)), key(wanted.dot(leftOf(facing))));
	}

	private static int key(final double share) {
		return share > DIAGONAL ? 1 : share < -DIAGONAL ? -1 : 0;
	}

	/** Follows the way to a place, on foot. */
	void walkTo(final Vec3 target, final boolean run) {
		this.walkTo(target, run, this.bot.tuning().maxDrop);
	}

	void walkTo(final Vec3 target, final boolean run, final int maxDrop) {
		Navigator.Route route = this.bot.rule(Gamerule.PATHFINDING) ? this.findRoute(target, 0.0, maxDrop) : Navigator.Route.DIRECT;
		Vec3 next = route == Navigator.Route.FOLLOW ? this.bot.navigator().waypoint() : target;
		Vec3 way = next.subtract(this.bot.position()).multiply(1.0, 0.0, 1.0);
		if (route == Navigator.Route.HOLD || way.lengthSqr() < 1.0E-4) {
			return;
		}

		Vec3 towards = way.normalize();
		this.bot.lookAt(new Vec3(next.x, this.bot.player().getEyeY(), next.z));
		boolean safe = route != Navigator.Route.DIRECT || !this.bot.rule(Gamerule.PATHFINDING)
			|| this.bot.terrain().isSafe(this.bot.position(), towards.x, towards.z, Navigator.STEP_AHEAD, maxDrop);
		int forward = safe ? 1 : 0;
		this.bot.press(forward, 0, this.mustJump(route, towards, forward), forward > 0 && run);
	}

	void describe(final BotReport report) {
		report.add("strafing", this.strafe > 0 ? "left" : "right");
	}
}
