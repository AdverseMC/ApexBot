package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Finds one bot's way to its target, and keeps it from walking off cliffs. */
public final class Navigator {
	public enum Route {
		/** Nothing in the way: just run at the target. */
		DIRECT,
		/** Walk to {@link Navigator#waypoint()} next. */
		FOLLOW,
		/** There is no safe way to get any closer, or the way goes on with a {@link Navigator#jump()}. */
		HOLD
	}

	private static final int DIRECT_CHECK_TICKS = 3;
	private static final int STUCK_TICKS = 20;
	private static final int MAX_PATH_AGE = 40;
	private static final double MAX_DIRECT_DISTANCE = 24.0;
	/** How far ahead the bot looks before each step. */
	public static final double STEP_AHEAD = 1.2;
	/** Closer than this to a cell, the bot has been there. The last one on the way has to be reached more precisely. */
	private static final double REACHED = 0.45;
	private static final double REACHED_LAST = 0.2;
	/** How much more a search may look at, if the usual amount has not led anywhere. */
	private static final int MAX_EFFORT = 4;
	/** After this many ticks, the bot tries jumps again that did not work. */
	private static final int BAD_JUMP_TICKS = 600;

	/** The next step of the way is a jump from one cell to another. */
	public record Jump(long from, long to) {
	}

	private final PathFinder pathFinder;
	private boolean opensDoors;
	private boolean jumps = true;
	private @Nullable Path path;
	private int index;
	private Destination goal = new Destination(0L, Vec3.ZERO, 0.0);
	private int effort = 1;
	private final LongOpenHashSet badJumps = new LongOpenHashSet();
	private long forgetJumpsAt;
	private long plannedAt;
	private boolean direct;
	private long checkDirectAt;
	private @Nullable Vec3 lastSpot;
	private long checkStuckAt;
	private boolean stuck;
	private Vec3 waypoint = Vec3.ZERO;
	private long updatedAt = -1L;

	public Navigator(final PathFinder pathFinder) {
		this.pathFinder = pathFinder;
	}

	/** Whether ways may lead through closed doors. */
	public void setOpensDoors(final boolean opensDoors) {
		this.opensDoors = opensDoors;
	}

	/** Whether ways may lead over gaps, with a {@link Jump}. */
	public void setJumps(final boolean jumps) {
		this.jumps = jumps;
	}

	public void reset() {
		this.path = null;
		this.checkDirectAt = 0L;
	}

	/** Where to walk, after {@link Route#FOLLOW}. */
	public Vec3 waypoint() {
		return this.waypoint;
	}

	/** The bot has not come any closer for a while, so a jump might help. */
	public boolean isStuck() {
		return this.stuck;
	}

	/** @param reach how close the bot has to be to hit the target. 0 if it wants to go right up to it */
	public Route update(
		final Terrain terrain, final Vec3 pos, final boolean onGround, final Vec3 target, final double reach, final int maxDrop, final int maxNodes,
		final int replanTicks, final long now
	) {
		this.updatedAt = now;
		this.stuck = false;
		double dx = target.x - pos.x;
		double dz = target.z - pos.z;
		Destination destination = Destination.of(terrain, target, reach);
		if (destination.isInReachFrom(terrain, pos.x, pos.y, pos.z, 0.0)) {
			this.reset();
			return Route.DIRECT;
		}

		if (now >= this.checkDirectAt) {
			this.checkDirectAt = now + DIRECT_CHECK_TICKS;
			this.direct = false;
			if (dx * dx + dz * dz <= MAX_DIRECT_DISTANCE * MAX_DIRECT_DISTANCE) {
				int y = terrain.trace(pos, target.x, target.z, maxDrop);
				double distance = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
				// The first steps are looked at more closely, as Footwork does. Otherwise it could refuse to go where this sends it
				this.direct = y != Terrain.NOWHERE && Math.abs(y - target.y) < 1.6 && terrain.isSafe(pos, dx / distance, dz / distance, STEP_AHEAD, maxDrop);
			}
		}

		if (this.direct) {
			this.path = null;
			return Route.DIRECT;
		}

		if (now >= this.checkStuckAt) {
			this.stuck = this.path != null && this.lastSpot != null && horizontalDistanceSqr(pos, this.lastSpot) < 0.25;
			this.lastSpot = pos;
			this.checkStuckAt = now + STUCK_TICKS;
		}

		boolean grounded = onGround || terrain.isLiquid(pos);
		if (grounded && this.pathFinder.hasBudget()) {
			this.plan(terrain, pos, destination, maxDrop, maxNodes, replanTicks, now);
		}

		if (this.path == null) {
			return Route.HOLD;
		}

		this.skipReached(terrain, pos, grounded);
		if (this.index >= this.path.length()) {
			return Route.HOLD;
		}

		long next = this.path.cells()[this.index];
		if (this.path.isJump(this.index)) {
			next = this.path.before(this.index);
			if (this.isAt(pos, next, REACHED)) {
				return Route.HOLD;
			}
		}

		this.waypoint = bottomCenter(next);
		return Route.FOLLOW;
	}

