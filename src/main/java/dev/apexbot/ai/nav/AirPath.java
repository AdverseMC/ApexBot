package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

/**
 * Finds the way for a bot that flies as in creative mode: through every gap that is two blocks high and one wide. If there is none, straight through
 * blocks, which it can do as a spectator.
 */
public final class AirPath {
	private static final int MAX_CELLS = 6000;
	/** Not going through a block is worth a detour of this length. */
	private static final double BLOCK_COST = 8.0;
	/** How much more the rest of the way counts when looking for any way at all. It goes almost straight then, through walls if it has to. */
	private static final double HURRY = 3.0;

	private record Node(BlockPos pos, @Nullable Node before, double walked, double estimate) {
	}

	private AirPath() {
	}

	/** Whether a bot can be with its feet in this cell. */
	public static boolean isFree(final Terrain terrain, final BlockPos feet) {
		return isOpen(terrain, feet.getX(), feet.getY(), feet.getZ()) && isOpen(terrain, feet.getX(), feet.getY() + 1, feet.getZ());
	}

	private static boolean isOpen(final Terrain terrain, final int x, final int y, final int z) {
		byte kind = terrain.kind(x, y, z);
		return Terrain.isOpen(kind) && kind != Terrain.WEB;
	}

	/** @return the cells for the feet, without the one it starts in, or null if the way is too long to be found. Some may not be free */
	public static @Nullable Deque<BlockPos> find(final Terrain terrain, final BlockPos from, final BlockPos to) {
		Deque<BlockPos> best = find(terrain, from, to, 1.0);
		return best != null ? best : find(terrain, from, to, HURRY);
	}

	private static @Nullable Deque<BlockPos> find(final Terrain terrain, final BlockPos from, final BlockPos to, final double hurry) {
		Long2ObjectOpenHashMap<Node> best = new Long2ObjectOpenHashMap<>();
		PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(node -> node.walked + hurry * node.estimate));
		Node start = new Node(from, null, 0.0, distance(from, to));
		open.add(start);
		best.put(from.asLong(), start);
		int looked = 0;
		while (!open.isEmpty() && looked++ < MAX_CELLS) {
			Node node = open.poll();
			if (best.get(node.pos.asLong()) != node) {
				continue;
			}

			if (node.pos.equals(to)) {
				Deque<BlockPos> path = new ArrayDeque<>();
				for (Node step = node; step.before != null; step = step.before) {
					path.addFirst(step.pos);
				}

				return path;
			}

			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					for (int dy = -1; dy <= 1; dy++) {
						// Up and down only straight, and around corners only where both sides are free
						if (dx == 0 && dy == 0 && dz == 0 || dy != 0 && (dx != 0 || dz != 0)) {
							continue;
						}

						BlockPos next = node.pos.offset(dx, dy, dz);
						boolean diagonal = dx != 0 && dz != 0;
						if (diagonal && !(isFree(terrain, next) && isFree(terrain, node.pos.offset(dx, 0, 0)) && isFree(terrain, node.pos.offset(0, 0, dz)))) {
							continue;
						}

						double walked = node.walked + blockCost(terrain, next) + (diagonal ? 1.414 : 1.0);
						Node known = best.get(next.asLong());
						if (known == null || walked < known.walked) {
							Node step = new Node(next, node, walked, distance(next, to));
							best.put(next.asLong(), step);
							open.add(step);
						}
					}
				}
			}
		}

		return null;
	}

	private static double blockCost(final Terrain terrain, final BlockPos feet) {
		double cost = isOpen(terrain, feet.getX(), feet.getY(), feet.getZ()) ? 0.0 : BLOCK_COST;
		return isOpen(terrain, feet.getX(), feet.getY() + 1, feet.getZ()) ? cost : cost + BLOCK_COST;
	}

	/** The length of the way if nothing is in between. */
	private static double distance(final BlockPos from, final BlockPos to) {
		int x = Math.abs(from.getX() - to.getX());
		int z = Math.abs(from.getZ() - to.getZ());
		return Math.abs(from.getY() - to.getY()) + Math.max(x, z) + 0.414 * Math.min(x, z);
	}
}
