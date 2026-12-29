package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Every place in an area that a bot can walk or climb to from where it is, and how many steps that takes. */
public final class WalkMap {
	/** Enough for all floors of a big build. */
	private static final int MAX_CELLS = 40_000;

	private final Long2IntOpenHashMap steps = new Long2IntOpenHashMap();
	/** From where each place was reached. */
	private final Long2LongOpenHashMap cameFrom = new Long2LongOpenHashMap();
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

			boolean inDoor = terrain.isDoorway(x, y, z);
			for (Direction side : Direction.Plane.HORIZONTAL) {
				int toX = x + side.getStepX();
				int toZ = z + side.getStepZ();
				boolean alongX = side.getAxis() == Direction.Axis.X;
				if (inDoor && terrain.leadsAlongX(x, y, z) != alongX) {
					continue;
				} else if (terrain.isDoorway(toX, y, toZ) && terrain.leadsAlongX(toX, y, toZ) == alongX) {
					this.reach(BlockPos.asLong(toX, y, toZ), next, cell, open);
					continue;
				}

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
			this.cameFrom.put(cell, before);
			if (this.below.contains(before)) {
				this.below.add(cell);
			}
		}
	}

	/** Whether the shortest way to a place for the feet begins by climbing down. */
	public boolean beginsDown(final BlockPos feet) {
		return this.below.contains(feet.asLong());
	}

	/** Every place on the way to one for the feet, without the start. Empty if there is no way. */
	public List<BlockPos> wayTo(final BlockPos feet) {
		List<BlockPos> way = new ArrayList<>();
		for (long cell = feet.asLong(); this.steps.get(cell) > 0; cell = this.cameFrom.get(cell)) {
			way.add(BlockPos.of(cell));
		}

		return way.reversed();
	}

	/** The one of these places with the shortest way to it, or null if there is no way to any of them. */
	public @Nullable BlockPos nearest(final Predicate<BlockPos> places) {
		return this.steps.keySet().longStream().mapToObj(BlockPos::of).filter(places).min(Comparator.comparingInt(this::stepsTo)).orElse(null);
	}

	/** Every place that is not further away than this in any direction, except for up and down. */
	public List<BlockPos> placesAround(final BlockPos center, final int across) {
		return this.steps.keySet().longStream().mapToObj(BlockPos::of).filter(pos -> Math.abs(pos.getX() - center.getX()) <= across && Math.abs(pos.getZ() - center.getZ()) <= across).toList();
	}

	/** Not only above or below it. */
	public static boolean isBeside(final AABB area, final BlockPos pos) {
		return pos.getX() < area.minX || pos.getX() >= area.maxX || pos.getZ() < area.minZ || pos.getZ() >= area.maxZ;
	}

	/** How many steps it is to a place for the feet, or -1 if there is no way. */
	public int stepsTo(final BlockPos feet) {
		return this.steps.get(feet.asLong());
	}
}
