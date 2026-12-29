package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * A* over the cells a bot can stand in. One instance serves all bots and reuses its memory, and it only does a limited
 * amount of work per tick: when that is used up, the remaining bots have to wait for the next tick with their search.
 */
public final class PathFinder {
	private static final int[] SIDE_X = {1, -1, 0, 0};
	private static final int[] SIDE_Z = {0, 0, 1, -1};
	private static final int ALL_SIDES = 0b1111;
	private static final float DIAGONAL = 1.414F;
	/** Looking for jumps takes about as long as looking at this many more cells. */
	private static final int JUMPS_EFFORT = 4;
	/** If a target is out of reach, there is no point in getting closer than this and standing right below it. */
	private static final float STAND_OFF = 3.0F;
	private static final float BELOW_TARGET = 2.0F;
	/** Opening a door takes about as long as walking this far. */
	private static final float OPENING = 2.0F;

	private int budget;
	private int used;

	// One entry per cell seen in the current search
	private final Long2IntOpenHashMap indexOf = new Long2IntOpenHashMap();
	private long[] cells = new long[1024];
	private float[] costs = new float[1024];
	private int[] cameFrom = new int[1024];
	private boolean[] done = new boolean[1024];
	private boolean[] jumped = new boolean[1024];
	private int count;

	// Binary heap of cells to look at next
	private int[] heap = new int[1024];
	private float[] priorities = new float[1024];
	private int heapSize;

	private Destination goal = new Destination(0L, Vec3.ZERO, 0.0);
	private int maxDrop;
	private boolean opensDoors;
	private boolean jumps;
	private LongSet badJumps = LongSet.of();
	private int looked;

	public PathFinder() {
		this.indexOf.defaultReturnValue(-1);
	}

	/** @param nodes how many cells may be looked at in this tick */
	public void startTick(final int nodes) {
		this.budget = nodes;
		this.used = 0;
	}

	/** How many cells were looked at in this tick. */
	public int used() {
		return this.used;
	}

	boolean hasBudget() {
		return this.budget > 0;
	}

	/**
	 * The cheapest way from start to where the target can be hit. If there is none, leads as close as possible.
	 *
	 * @param opensDoors whether the way may lead through closed doors
	 * @param jumps whether it may lead over gaps
	 * @param badJumps jumps not to use, as {@link #jumpId}
	 */
	Path find(final Terrain terrain, final long start, final Destination goal, final int maxDrop, final boolean opensDoors, final boolean jumps, final int maxNodes, final LongSet badJumps) {
		this.indexOf.clear();
		this.count = 0;
		this.heapSize = 0;
		this.goal = goal;
		this.maxDrop = maxDrop;
		this.opensDoors = opensDoors;
		this.jumps = jumps;
		this.badJumps = badJumps;
		this.looked = 0;
		this.reach(start, 0.0F, -1, false);

		int best = 0;
		float bestScore = Float.MAX_VALUE;
		boolean complete = false;
		int cells = 0;
		while (this.heapSize > 0 && cells < maxNodes) {
			int current = this.pop();
			if (this.done[current]) {
				continue;
			}

			this.done[current] = true;
			cells++;
			if (this.isGoal(terrain, this.cells[current])) {
				best = current;
				complete = true;
				break;
			}

			float score = this.remaining(this.cells[current]);
			if (score < bestScore) {
				best = current;
				bestScore = score;
			}

			this.expand(terrain, current);
		}

		this.looked += cells;
		this.budget -= this.looked;
		this.used += this.looked;
		return this.pathTo(best, start, complete, this.heapSize == 0);
	}

	private Path pathTo(final int end, final long start, final boolean complete, final boolean searchedAll) {
		int length = 0;
		for (int i = end; this.cameFrom[i] >= 0; i = this.cameFrom[i]) {
			length++;
		}

		long[] path = new long[length];
		boolean[] jumps = new boolean[length];
		for (int i = end; this.cameFrom[i] >= 0; i = this.cameFrom[i]) {
			path[--length] = this.cells[i];
			jumps[length] = this.jumped[i];
		}

		return new Path(start, path, jumps, complete, searchedAll);
	}

	private boolean isGoal(final Terrain terrain, final long cell) {
		// A bot rarely stands exactly in the middle, so it has to be a bit closer
		return cell == this.goal.cell()
			|| this.goal.isInReachFrom(terrain, BlockPos.getX(cell) + 0.5, BlockPos.getY(cell), BlockPos.getZ(cell) + 0.5, 0.4);
	}

