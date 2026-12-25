package dev.apexbot.build;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Something that bots can build: which block is where.
 *
 * @param size of the selection it comes from
 * @param blocks where each block is, measured from the {@link Selection#center() center} of the selection. Without air, and from the bottom up
 */
public record Build(Vec3i size, Map<BlockPos, BlockState> blocks) {
	/** More would take a moment to look at, and bots a very long time to build. */
	public static final int MAX_VOLUME = 1_000_000;

	/**
	 * What is in a selection.
	 *
	 * @param leftOut gets the names of blocks that nobody can place, such as fire, and how many there are
	 */
	public static Build of(final Selection selection, final Map<String, Integer> leftOut) {
		BlockPos center = selection.center();
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		// In this order, x changes first, then y. The lowest layer has to be first
		for (int y = selection.low().getY(); y <= selection.high().getY(); y++) {
			for (BlockPos pos : BlockPos.betweenClosed(selection.low().atY(y), selection.high().atY(y))) {
				BlockState state = selection.level().getBlockState(pos);
				// Water with bubbles in it is still water
				BlockState block = state.is(Blocks.BUBBLE_COLUMN) ? Blocks.WATER.defaultBlockState() : state;
				if (block.isAir() || BlockWork.comesByItself(block)) {
					continue;
				}

				if (BlockWork.canBePlaced(block)) {
					blocks.put(pos.subtract(center).immutable(), block);
				} else {
					leftOut.merge(block.getBlock().getName().getString(), 1, Integer::sum);
				}
			}
		}

		return new Build(selection.size(), blocks);
	}

	/** How many of each item this takes in survival mode. */
	public Map<Item, Integer> materials() {
		return materials(this.blocks.values().stream());
	}

	/**
	 * The same, without what is there already.
	 *
	 * @param center where the center of the build goes
	 */
	public Map<Item, Integer> materials(final Level level, final BlockPos center) {
		return materials(
			this.blocks.entrySet().stream()
				.filter(block -> !BlockWork.isSame(level.getBlockState(center.offset(block.getKey())), block.getValue()))
				.map(Map.Entry::getValue)
		);
	}

	private static Map<Item, Integer> materials(final Stream<BlockState> blocks) {
		Map<Item, Integer> materials = new TreeMap<>(Comparator.comparing(Item::toString));
		blocks.forEach(state -> BlockWork.materials(state).forEach((item, count) -> materials.merge(item, count, Integer::sum)));
		return materials;
	}
}
