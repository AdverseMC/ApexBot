package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Every place in an area that a bot can walk or climb to from where it is, and how many steps that takes. */
public final class WalkMap {
	private static final int MAX_CELLS = 8000;

	private final Long2IntOpenHashMap steps = new Long2IntOpenHashMap();
	/** Everything whose way begins by climbing down from the start. */
	private final LongOpenHashSet below = new LongOpenHashSet();

	public WalkMap(final Terrain terrain, final Vec3 from, final AABB area, final int maxDrop) {
		this.steps.defaultReturnValue(-1);
		LongArrayFIFOQueue open = new LongArrayFIFOQueue();
		long start = terrain.cellAt(from);
		// In the middle of a jump, more would seem to be in reach than there is
		boolean stands = terrain.canStand(BlockPos.getX(start), BlockPos.getY(start), BlockPos.getZ(start));
		start = stands ? start : terrain.groundBelow(from);
		this.reach(start, 0, start, open);
		long down = BlockPos.offset(start, Direction.DOWN);
		if (terrain.isLadder(down)) {
			this.below.add(down);
		}

		while (!open.isEmpty() && this.steps.size() < MAX_CELLS) {
			long cell = open.dequeueLong();
			int next = this.steps.get(cell) + 1;
			int x = BlockPos.getX(cell);
			int y = BlockPos.getY(cell);
			int z = BlockPos.getZ(cell);
			boolean roomAbove = Terrain.isOpen(terrain.kind(x, y + 2, z));
			if (roomAbove && terrain.isLadder(cell)) {
				this.reach(BlockPos.asLong(x, y + 1, z), next, cell, open);
			}

			if (terrain.isLadder(BlockPos.asLong(x, y - 1, z))) {
				this.reach(BlockPos.asLong(x, y - 1, z), next, cell, open);
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				int toX = x + side.getStepX();
				int toZ = z + side.getStepZ();
				int toY = terrain.landing(toX, y, toZ, maxDrop);
				if (toY != Terrain.NOWHERE && (toY <= y || roomAbove && terrain.canStepUp(x, y, z, toX, toZ)) && area.contains(toX + 0.5, toY + 0.5, toZ + 0.5)) {
					this.reach(BlockPos.asLong(toX, toY, toZ), next, cell, open);
				}
			}
		}
	}

	private void reach(final long cell, final int count, final long before, final LongArrayFIFOQueue open) {
		if (this.steps.putIfAbsent(cell, count) < 0) {
			open.enqueue(cell);
			if (this.below.contains(before)) {
				this.below.add(cell);
			}
		}
	}

	/** Whether the shortest way to a place for the feet begins by climbing down. */
	public boolean beginsDown(final BlockPos feet) {
		return this.below.contains(feet.asLong());
	}

	/** How many steps it is to a place for the feet, or -1 if there is no way. */
	public int stepsTo(final BlockPos feet) {
		return this.steps.get(feet.asLong());
	}
}