	private void expand(final Terrain terrain, final int current) {
		long cell = this.cells[current];
		float cost = this.costs[current];
		int x = BlockPos.getX(cell);
		int y = BlockPos.getY(cell);
		int z = BlockPos.getZ(cell);
		boolean roomAbove = Terrain.isOpen(terrain.kind(x, y + 2, z));
		if (roomAbove && terrain.kind(x, y, z) == Terrain.LADDER && Terrain.isOpen(terrain.kind(x, y + 1, z))) {
			this.reach(BlockPos.asLong(x, y + 1, z), cost + 1.0F, current, false);
		}

		if (terrain.kind(x, y - 1, z) == Terrain.LADDER) {
			this.reach(BlockPos.asLong(x, y - 1, z), cost + 1.0F, current, false);
		}

		boolean inDoor = terrain.isDoorway(x, y, z);
		int flat = 0;
		int withoutWeb = 0;
		for (int side = 0; side < 4; side++) {
			if (inDoor && terrain.leadsAlongX(x, y, z) != (SIDE_X[side] != 0)) {
				continue;
			}

			int sideX = x + SIDE_X[side];
			int sideZ = z + SIDE_Z[side];
			if (this.enterDoor(terrain, current, sideX, y, sideZ, SIDE_X[side] != 0) || roomAbove && this.enterDoor(terrain, current, sideX, y + 1, sideZ, SIDE_X[side] != 0)) {
				flat |= 1 << side;
				continue;
			}

			int sideY = terrain.landing(sideX, y, sideZ, this.maxDrop);
			if (sideY != Terrain.NOWHERE && (sideY <= y || roomAbove && terrain.canStepUp(x, y, z, sideX, sideZ))) {
				float height = sideY > y ? 0.5F : (y - sideY) * 0.2F;
				this.reach(BlockPos.asLong(sideX, sideY, sideZ), cost + 1.0F + height + penalty(terrain, sideX, sideY, sideZ), current, false);
				if (sideY == y) {
					flat |= 1 << side;
					withoutWeb |= terrain.hasWeb(sideX, sideY, sideZ) ? 0 : 1 << side;
				}
			}
		}

		if (inDoor) {
			return;
		}

		// Diagonals only on flat ground with both sides walkable, so no corner is cut over a drop or through a cobweb
		for (int sideX = 0; sideX < 2; sideX++) {
			for (int sideZ = 2; sideZ < 4; sideZ++) {
				int toX = x + SIDE_X[sideX];
				int toZ = z + SIDE_Z[sideZ];
				if ((withoutWeb & 1 << sideX) != 0 && (withoutWeb & 1 << sideZ) != 0 && terrain.canStand(toX, y, toZ)) {
					this.reach(BlockPos.asLong(toX, y, toZ), cost + DIAGONAL + penalty(terrain, toX, y, toZ), current, false);
				}
			}
		}

		if (this.jumps && flat != ALL_SIDES && roomAbove && terrain.isFooting(x, y - 1, z)) {
			this.jump(terrain, current, x, y, z, flat);
		}
	}

	/** @return false if there is no door that leads on in this direction */
	private boolean enterDoor(final Terrain terrain, final int current, final int x, final int y, final int z, final boolean alongX) {
		if (!terrain.isDoorway(x, y, z) || terrain.leadsAlongX(x, y, z) != alongX) {
			return false;
		}

		boolean closed = terrain.closedDoor(x, y, z) != null;
		if (closed && !this.opensDoors) {
			return false;
		}

		this.reach(BlockPos.asLong(x, y, z), this.costs[current] + 1.0F + (closed ? OPENING : 0.0F), current, false);
		return true;
	}

