package dev.apexbot.ai.nav;

import dev.apexbot.ai.nav.JumpBody.Abilities;
import net.minecraft.world.phys.Vec3;

/**
 * Finds out, tick by tick, how to jump from one block to another, by trying it in {@link JumpBody} first. The same code tells the
 * {@link JumpTable} which jumps are possible at all and the bot which keys to press, so the two always agree.
 */
public final class JumpPlanner {
	/**
	 * Where a jump leads, seen from the block it starts at.
	 *
	 * @param sideX for a neo, a jump around a wall that stands in the way: the side on which it goes past, as 1 or -1. Otherwise 0
	 * @param sideZ the same for walls along the other axis
	 */
	public record Shape(int dx, int dy, int dz, int sideX, int sideZ) {
		boolean isNeo() {
			return this.sideX != 0 || this.sideZ != 0;
		}

		double length() {
			return Math.sqrt(this.dx * this.dx + this.dz * this.dz);
		}
	}

	/** The blocks around, as far as a jump has to know about them. The position is that of the feet. */
	interface Space {
		/** Something solid is under a player there. */
		boolean isSupported(double x, double y, double z);

		/** A player fits there. */
		boolean isFree(double x, double y, double z);
	}

	public enum Move {
		/** Run on. */
		RUN,
		/** Jump now. */
		JUMP,
		/** From here it does not work. Go back a bit. */
		BACK_UP
	}

	/** Which way to face, and whether to press forward (1), back (-1) or nothing (0). */
	public record Push(double x, double z, int forward) {
	}

	/** Landing closer to the middle of the block than this is good enough. */
	private static final double GOOD_LANDING = 0.35;
	/** A player still stands with its middle 0.8 away from the middle of a block. The rest is for safety. */
	private static final double WORST_LANDING = 0.76;
	private static final int LONGEST_RUN = 16;
	private static final double MISSED = Double.MAX_VALUE;
	/**
	 * For a neo, the bot runs out to the side, towards a point this far aside and ahead of the block, and turns a bit inwards when it
	 * jumps. Found by trying: with these numbers it works from the most places, over half of them. Small changes hardly matter.
	 */
	private static final double NEO_RUN_ASIDE = 2.2;
	private static final double NEO_RUN_AHEAD = 0.9;
	private static final double NEO_JUMP_INWARDS = 0.12;
	/** The wall ends right before the block to land on. With more than this left to its middle, the bot is still beside the wall. */
	private static final double NEO_BESIDE_WALL = 0.5 - JumpBody.HALF_WIDTH;

	private final Abilities abilities;
	private final Space space;
	private final Shape shape;
	private final double fromX;
	private final double fromZ;
	private final double toX;
	private final double toY;
	private final double toZ;

	/** @param fromX the middle of the block to jump from, at the height of its top, like y and z */
	JumpPlanner(final Abilities abilities, final Space space, final double fromX, final double fromY, final double fromZ, final Shape shape) {
		this.abilities = abilities;
		this.space = space;
		this.shape = shape;
		this.fromX = fromX;
		this.fromZ = fromZ;
		this.toX = fromX + shape.dx;
		this.toY = fromY + shape.dy;
		this.toZ = fromZ + shape.dz;
	}

	// ---- For the bot ----

	public JumpPlanner(final Abilities abilities, final Terrain terrain, final Vec3 from, final Shape shape) {
		this(abilities, terrain, from.x, from.y, from.z, shape);
	}

	/** What to do in this tick, standing or running on the block to jump from. */
	public Move onGround(final Vec3 position, final Vec3 velocity, final boolean sneaking) {
		JumpBody body = bodyOf(position, velocity, true);
		body.sneaking = sneaking;
		return this.onGround(body);
	}

	/** Which way to run or to jump. */
	public Push run(final Vec3 position, final boolean jump) {
		return this.run(position.x, position.z, jump);
	}

	/** Which keys to press in this tick, in the air. */
	public Push inAir(final Vec3 position, final Vec3 velocity) {
		return this.inAir(bodyOf(position, velocity, false));
	}

	private static JumpBody bodyOf(final Vec3 position, final Vec3 velocity, final boolean onGround) {
		return new JumpBody(position.x, position.y, position.z, velocity.x, velocity.y, velocity.z, onGround);
	}

	// ---- On the ground ----