	public static Vec3 bottomCenter(final long cell) {
		return new Vec3(BlockPos.getX(cell) + 0.5, BlockPos.getY(cell), BlockPos.getZ(cell) + 0.5);
	}

	/** Whether a bot stands on the ground at, or below, this point. How far from the middle of the block does not matter. */
	public static boolean isOnGroundOf(final Terrain terrain, final Vec3 pos, final Vec3 target) {
		return terrain.cellAt(pos) == terrain.groundBelow(target);
	}

	/** The jump that comes next, or null. The bot is at, or on its way to, where it starts. */
	public @Nullable Jump jump() {
		return this.path != null && this.path.isJump(this.index) ? new Jump(this.path.before(this.index), this.path.cells()[this.index]) : null;
	}

	/** This jump did not work, so look for another way. */
	public void avoid(final Jump jump, final long now) {
		this.badJumps.add(PathFinder.jumpId(jump.from, jump.to));
		this.forgetJumpsAt = now + BAD_JUMP_TICKS;
		this.reset();
	}

	private void plan(
		final Terrain terrain, final Vec3 pos, final Destination newGoal, final int maxDrop, final int maxNodes, final int replanTicks, final long now
	) {
		long age = now - this.plannedAt;
		boolean needed = this.path == null || this.stuck || age >= MAX_PATH_AGE;
		// Looking further costs more, so do it less often
		if (!needed && age < (long)replanTicks * this.effort) {
			return;
		}

		if (!needed) {
			needed = this.index >= this.path.length()
				|| PathFinder.distance(newGoal.cell(), this.goal.cell()) > 2.0F
				|| Math.abs(BlockPos.getY(newGoal.cell()) - BlockPos.getY(this.goal.cell())) > 1
				|| horizontalDistanceSqr(pos, bottomCenter(this.path.isJump(this.index) ? this.path.before(this.index) : this.path.cells()[this.index])) > 9.0;
		}

		if (needed) {
			if (now >= this.forgetJumpsAt) {
				this.badJumps.clear();
			}

			this.path = this.pathFinder.find(terrain, terrain.cellAt(pos), newGoal, maxDrop, this.opensDoors, this.jumps, maxNodes * this.effort, this.badJumps);
			this.index = 0;
			this.goal = newGoal;
			this.plannedAt = now;
			boolean leadsNowhere = !this.path.complete() && !this.path.searchedAll() && this.path.length() <= 2;
			this.effort = leadsNowhere ? Math.min(MAX_EFFORT, this.effort * 2) : this.path.complete() ? 1 : this.effort;
		}
	}

	private boolean isAt(final Vec3 pos, final long cell, final double tolerance) {
		return horizontalDistanceSqr(pos, bottomCenter(cell)) < tolerance * tolerance && Math.abs(pos.y - BlockPos.getY(cell)) < 1.2;
	}

	private void skipReached(final Terrain terrain, final Vec3 pos, final boolean grounded) {
		long[] cells = this.path.cells();
		while (this.index < cells.length && this.isAt(pos, cells[this.index], this.index == cells.length - 1 || isDoorway(terrain, cells[this.index + 1]) ? REACHED_LAST : REACHED)) {
			this.index++;
		}

		// Cut corners where a straight line on the same level is safe
		if (grounded && this.index < cells.length) {
			int level = Mth.floor(pos.y + 0.5);
			int farthest = this.index;
			for (int i = this.index + 1; i < Math.min(cells.length, this.index + 5); i++) {
				long cell = cells[i];
				// No drops, because then a line over a bump or through a dip counts as level too
				if (BlockPos.getY(cell) != level || terrain.trace(pos, BlockPos.getX(cell) + 0.5, BlockPos.getZ(cell) + 0.5, 0) != level) {
					break;
				}

				farthest = i;
			}

			this.index = farthest;
		}
	}

