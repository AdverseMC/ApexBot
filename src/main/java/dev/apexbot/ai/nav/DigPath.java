package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import org.jspecify.annotations.Nullable;

/** Finds a way for someone on foot who may break blocks to get through, with as little digging as possible. */
public final class DigPath {
	/** How far to fall if there is no better way. It hurts, but not too much. */
	public static final int DEEPEST_DROP = 10;
	private static final int SAFE_DROP = 3;
	/** Breaking a block is worth a detour of this length, and more for hard ones. */
	private static final double DIGGING_COST = 6.0;
	private static final double HARDNESS_COST = 2.0;
	/** For every block that hurts. */
	private static final double FALLING_COST = 6.0;
	/** How much more the rest of the way counts, so that it does not look everywhere. */
	private static final double HURRY = 2.0;

	private record Node(BlockPos pos, @Nullable Node before, double cost, double estimate) {
	}

	private final Terrain terrain;
	private final Predicate<BlockPos> canDig;
	private final Predicate<BlockPos> isGoal;
	private final ToDoubleFunction<BlockPos> rest;
	private final Long2ObjectOpenHashMap<Node> best = new Long2ObjectOpenHashMap<>();
	private final PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(node -> node.cost + HURRY * node.estimate));

	private DigPath(final Terrain terrain, final Predicate<BlockPos> canDig, final Predicate<BlockPos> isGoal, final ToDoubleFunction<BlockPos> rest) {
		this.terrain = terrain;
		this.canDig = canDig;
		this.isGoal = isGoal;
		this.rest = rest;
	}

	/**
	 * @param starts where it may begin
	 * @param canDig which blocks it may break
	 * @param rest about how far it is from a place to the goal
	 * @param maxCells how many places to look at before it gives up
	 * @return the places for the feet, with the one it starts in, or null if there is no way
	 */
	public static @Nullable List<BlockPos> find(
		final Terrain terrain, final List<BlockPos> starts, final Predicate<BlockPos> canDig, final Predicate<BlockPos> isGoal, final ToDoubleFunction<BlockPos> rest,
		final int maxCells
	) {
		return new DigPath(terrain, canDig, isGoal, rest).find(starts, maxCells);
	}

	private @Nullable List<BlockPos> find(final List<BlockPos> starts, final int maxCells) {
		starts.forEach(start -> this.reach(start, null, 0.0));
		for (int looked = 0; !this.open.isEmpty() && looked < maxCells; looked++) {
			Node node = this.open.poll();
			if (this.best.get(node.pos.asLong()) != node) {
				continue;
			}

			if (this.isGoal.test(node.pos)) {
				Deque<BlockPos> path = new ArrayDeque<>();
				for (Node step = node; step != null; step = step.before) {
					path.addFirst(step.pos);
				}

				return List.copyOf(path);
			}

			this.expand(node);
		}

		return null;
	}

	private void expand(final Node node) {
		BlockPos pos = node.pos;
		if (this.terrain.isLadder(pos.asLong()) && this.isOpen(pos.above(2))) {
			this.reach(pos.above(), node, 1.0);
		}

		if (this.terrain.isLadder(pos.below().asLong())) {
			this.reach(pos.below(), node, 1.0);
		} else {
			this.fall(node, pos.below(), this.digging(pos.below()));
		}

		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos next = pos.relative(side);
			double cost = this.digging(next) + this.digging(next.above());
			if (this.terrain.canStandOn(next.below())) {
				this.reach(next, node, 1.0 + cost);
			} else {
				this.fall(node, next, cost);
			}

			if (this.terrain.canStandOn(next) && this.terrain.canStepUp(pos.getX(), pos.getY(), pos.getZ(), next.getX(), next.getZ())) {
				this.reach(next.above(), node, 1.5 + this.digging(pos.above(2)) + this.digging(next.above()) + this.digging(next.above(2)));
			}
		}
	}

	/** Down through this place, once it is open, to the first ground below. */
	private void fall(final Node node, final BlockPos through, final double cost) {
		int from = node.pos.getY();
		for (BlockPos pos = through; from - pos.getY() <= DEEPEST_DROP; pos = pos.below()) {
			if (!pos.equals(through) && !this.isOpen(pos)) {
				return;
			} else if (this.terrain.canStandOn(pos.below()) || this.terrain.isLadder(pos.asLong())) {
				this.reach(pos, node, 1.0 + cost + FALLING_COST * Math.max(0, from - pos.getY() - SAFE_DROP));
				return;
			}
		}
	}

	private void reach(final BlockPos pos, final @Nullable Node before, final double step) {
		double cost = (before == null ? 0.0 : before.cost) + step;
		Node known = this.best.get(pos.asLong());
		if (cost < Double.MAX_VALUE && (known == null || cost < known.cost)) {
			Node node = new Node(pos, before, cost, this.rest.applyAsDouble(pos));
			this.best.put(pos.asLong(), node);
			this.open.add(node);
		}
	}

	private boolean isOpen(final BlockPos pos) {
		return Terrain.isOpen(this.terrain.kind(pos.getX(), pos.getY(), pos.getZ()));
	}

	/** What it costs to get rid of a block. */
	private double digging(final BlockPos pos) {
		if (this.isOpen(pos)) {
			return 0.0;
		}

		float hardness = this.terrain.state(pos.getX(), pos.getY(), pos.getZ()).getDestroySpeed(EmptyBlockGetter.INSTANCE, pos);
		return hardness >= 0.0F && this.canDig.test(pos) ? DIGGING_COST + HARDNESS_COST * hardness : Double.POSITIVE_INFINITY;
	}

	/** The next block to break before a bot can go from one place of the way to the next one, or null if it can go. */
	public static @Nullable BlockPos obstacle(final Terrain terrain, final BlockPos from, final BlockPos to) {
		List<BlockPos> through;
		if (from.getX() == to.getX() && from.getZ() == to.getZ()) {
			through = List.of(to.getY() < from.getY() ? from.below() : from.above(2));
		} else if (to.getY() > from.getY()) {
			through = List.of(from.above(2), to.above(), to);
		} else {
			through = List.of(to.atY(from.getY() + 1), to.atY(from.getY()));
		}

		return through.stream().filter(pos -> {
			byte kind = terrain.kind(pos.getX(), pos.getY(), pos.getZ());
			return !Terrain.isOpen(kind) && !(kind == Terrain.FLOOR && pos.equals(to));
		}).findFirst().orElse(null);
	}
}
