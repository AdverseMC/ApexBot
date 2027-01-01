package dev.apexbot.build;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCauldronBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;

/** Which clicks turn what is in a place into what should be there. */
public final class BlockWork {
	public enum Kind {
		/** It is as it should be. */
		DONE,
		/** Something else has to be there first, such as the block it hangs on. */
		WAIT,
		/** Use the item on a neighbour. */
		PLACE,
		/** Use a bucket on a neighbour. */
		POUR,
		/** Use the item on the block that is there already: a second slab, another candle. */
		ADD,
		/** Use the item, or the bare hand, on the block that is there already, for something other than another one of it. */
		USE,
		/** Break what is there. */
		DIG
	}

	/** @param item what to do it with. {@link Items#AIR} for a bare hand or any tool */
	public record Step(Kind kind, Item item) {
		private static final Step DONE = new Step(Kind.DONE, Items.AIR);
		private static final Step WAIT = new Step(Kind.WAIT, Items.AIR);
		public static final Step DIG = new Step(Kind.DIG, Items.AIR);

		/** Then it is better to sneak: a click places something even on a chest or a door, instead of opening it. */
		public boolean onNeighbour() {
			return this.kind == Kind.PLACE || this.kind == Kind.POUR;
		}
	}

	/**
	 * What depends on how a block is placed. Everything else about a block follows from its neighbours, such as how fences connect,
	 * or changes by itself, such as how far wheat has grown.
	 */
	private static final Set<String> CHOSEN = Set.of(
		"axis", "facing", "half", "hinge", "rotation", "face", "orientation", "hanging", "attachment", "vertical_direction"
	);
	/** How many of the same thing are in one place. */
	private static final List<IntegerProperty> AMOUNTS = List.of(
		BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT,
		BlockStateProperties.SEGMENT_AMOUNT
	);

	/** What follows from the power, the player or the plants nearby. Setting it without that would not last. */
	private static final Set<String> LIVE = Set.of("powered", "power", "triggered", "extended", "enabled", "locked", "persistent", "distance", "snowy", "occupied");

	/** Those of them that follow from the power. */
	private static final Set<String> POWERED_BY = Set.of("powered", "power", "triggered", "extended", "enabled", "locked", "lit");

	private static final float HARD = 10.0F;

	private BlockWork() {
	}

	// ---- About blocks ----

	/** The other half of a door, bed or tall flower, the end of a piston, and flowing water. */
	static boolean comesByItself(final BlockState state) {
		return state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER
			|| state.getOptionalValue(BlockStateProperties.BED_PART).orElse(null) == BedPart.HEAD
			|| state.is(Blocks.PISTON_HEAD)
			|| state.is(Blocks.MOVING_PISTON)
			|| state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource();
	}

	static boolean canBePlaced(final BlockState state) {
		return item(state) != Items.AIR;
	}

	/** What to place it with. */
	static Item item(final BlockState state) {
		if (state.getBlock() instanceof LiquidBlock) {
			return bucketOf(state);
		} else if (state.getBlock() instanceof FlowerPotBlock) {
			return Items.FLOWER_POT;
		}

		// A stem of kelp or a vine is grown from the same item as its tip, but only the tip knows that
		Item item = state.getBlock().asItem();
		return item != Items.AIR ? item : GROWN_FROM.getOrDefault(state.getBlock(), Items.AIR);
	}

	private static final Map<Block, Item> GROWN_FROM = Map.of(
		Blocks.KELP_PLANT, Items.KELP, Blocks.TWISTING_VINES_PLANT, Items.TWISTING_VINES, Blocks.WEEPING_VINES_PLANT, Items.WEEPING_VINES,
		Blocks.CAVE_VINES_PLANT, Items.GLOW_BERRIES
	);

	private static Item bucketOf(final BlockState state) {
		return state.getFluidState().is(FluidTags.LAVA) ? Items.LAVA_BUCKET : Items.WATER_BUCKET;
	}

	private static Item plantIn(final BlockState pot) {
		return ((FlowerPotBlock)pot.getBlock()).getPotted().asItem();
	}