	// ---- Where walking does not help ----

	/** The last update was in this tick, or at most a click ago. */
	public boolean isUpToDate(final long now) {
		return now - this.updatedAt <= 3L;
	}

	private static boolean isDoorway(final Terrain terrain, final long cell) {
		return terrain.isDoorway(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell));
	}

	/** The closed door that one of the next two steps leads through, or null. */
	public @Nullable BlockPos closedDoorAhead(final Terrain terrain) {
		for (int i = this.index; this.path != null && i < Math.min(this.path.length(), this.index + 2); i++) {
			long cell = this.path.cells()[i];
			BlockPos door = isDoorway(terrain, cell) ? terrain.closedDoor(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell)) : null;
			if (door != null) {
				return door;
			}
		}

		return null;
	}

	/** The next few steps of the route go up or down a ladder. */
	public boolean isClimbAhead(final Terrain terrain, final Vec3 pos) {
		if (this.path == null || this.index >= this.path.length()) {
			return false;
		}

		long[] cells = this.path.walkFrom(this.index);
		return cells.length > 0 && (hasClimb(cells, 0, 3) || isSameColumn(terrain.cellAt(pos), cells[0]));
	}

	/** Whether these steps of a route lead straight up or down, which only ladders allow. */
	public static boolean hasClimb(final long[] path, final int from, final int to) {
		for (int i = from; i + 1 < Math.min(to, path.length); i++) {
			if (isSameColumn(path[i], path[i + 1])) {
				return true;
			}
		}

		return false;
	}

	private static boolean isSameColumn(final long one, final long other) {
		return one != other && BlockPos.getX(one) == BlockPos.getX(other) && BlockPos.getZ(one) == BlockPos.getZ(other);
	}

	/** Up to the next jump. */
	public long[] restOfWalk() {
		return this.path.walkFrom(this.index);
	}

	/** The route ends here, but not at the target, which is standing somewhere and not just flying by. */
	public boolean isDeadEnd(final Terrain terrain, final Vec3 target) {
		if (this.path == null || this.index < this.path.length() || this.path.complete()) {
			return false;
		}

		long cell = this.goal.cell();
		return this.path.end() != cell
			&& terrain.canStand(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell))
			&& Math.abs(target.y - BlockPos.getY(cell)) < 2.0;
	}

	private static double horizontalDistanceSqr(final Vec3 one, final Vec3 other) {
		return one.subtract(other).horizontalDistanceSqr();
	}

	/**
	 * Whether the bot should sneak because it is about to step off something deadly. A sneaking player cannot walk off
	 * a block, so this is the safety net below everything else.
	 */
	public boolean isAtLedge(final Terrain terrain, final Vec3 pos, final Vec3 movement, final int maxDrop) {
		int y = Mth.floor(pos.y + 0.5);
		// During a planned safe drop, only look where the bot is actually moving
		boolean dropping = this.path != null && this.index < this.path.length() && BlockPos.getY(this.path.cells()[this.index]) < y;
		if (!dropping) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					double scale = dx != 0 && dz != 0 ? 0.42 : 0.6;
					double x = pos.x + dx * scale;
					double z = pos.z + dz * scale;
					if (terrain.isDeadly(x, y, z, maxDrop)) {
						return true;
					}
				}
			}
		}

		double speed = movement.horizontalDistance();
		return speed > 0.02 && terrain.isDeadly(pos.x + movement.x / speed * 1.1, y, pos.z + movement.z / speed * 1.1, maxDrop);
	}

	/** For showing to people. */
	public String describe() {
		if (this.path == null) {
			return this.direct ? "straight ahead" : "none";
		}

		return "step " + Math.min(this.index + 1, this.path.length()) + " of " + this.path.length() + (this.path.complete() ? "" : ", not all the way")
			+ (this.badJumps.isEmpty() ? "" : ", avoiding " + this.badJumps.size() + " jumps") + (this.stuck ? ", stuck" : "");
	}
}
