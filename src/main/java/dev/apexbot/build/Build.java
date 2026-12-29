package dev.apexbot.build;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.PistonType;
import org.jspecify.annotations.Nullable;

/**
 * Something that bots can build: which block is where.
 *
 * @param size of the selection it comes from
 * @param blocks where each block is, measured from the {@link Selection#center() center} of the selection. Without air, and from the bottom up
 */
public record Build(Vec3i size, Map<BlockPos, BlockState> blocks) {
	/** Of an icon, in blocks. More could not be told apart. */
	private static final int MAX_SMALL_SIZE = 40;

	/**
	 * What is in a selection, or null if that is more than {@link BuildLimits#MAX_BLOCKS}.
	 *
	 * @param leftOut gets the names of blocks that nobody can place, such as fire, and how many there are
	 */
	public static @Nullable Build of(final Selection selection, final Map<String, Integer> leftOut) {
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
					if (blocks.size() == BuildLimits.MAX_BLOCKS) {
						return null;
					}

					blocks.put(pos.subtract(center).immutable(), block);
				} else {
					leftOut.merge(block.getBlock().getName().getString(), 1, Integer::sum);
				}
			}
		}

		return new Build(selection.size(), blocks);
	}

	/** The corner of the selection with the lowest coordinates, measured from its {@link Selection#center() center}. */
	private static BlockPos low(final Vec3i size) {
		return new BlockPos(-(size.getX() - 1) / 2, 0, -(size.getZ() - 1) / 2);
	}

	/** The box it takes, with the air around it. @param center where the center of the build goes */
	public Selection at(final ServerLevel level, final BlockPos center) {
		BlockPos low = center.offset(low(this.size));
		return new Selection(level, low, low.offset(this.size).offset(-1, -1, -1));
	}

	/** The same build, turned as seen from above. Its center stays in the middle. */
	public Build turned(final Rotation turn) {
		if (turn == Rotation.NONE) {
			return this;
		}

		Vec3i newSize = turn == Rotation.CLOCKWISE_180 ? this.size : new Vec3i(this.size.getZ(), this.size.getY(), this.size.getX());
		BlockPos low = low(this.size);
		BlockPos high = low.offset(this.size.getX() - 1, 0, this.size.getZ() - 1);
		// If a side is an even number of blocks long, its center is not exactly in the middle
		BlockPos shift = low(newSize).subtract(BlockPos.min(low.rotate(turn), high.rotate(turn)));
		Map<BlockPos, BlockState> turned = new LinkedHashMap<>();
		this.blocks.forEach((pos, block) -> turned.put(pos.rotate(turn).offset(shift), block.rotate(turn)));
		return new Build(newSize, turned);
	}

	/** With everything that {@link BlockWork#comesByItself comes by itself} once it is built, except for flowing water. Only to look at. */
	public Build complete() {
		Map<BlockPos, BlockState> all = new LinkedHashMap<>(this.blocks);
		this.blocks.forEach((pos, block) -> {
			BlockWork.otherHalf(pos, block, all::putIfAbsent);
			if (block.getBlock() instanceof PistonBaseBlock && block.getValue(PistonBaseBlock.EXTENDED)) {
				Direction front = block.getValue(PistonBaseBlock.FACING);
				PistonType type = block.is(Blocks.STICKY_PISTON) ? PistonType.STICKY : PistonType.DEFAULT;
				all.putIfAbsent(pos.relative(front), Blocks.PISTON_HEAD.defaultBlockState().setValue(PistonHeadBlock.FACING, front).setValue(PistonHeadBlock.TYPE, type));
			}
		});
		return new Build(this.size, all);
	}

	/** For an icon: in big builds, each block stands for a cube of them. Without what is hidden inside. */
	Build small() {
		int step = Math.ceilDiv(Math.max(this.size.getX(), Math.max(this.size.getY(), this.size.getZ())), MAX_SMALL_SIZE);
		Vec3i newSize = new Vec3i(Math.ceilDiv(this.size.getX(), step), Math.ceilDiv(this.size.getY(), step), Math.ceilDiv(this.size.getZ(), step));
		BlockPos low = low(this.size);
		BlockPos newLow = low(newSize);
		Map<BlockPos, BlockState> small = new LinkedHashMap<>();
		this.complete().blocks.forEach((pos, block) -> small.merge(
			newLow.offset(Math.floorDiv(pos.getX() - low.getX(), step), Math.floorDiv(pos.getY(), step), Math.floorDiv(pos.getZ() - low.getZ(), step)), block,
			// The highest one is seen best. Flowers and fences would look huge
			(lower, higher) -> isFull(higher) || !isFull(lower) ? higher : lower
		));
		Map<BlockPos, BlockState> visible = new LinkedHashMap<>(small);
		visible.keySet().removeIf(pos -> Arrays.stream(Direction.values()).allMatch(side -> small.getOrDefault(pos.relative(side), Blocks.AIR.defaultBlockState()).isSolidRender()));
		return new Build(newSize, visible);
	}

	private static boolean isFull(final BlockState block) {
		return block.getBlock() instanceof LiquidBlock || block.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
	}

	/** The id of what most of it is made of, as an item. */
	String mainItem() {
		Map<Item, Integer> counts = new HashMap<>();
		this.blocks.values().forEach(block -> counts.merge(BlockWork.item(block), 1, Integer::sum));
		return BuiltInRegistries.ITEM.getKey(counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey()).toString();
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