	/** Everything it takes in survival mode. */
	static Map<Item, Integer> materials(final BlockState state) {
		Map<Item, Integer> needed = new HashMap<>();
		int amount = state.getOptionalValue(BlockStateProperties.SLAB_TYPE).orElse(null) == SlabType.DOUBLE ? 2 : 1;
		for (IntegerProperty property : AMOUNTS) {
			amount = state.getOptionalValue(property).orElse(amount);
		}

		needed.put(item(state), amount);
		if (state.getBlock() instanceof FlowerPotBlock && plantIn(state) != Items.AIR) {
			needed.put(plantIn(state), 1);
		}

		if (needsWaterInside(state) || state.is(Blocks.WATER_CAULDRON)) {
			needed.put(Items.WATER_BUCKET, 1);
		} else if (state.is(Blocks.LAVA_CAULDRON)) {
			needed.put(Items.LAVA_BUCKET, 1);
		} else if (state.is(Blocks.POWDER_SNOW_CAULDRON)) {
			needed.put(Items.POWDER_SNOW_BUCKET, 1);
		}

		return needed;
	}

	private static boolean needsWaterInside(final BlockState state) {
		return !(state.getBlock() instanceof LiquidBlock) && state.getFluidState().isSource();
	}

	/** Seagrass and kelp are always in water. Anything else can be without. */
	private static boolean growsInWater(final BlockState state) {
		return needsWaterInside(state) && !state.hasProperty(BlockStateProperties.WATERLOGGED);
	}

	/** Something that people open to go through. */
	static boolean isDoor(final BlockState state) {
		return state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock;
	}

	/** Gives power on its own, or for a moment when something next to it changes. */
	static boolean isPowerSource(final BlockState state) {
		return state.getBlock() instanceof LeverBlock && state.getValue(BlockStateProperties.POWERED) || state.is(Blocks.REDSTONE_BLOCK) || state.is(Blocks.REDSTONE_TORCH)
			|| state.is(Blocks.REDSTONE_WALL_TORCH) || state.is(Blocks.OBSERVER);
	}

	// ---- Without a click ----

	/** The block as it was saved, down to how a wire bends. Only what is {@link #LIVE} stays as it is now. */
	public static BlockState exactly(final BlockState now, final BlockState wanted) {
		BlockState state = now.is(wanted.getBlock()) ? now : wanted.getBlock().defaultBlockState();
		for (Property<?> property : wanted.getProperties()) {
			state = LIVE.contains(property.getName()) && !(wanted.getBlock() instanceof LeverBlock) ? state : copy(state, wanted, property);
		}

		return state;
	}

	private static <T extends Comparable<T>> BlockState copy(final BlockState to, final BlockState from, final Property<T> property) {
		return to.setValue(property, from.getValue(property));
	}

	/** Puts a block there exactly as it was saved, with its other half if it has one. Nothing notices until {@link #wake}. */
	static void put(final Level level, final BlockPos pos, final BlockState wanted) {
		int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		BlockState state = exactly(level.getBlockState(pos), wanted);
		if (state.hasProperty(BlockStateProperties.PERSISTENT)) {
			// As if a player had placed it, or leaves without a trunk would be gone soon
			state = state.setValue(BlockStateProperties.PERSISTENT, true);
		}

		level.setBlock(pos, state, flags);
		otherHalf(pos, state, (place, half) -> level.setBlock(place, half, flags));
	}