	/** Over gaps. In open ground there are none, so this is only for cells at some edge. */
	private void jump(final Terrain terrain, final int current, final int x, final int y, final int z, final int flat) {
		this.looked += JUMPS_EFFORT;
		long cell = this.cells[current];
		for (JumpTable.Jump[] column : JumpTable.JUMPS) {
			int dx = column[0].shape().dx();
			int dz = column[0].shape().dz();
			// If the bot can walk that way, it should jump from further ahead
			int sideX = dx == 0 ? 0 : dx > 0 ? 1 : 2;
			int sideZ = dz == 0 ? 0 : dz > 0 ? 4 : 8;
			int ahead = (Math.abs(dx) >= Math.abs(dz) ? sideX : 0) | (Math.abs(dz) >= Math.abs(dx) ? sideZ : 0);
			if ((flat & ahead) != 0) {
				continue;
			}

			for (JumpTable.Jump jump : column) {
				int dy = jump.shape().dy();
				int toY = y + dy;
				if (-dy <= this.maxDrop && terrain.isFooting(x + dx, toY - 1, z + dz) && terrain.isFlyable(x, y, z, jump.cells())) {
					long to = BlockPos.asLong(x + dx, toY, z + dz);
					if (!this.badJumps.contains(jumpId(cell, to))) {
						this.reach(to, this.costs[current] + distance(cell, to) + jump.cost(), current, true);
					}

					break;
				}
			}
		}
	}

	/** One number for a jump from one cell to another. */
	static long jumpId(final long from, final long to) {
		return from * 31L + to;
	}

	private static float penalty(final Terrain terrain, final int x, final int y, final int z) {
		return terrain.hasWeb(x, y, z) ? 8.0F : terrain.kind(x, y, z) == Terrain.WATER ? 2.0F : 0.0F;
	}

	private void reach(final long cell, final float cost, final int from, final boolean byJump) {
		int index = this.indexOf.get(cell);
		if (index < 0) {
			index = this.count++;
			if (index == this.cells.length) {
				int size = index * 2;
				this.cells = Arrays.copyOf(this.cells, size);
				this.costs = Arrays.copyOf(this.costs, size);
				this.cameFrom = Arrays.copyOf(this.cameFrom, size);
				this.done = Arrays.copyOf(this.done, size);
				this.jumped = Arrays.copyOf(this.jumped, size);
			}

			this.indexOf.put(cell, index);
			this.cells[index] = cell;
			this.done[index] = false;
		} else if (this.done[index] || cost >= this.costs[index]) {
			return;
		}

		this.costs[index] = cost;
		this.cameFrom[index] = from;
		this.jumped[index] = byJump;
		this.push(index, cost + distance(cell, this.goal.cell()));
	}

	/** How far from the target a way that ends in this cell leaves the bot. */
	private float remaining(final long cell) {
		float distance = distance(cell, this.goal.cell());
		float height = Math.abs(BlockPos.getY(cell) - BlockPos.getY(this.goal.cell()));
		if (height >= BELOW_TARGET) {
			distance = Math.max(distance, distance < STAND_OFF - 0.5F ? STAND_OFF + 1.0F : STAND_OFF);
		}

		return distance + height;
	}

	/** Never more than the real distance, which is what makes the route found the shortest. */
	static float distance(final long from, final long to) {
		int dx = Math.abs(BlockPos.getX(from) - BlockPos.getX(to));
		int dz = Math.abs(BlockPos.getZ(from) - BlockPos.getZ(to));
		return Math.max(dx, dz) + (DIAGONAL - 1.0F) * Math.min(dx, dz);
	}

	private void push(final int index, final float priority) {
		if (this.heapSize == this.heap.length) {
			this.heap = Arrays.copyOf(this.heap, this.heapSize * 2);
			this.priorities = Arrays.copyOf(this.priorities, this.heapSize * 2);
		}

		int at = this.heapSize++;
		while (at > 0) {
			int parent = at - 1 >> 1;
			if (this.priorities[parent] <= priority) {
				break;
			}

			this.heap[at] = this.heap[parent];
			this.priorities[at] = this.priorities[parent];
			at = parent;
		}

		this.heap[at] = index;
		this.priorities[at] = priority;
	}

	private int pop() {
		int top = this.heap[0];
		int last = this.heap[--this.heapSize];
		float priority = this.priorities[this.heapSize];
		int at = 0;
		while (true) {
			int child = at * 2 + 1;
			if (child >= this.heapSize) {
				break;
			}

			if (child + 1 < this.heapSize && this.priorities[child + 1] < this.priorities[child]) {
				child++;
			}

			if (priority <= this.priorities[child]) {
				break;
			}

			this.heap[at] = this.heap[child];
			this.priorities[at] = this.priorities[child];
			at = child;
		}

		this.heap[at] = last;
		this.priorities[at] = priority;
		return top;
	}
}