	/** Runs on in thought and tries to jump at each step, to find the best moment. */
	Move onGround(final JumpBody now) {
		JumpBody runner = now.copy();
		double best = WORST_LANDING;
		Move move = Move.BACK_UP;
		for (int tick = 0; tick < LONGEST_RUN && runner.onGround; tick++) {
			double miss = this.tryJump(runner.copy());
			if (miss < best) {
				best = miss;
				move = tick == 0 ? Move.JUMP : Move.RUN;
			}

			if (best <= GOOD_LANDING) {
				break;
			}

			// Whether there is ground is checked before moving, so the last jump is possible when already over the edge
			boolean supported = this.space.isSupported(runner.x, runner.y, runner.z);
			if (!this.tick(runner, this.run(runner.x, runner.z, false), false)) {
				break;
			}

			runner.onGround = supported;
		}

		return move;
	}

	Push run(final double x, final double z, final boolean jump) {
		if (!this.shape.isNeo()) {
			return towards(this.toX - x, this.toZ - z);
		}

		double aheadX = this.shape.dx / this.shape.length();
		double aheadZ = this.shape.dz / this.shape.length();
		return jump
			? towards(aheadX - NEO_JUMP_INWARDS * this.shape.sideX, aheadZ - NEO_JUMP_INWARDS * this.shape.sideZ)
			: towards(
				this.fromX + aheadX * NEO_RUN_AHEAD + this.shape.sideX * NEO_RUN_ASIDE - x,
				this.fromZ + aheadZ * NEO_RUN_AHEAD + this.shape.sideZ * NEO_RUN_ASIDE - z
			);
	}

	private static Push towards(final double x, final double z) {
		double length = Math.max(Math.sqrt(x * x + z * z), 1.0E-6);
		return new Push(x / length, z / length, 1);
	}

	/** @return whether nothing was in the way */
	boolean tick(final JumpBody body, final Push push, final boolean jump) {
		double x = body.x;
		double z = body.z;
		body.tick(this.abilities, push.x * push.forward, push.z * push.forward, this.abilities.canSprint() && push.forward > 0, jump);
		// The game moves a player first along the axis with the longer way, then along the other. That matters at corners
		boolean alongX = Math.abs(body.x - x) >= Math.abs(body.z - z);
		return this.space.isFree(alongX ? body.x : x, body.y, alongX ? z : body.z) && this.space.isFree(body.x, body.y, body.z);
	}

	/** Jumps, and returns how far from the middle of the block it lands. */
	private double tryJump(final JumpBody body) {
		boolean free = this.tick(body, this.run(body.x, body.z, true), true);
		while (free) {
			if (body.vy <= 0.0 && body.y + body.vy <= this.toY) {
				return Math.max(Math.abs(body.x - this.toX), Math.abs(body.z - this.toZ));
			}

			free = this.tick(body, this.inAir(body), false);
		}

		return MISSED;
	}

	// ---- In the air ----

	/** Which way to push while flying, so that the body comes down in the middle of the block. */
	Push inAir(final JumpBody body) {
		double leftX = this.toX - body.x;
		double leftZ = this.toZ - body.z;
		if (this.shape.isNeo() && (leftX * this.shape.dx + leftZ * this.shape.dz) / this.shape.length() > NEO_BESIDE_WALL) {
			// Still beside the wall, and drifting away from it because of the run-up. Pushing inwards evens that out
			return towards(leftX, leftZ);
		}

		int ticks = body.ticksUntil(this.toY, this.abilities);
		// How far one unit of speed still carries, with nothing pressed
		double carry = (1.0 - Math.pow(JumpBody.AIR_DRAG, ticks)) / (1.0 - JumpBody.AIR_DRAG);
		double missX = leftX - body.vx * carry;
		double missZ = leftZ - body.vz * carry;
		double miss = Math.sqrt(missX * missX + missZ * missZ);
		Push ahead = towards(leftX, leftZ);
		// About half of what one more tick of pushing changes
		if (miss <= 0.012 * carry + 0.02) {
			return new Push(ahead.x, ahead.z, 0);
		}

		boolean forward = missX * ahead.x + missZ * ahead.z > 0.0;
		return forward ? new Push(missX / miss, missZ / miss, 1) : new Push(-missX / miss, -missZ / miss, -1);
	}
}