	/** The same down to what is {@link #LIVE}, for something that has moved by itself. */
	static void restore(final Level level, final BlockPos pos, final BlockState saved) {
		BlockState now = level.getBlockState(pos);
		boolean moves = saved.getProperties().stream().anyMatch(property -> POWERED_BY.contains(property.getName()));
		if (!isSame(now, saved)) {
			put(level, pos, saved);
		}

		if (moves && !now.equals(saved)) {
			level.setBlock(pos, saved, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			otherHalf(pos, saved, (place, half) -> level.setBlock(place, half, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
		}
	}

	/** @param putting gets the upper half of a door or tall flower, or the head of a bed, if this is the rest of it */
	static void otherHalf(final BlockPos pos, final BlockState state, final BiConsumer<BlockPos, BlockState> putting) {
		if (state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.LOWER) {
			putting.accept(pos.above(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		} else if (state.getOptionalValue(BlockStateProperties.BED_PART).orElse(null) == BedPart.FOOT) {
			putting.accept(pos.relative(state.getValue(BedBlock.FACING)), state.setValue(BedBlock.PART, BedPart.HEAD));
		}
	}

	/** Has a block, and everything around it, react as it would to a click. */
	static void wake(final Level level, final BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		// A piston that is only turned does not look for power by itself
		level.neighborChanged(pos, state.getBlock(), null);
		level.updateNeighborsAt(pos, state.getBlock());
		if (isPowerSource(state)) {
			// It also powers what is behind the block it is attached to
			for (Direction direction : Direction.values()) {
				level.updateNeighborsAt(pos.relative(direction), state.getBlock());
			}
		}
	}

	// ---- What to do next ----

	/** @param wanted what should be there in the end. Air to have it cleared */
	public static Step next(final Level level, final BlockPos pos, final BlockState wanted) {
		BlockState now = level.getBlockState(pos);
		if (wanted.isAir()) {
			return isGone(level, pos) ? Step.DONE : Step.DIG;
		}

		if (wanted.getBlock() instanceof LiquidBlock || growsInWater(wanted) && !isSame(now, wanted)) {
			boolean full = now.getFluidState().isSource() && now.getFluidState().is(wanted.getFluidState().getType());
			if (!full) {
				return now.canBeReplaced() ? new Step(Kind.POUR, bucketOf(wanted)) : Step.DIG;
			} else if (wanted.getBlock() instanceof LiquidBlock) {
				return Step.DONE;
			}
		}

		if (!isSame(now, wanted)) {
			if (now.is(Blocks.FLOWER_POT) && wanted.getBlock() instanceof FlowerPotBlock) {
				return new Step(Kind.USE, plantIn(wanted));
			} else if (now.is(Blocks.CAULDRON) && wanted.getBlock() instanceof AbstractCauldronBlock) {
				return new Step(Kind.USE, wanted.is(Blocks.WATER_CAULDRON) ? Items.WATER_BUCKET : wanted.is(Blocks.LAVA_CAULDRON) ? Items.LAVA_BUCKET : Items.POWDER_SNOW_BUCKET);
			} else if (!now.canBeReplaced()) {
				return Step.DIG;
			}

			boolean falls = wanted.getBlock() instanceof FallingBlock && FallingBlock.isFree(level.getBlockState(pos.below()));
			return falls || !wanted.canSurvive(level, pos) || !hasNeighbour(level, pos) ? Step.WAIT : new Step(Kind.PLACE, item(wanted));
		}

		return adjust(now, wanted);
	}

	/** It is the right block, but perhaps not in the right way. */
	private static Step adjust(final BlockState now, final BlockState wanted) {
		if (!isTurnedRight(now, wanted)) {
			return Step.DIG;
		}

		if (wanted.getBlock() instanceof SlabBlock && now.getValue(SlabBlock.TYPE) != wanted.getValue(SlabBlock.TYPE)) {
			return wanted.getValue(SlabBlock.TYPE) == SlabType.DOUBLE && now.getValue(SlabBlock.TYPE) == SlabType.BOTTOM ? new Step(Kind.ADD, item(wanted)) : Step.DIG;
		}

		for (IntegerProperty amount : AMOUNTS) {
			if (wanted.hasProperty(amount) && !now.getValue(amount).equals(wanted.getValue(amount))) {
				return now.getValue(amount) < wanted.getValue(amount) ? new Step(Kind.ADD, item(wanted)) : Step.DIG;
			}
		}

		if (needsWaterInside(wanted) && !now.getFluidState().isSource()) {
			return new Step(Kind.USE, Items.WATER_BUCKET);
		}

		boolean opens = wanted.getBlock() instanceof DoorBlock || wanted.getBlock() instanceof TrapDoorBlock || wanted.getBlock() instanceof FenceGateBlock;
		boolean differs = opens && !wanted.is(Blocks.IRON_DOOR) && !wanted.is(Blocks.IRON_TRAPDOOR) && now.getValue(BlockStateProperties.OPEN) != wanted.getValue(BlockStateProperties.OPEN)
			|| wanted.getBlock() instanceof RepeaterBlock && !now.getValue(RepeaterBlock.DELAY).equals(wanted.getValue(RepeaterBlock.DELAY))
			|| wanted.getBlock() instanceof LeverBlock && now.getValue(BlockStateProperties.POWERED) != wanted.getValue(BlockStateProperties.POWERED)
			|| wanted.getBlock() instanceof ComparatorBlock && now.getValue(ComparatorBlock.MODE) != wanted.getValue(ComparatorBlock.MODE);
		return differs ? new Step(Kind.USE, Items.AIR) : Step.DONE;
	}

	/** Whether it is the right block, no matter how it is turned. */
	public static boolean isSame(final BlockState now, final BlockState wanted) {
		// Grass turns to dirt under other blocks, and dirt to grass in the light. Tips of vines turn to stems, and the other way round
		return now.is(wanted.getBlock())
			|| now.is(Blocks.DIRT) && wanted.is(Blocks.GRASS_BLOCK)
			|| now.is(Blocks.GRASS_BLOCK) && wanted.is(Blocks.DIRT)
			|| now.getBlock() instanceof GrowingPlantBlock && wanted.getBlock() instanceof GrowingPlantBlock && item(now) == item(wanted);
	}

	private static boolean isTurnedRight(final BlockState now, final BlockState wanted) {
		for (Property<?> property : wanted.getProperties()) {
			if (CHOSEN.contains(property.getName()) && now.hasProperty(property) && !now.getValue(property).equals(wanted.getValue(property))) {
				// Gates turn towards whoever opens them, so only the line they stand in counts
				boolean gate = wanted.getBlock() instanceof FenceGateBlock
					&& now.getValue(FenceGateBlock.FACING).getAxis() == wanted.getValue(FenceGateBlock.FACING).getAxis();
				if (!gate) {
					return false;
				}
			}
		}

		return true;
	}

	/**
	 * Whether placing this would be right, or as right as it gets with the first click.
	 *
	 * @param placed what would be there after the click
	 * @param anyWay if it does not matter how it is turned, because it can be turned afterwards. The other half of a bed would be in the wrong place
	 */
	public static boolean isGoodStart(final Level level, final BlockPos pos, final BlockState placed, final BlockState wanted, final boolean anyWay) {
		if (!isSame(placed, wanted) && !(placed.is(Blocks.FLOWER_POT) && wanted.getBlock() instanceof FlowerPotBlock)
			&& !(placed.is(Blocks.CAULDRON) && wanted.getBlock() instanceof AbstractCauldronBlock)) {
			return false;
		} else if (anyWay && !(wanted.getBlock() instanceof BedBlock)) {
			return true;
		} else if (!isTurnedRight(placed, wanted)) {
			return false;
		}

		if (wanted.getBlock() instanceof SlabBlock) {
			// The second half goes on top of the first
			SlabType first = wanted.getValue(SlabBlock.TYPE) == SlabType.DOUBLE ? SlabType.BOTTOM : wanted.getValue(SlabBlock.TYPE);
			return placed.getValue(SlabBlock.TYPE) == first;
		} else if (wanted.getBlock() instanceof ChestBlock && wanted.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			// The first half is an ordinary chest until the second one is put next to it
			Direction partner = ChestBlock.getConnectedDirection(wanted);
			return placed.getValue(ChestBlock.TYPE) == wanted.getValue(ChestBlock.TYPE) || !level.getBlockState(pos.relative(partner)).is(wanted.getBlock());
		}

		return true;
	}

	/** Whether nothing is left here to break. Water, lava and fire cannot be broken, but grass and snow can. */
	static boolean isGone(final Level level, final BlockPos pos) {
		BlockState now = level.getBlockState(pos);
		return now.canBeReplaced() && (now.isAir() || now.getBlock() instanceof LiquidBlock || !canBePlaced(now) || now.getDestroySpeed(level, pos) < 0.0F || !canBreak(level, pos));
	}

	/** Whether there is something to aim at with the left button. */
	public static boolean canBreak(final Level level, final BlockPos pos) {
		return !level.getBlockState(pos).getShape(level, pos).isEmpty();
	}

	/** Takes several seconds even with a diamond pickaxe, such as obsidian. */
	public static boolean isHard(final Level level, final BlockPos pos) {
		return level.getBlockState(pos).getDestroySpeed(level, pos) >= HARD;
	}

	/** Something to click on, so that a block ends up here. */
	static boolean hasNeighbour(final Level level, final BlockPos pos) {
		for (Direction direction : Direction.values()) {
			if (canClickOn(level, pos.relative(direction))) {
				return true;
			}
		}

		return false;
	}

	public static boolean canClickOn(final Level level, final BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.canBeReplaced() && !state.getShape(level, pos).isEmpty();
	}

	/** Whether a right click does something to the block itself, unless the player sneaks. Rather too many than too few. */
	public static boolean reactsToClick(final Level level, final BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.hasBlockEntity() || state.getMenuProvider(level, pos) != null || state.hasProperty(BlockStateProperties.OPEN) || state.hasProperty(BlockStateProperties.POWERED)
			|| state.hasProperty(BlockStateProperties.MODE_COMPARATOR) || state.hasProperty(BlockStateProperties.LIT) || state.getBlock() instanceof BedBlock
			|| state.getBlock() instanceof FlowerPotBlock || state.getBlock() instanceof AbstractCauldronBlock;
	}
}