package dev.apexbot.ai.nav;

import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * What a walking bot needs to know about the blocks of one world. Shared by all bots in it, never loads chunks, and
 * remembers per block type whether it can be walked on or through.
 */
public final class Terrain implements JumpPlanner.Space {
	/** Which blocks to stay out of is data, so a datapack or a new version needs no code. */
	public static final TagKey<Block> HAZARDS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("apexbot", "hazards"));

	static final byte AIR = 1;
	static final byte WATER = 2;
	static final byte WEB = 3;
	/** Scaffolding, too. */
	static final byte LADDER = 4;
	/** Can be stood on. */
	static final byte WALL = 5;
	/** Fences and the like: too high to jump on. */
	static final byte TALL = 6;
	static final byte HAZARD = 7;
	/** A door or a gate that is open, or that anyone can open by hand. Bots only go straight through, never past it or around its corner. */
	static final byte DOOR = 8;
	/** A closed trapdoor at the bottom of its place. Bots stand on it with their feet in the same place, and do not fall through. */
	static final byte FLOOR = 9;

	private static final double CARPET_HEIGHT = 0.2;
	private static final double HALF_WIDTH = 0.29;
	private static final int CHUNK_CACHE = 64;

	private final ServerLevel level;
	private final boolean ignoreFire;
	private final Reference2ByteOpenHashMap<BlockState> kinds = new Reference2ByteOpenHashMap<>();
	private final Reference2BooleanOpenHashMap<BlockState> footings = new Reference2BooleanOpenHashMap<>();
	private final @Nullable LevelChunk[] chunks = new LevelChunk[CHUNK_CACHE];
	private final long[] chunkKeys = new long[CHUNK_CACHE];
	private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

	/** @param ignoreFire explosions leave so much of it that some bots should walk right through */
	public Terrain(final ServerLevel level, final boolean ignoreFire) {
		this.level = level;
		this.ignoreFire = ignoreFire;
	}

	/** Chunks can be unloaded between ticks. Call this at the start of each. */
	public void startTick() {
		Arrays.fill(this.chunks, null);
	}

	/** Tags can change when datapacks are reloaded. */
	public void forgetBlockTypes() {
		this.kinds.clear();
		this.footings.clear();
	}

	public BlockState state(final int x, final int y, final int z) {
		int chunkX = x >> 4;
		int chunkZ = z >> 4;
		long key = ChunkPos.pack(chunkX, chunkZ);
		int slot = (chunkX & 7) << 3 | chunkZ & 7;
		LevelChunk chunk = this.chunks[slot];
		if (chunk == null || this.chunkKeys[slot] != key) {
			chunk = this.level.getChunkSource().getChunkNow(chunkX, chunkZ);
			if (chunk == null) {
				// Not loaded: a wall, so nobody plans to go there
				return Blocks.BEDROCK.defaultBlockState();
			}

			this.chunks[slot] = chunk;
			this.chunkKeys[slot] = key;
		}

		return chunk.getBlockState(this.cursor.set(x, y, z));
	}

	byte kind(final int x, final int y, final int z) {
		BlockState state = this.state(x, y, z);
		byte kind = this.kinds.getByte(state);
		if (kind == 0) {
			kind = this.classify(state);
			this.kinds.put(state, kind);
		}

		return kind;
	}

	private byte classify(final BlockState state) {
		if (this.ignoreFire && state.is(BlockTags.FIRE)) {
			return AIR;
		} else if (state.is(HAZARDS)) {
			return HAZARD;
		} else if (state.is(Blocks.COBWEB)) {
			return WEB;
		} else if (state.getBlock() instanceof IronBarsBlock || state.getBlock() instanceof TrapDoorBlock && isOpened(state)) {
			// Glass panes, too. Whoever walks on top of something so thin falls off
			return TALL;
		} else if (state.is(Blocks.LADDER) || state.is(Blocks.SCAFFOLDING)) {
			return LADDER;
		} else if (state.getBlock() instanceof DoorBlock door && (isOpened(state) || door.type().canOpenByHand()) || state.getBlock() instanceof FenceGateBlock && !isOpened(state)) {
			return DOOR;
		}

		VoxelShape shape = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		double height = shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y);
		if (height > 1.0) {
			return TALL;
		} else if (height > CARPET_HEIGHT) {
			return WALL;
		} else if (height > 0.0 && state.getBlock() instanceof TrapDoorBlock) {
			return FLOOR;
		}

		return state.getFluidState().isEmpty() ? AIR : WATER;
	}

	// ---- Simple questions ----

	/** Whether the block stops movement. */
	public boolean isSolid(final double x, final double y, final double z) {
		byte kind = this.kind(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		if (kind == DOOR) {
			// An open one is only a thin panel at one side
			BlockState state = this.state(Mth.floor(x), Mth.floor(y), Mth.floor(z));
			return !isOpened(state) || state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).bounds().contains(Mth.frac(x), Mth.frac(y), Mth.frac(z));
		}

		return kind == WALL || kind == TALL;
	}

	public boolean isWeb(final int x, final int y, final int z) {
		return this.kind(x, y, z) == WEB;
	}

	/** @param cell a packed {@link BlockPos} */
	public boolean isLadder(final long cell) {
		return this.kind(BlockPos.getX(cell), BlockPos.getY(cell), BlockPos.getZ(cell)) == LADDER;
	}

	public boolean isScaffolding(final BlockPos pos) {
		return this.state(pos.getX(), pos.getY(), pos.getZ()).is(Blocks.SCAFFOLDING);
	}

	public boolean isLiquid(final Vec3 pos) {
		return !this.state(Mth.floor(pos.x), Mth.floor(pos.y), Mth.floor(pos.z)).getFluidState().isEmpty();
	}

	public boolean isLava(final BlockPos pos) {
		return this.state(pos.getX(), pos.getY(), pos.getZ()).is(Blocks.LAVA);
	}

	public boolean isWaterSource(final BlockPos pos) {
		return this.state(pos.getX(), pos.getY(), pos.getZ()).is(Blocks.WATER) && this.state(pos.getX(), pos.getY(), pos.getZ()).getFluidState().isSource();
	}

	/** Whether nothing solid is between two points, checked at evenly spaced spots. */
	public boolean isClear(final Vec3 from, final Vec3 to, final int spots) {
		for (int i = 1; i <= spots; i++) {
			Vec3 point = from.lerp(to, i / (spots + 1.0));
			if (this.isSolid(point.x, point.y, point.z)) {
				return false;
			}
		}

		return true;
	}

	// ---- Walking ----

	static boolean isOpen(final byte kind) {
		return kind == AIR || kind == WATER || kind == WEB || kind == LADDER;
	}

	/** Can a bot be with its feet in this cell? */
	public boolean canStand(final int x, final int y, final int z) {
		byte feet = this.kind(x, y, z);
		if (!isOpen(feet) && feet != FLOOR || !isOpen(this.kind(x, y + 1, z))) {
			return false;
		}

		if (feet == WATER || feet == LADDER || feet == FLOOR) {
			return true;
		}

		byte below = this.kind(x, y - 1, z);
		return below == WALL || below == LADDER;
	}

	/** Whether someone can stand on this block. Ladders and scaffolding are something to stand on, too. */
	boolean canStandOn(final BlockPos block) {
		byte kind = this.kind(block.getX(), block.getY(), block.getZ());
		return kind == WALL || kind == LADDER;
	}

	// ---- Doors ----

	private static boolean isOpened(final BlockState state) {
		return state.getValue(BlockStateProperties.OPEN);
	}

	/** Whether a bot can go through a door or gate with its feet in this cell, once that is open. */
	boolean isDoorway(final int x, final int y, final int z) {
		byte head = this.kind(x, y + 1, z);
		return this.kind(x, y, z) == DOOR && (isOpen(head) || head == DOOR) && this.kind(x, y - 1, z) == WALL;
	}

	/** Whether the way through leads along the x axis. If not, it is the z axis. */
	boolean leadsAlongX(final int x, final int y, final int z) {
		return this.state(x, y, z).getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X;
	}

	/** What has to be opened before a bot can be with its feet in this cell, or null. */
	@Nullable BlockPos closedDoor(final int x, final int y, final int z) {
		for (int up = 0; up <= 1; up++) {
			if (this.kind(x, y + up, z) == DOOR && !isOpened(this.state(x, y + up, z))) {
				return new BlockPos(x, y + up, z);
			}
		}

		return null;
	}

	/** How high a player jumps, a little less to be safe. */
	private static final double JUMP_HEIGHT = 1.2;

	/** Whether a jump from the block below one cell leads to the cell that is one higher in another column. From a slab or a bed, a whole block is too high. */
	boolean canStepUp(final int x, final int y, final int z, final int toX, final int toZ) {
		return 1.0 + this.top(toX, y, toZ) - this.top(x, y - 1, z) <= JUMP_HEIGHT;
	}

	/** How high the feet of a bot really are when it stands in this cell. On a slab, that is lower than the cell. */
	public double standingHeight(final BlockPos feet) {
		if (this.kind(feet.getX(), feet.getY(), feet.getZ()) == FLOOR) {
			return feet.getY() + this.state(feet.getX(), feet.getY(), feet.getZ()).getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y);
		}

		return feet.getY() - 1.0 + this.top(feet.getX(), feet.getY() - 1, feet.getZ());
	}

	/** How much of its place a block fills, from the bottom. */
	private double top(final int x, final int y, final int z) {
		return this.kind(x, y, z) == WALL ? this.state(x, y, z).getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(Direction.Axis.Y) : 1.0;
	}

	static final int NOWHERE = Integer.MIN_VALUE;

	/** The height a bot ends up at when walking into a column from height y, or {@link #NOWHERE} if it must not. */
	int landing(final int x, final int y, final int z, final int maxDrop) {
		if (this.canStand(x, y, z)) {
			return y;
		}

		if (isOpen(this.kind(x, y, z)) && isOpen(this.kind(x, y + 1, z))) {
			for (int drop = 1; drop <= maxDrop; drop++) {
				if (this.canStand(x, y - drop, z)) {
					// On a slab, it would fall half a block further
					return drop < maxDrop || this.top(x, y - drop - 1, z) == 1.0 ? y - drop : NOWHERE;
				}

				if (!isOpen(this.kind(x, y - drop, z))) {
					return NOWHERE;
				}
			}

			return NOWHERE;
		}

		return this.canStand(x, y + 1, z) ? y + 1 : NOWHERE;
	}

	// ---- Jumping ----

	private static final float NORMAL_FRICTION = 0.6F;

	/** A whole block that is neither slippery nor sticky: something to jump from, and to land on. */
	boolean isFooting(final int x, final int y, final int z) {
		BlockState state = this.state(x, y, z);
		if (state.isAir()) {
			return false;
		}

		return this.footings.computeIfAbsent(state, (BlockState key) -> {
			Block block = key.getBlock();
			return this.kind(x, y, z) == WALL
				&& key.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
				&& block.getFriction() == NORMAL_FRICTION
				&& block.getSpeedFactor() == 1.0F
				&& block.getJumpFactor() == 1.0F;
		});
	}

	/** Whether there is only air in all these cells, given as x, y, z, x, y, z... from here. */
	boolean isFlyable(final int x, final int y, final int z, final int[] cells) {
		for (int i = 0; i < cells.length; i += 3) {
			if (this.kind(x + cells[i], y + cells[i + 1], z + cells[i + 2]) != AIR) {
				return false;
			}
		}

		return true;
	}

	@Override
	public boolean isSupported(final double x, final double y, final double z) {
		int below = Mth.floor(y - 0.01);
		double side = JumpBody.HALF_WIDTH - 1.0E-6;
		return this.isWall(Mth.floor(x - side), below, Mth.floor(z - side))
			|| this.isWall(Mth.floor(x - side), below, Mth.floor(z + side))
			|| this.isWall(Mth.floor(x + side), below, Mth.floor(z - side))
			|| this.isWall(Mth.floor(x + side), below, Mth.floor(z + side));
	}

	private boolean isWall(final int x, final int y, final int z) {
		return this.kind(x, y, z) == WALL;
	}

	@Override
	public boolean isFree(final double x, final double y, final double z) {
		double side = JumpBody.HALF_WIDTH - 1.0E-6;
		int toX = Mth.floor(x + side);
		int toY = Mth.floor(y + JumpBody.HEIGHT - 0.01);
		int toZ = Mth.floor(z + side);
		for (int blockY = Mth.floor(y + 0.01); blockY <= toY; blockY++) {
			for (int blockX = Mth.floor(x - side); blockX <= toX; blockX++) {
				for (int blockZ = Mth.floor(z - side); blockZ <= toZ; blockZ++) {
					if (this.kind(blockX, blockY, blockZ) != AIR) {
						return false;
					}
				}
			}
		}

		return true;
	}

	// ---- Straight lines ----

	/**
	 * Walks a straight line as wide as a bot. Returns the final height, or {@link #NOWHERE} if unsafe or blocked. Cobwebs count as blocked, unless
	 * the bot is in the middle of one and has to get out somehow.
	 */
	int trace(final Vec3 from, final double toX, final double toZ, final int maxDrop) {
		double dx = toX - from.x;
		double dz = toZ - from.z;
		double distance = Math.max(Math.sqrt(dx * dx + dz * dz), 0.001);
		double sideX = -dz / distance * HALF_WIDTH;
		double sideZ = dx / distance * HALF_WIDTH;
		int steps = Math.max(1, Mth.ceil(distance / 0.4));
		int y = Mth.floor(from.y + 0.5);
		int lastX = Mth.floor(from.x);
		int lastZ = Mth.floor(from.z);
		boolean avoidWebs = !this.hasWeb(lastX, y, lastZ);
		for (int i = 1; i <= steps; i++) {
			double x = from.x + dx * i / steps;
			double z = from.z + dz * i / steps;
			int before = y;
			y = this.landing(Mth.floor(x), y, Mth.floor(z), maxDrop);
			boolean tooHigh = y > before && !this.canStepUp(lastX, before, lastZ, Mth.floor(x), Mth.floor(z));
			lastX = Mth.floor(x);
			lastZ = Mth.floor(z);
			if (y == NOWHERE || tooHigh || avoidWebs && this.hasWeb(Mth.floor(x), y, Mth.floor(z))) {
				return NOWHERE;
			}

			for (int side = -1; side <= 1; side += 2) {
				int besideX = Mth.floor(x + sideX * side);
				int besideZ = Mth.floor(z + sideZ * side);
				int sideY = this.landing(besideX, y, besideZ, maxDrop);
				if (sideY == NOWHERE || sideY > y || avoidWebs && this.hasWeb(besideX, y, besideZ)) {
					return NOWHERE;
				}
			}
		}

		return y;
	}

	/** At the feet or the head of a bot in this cell. */
	boolean hasWeb(final int x, final int y, final int z) {
		return this.isWeb(x, y, z) || this.isWeb(x, y + 1, z);
	}

	/** Is it safe to walk that far in that direction? */
	public boolean isSafe(final Vec3 from, final double directionX, final double directionZ, final double distance, final int maxDrop) {
		return this.trace(from, from.x + directionX * distance, from.z + directionZ * distance, maxDrop) != NOWHERE;
	}

	/** Would stepping into this column mean a harmful fall or a hazard? */
	public boolean isDeadly(final double x, final int y, final double z, final int maxDrop) {
		int blockX = Mth.floor(x);
		int blockZ = Mth.floor(z);
		byte kind = this.kind(blockX, y, blockZ);
		if (kind != AIR) {
			return kind == HAZARD;
		}

		for (int drop = 1; drop <= maxDrop + 1; drop++) {
			byte below = this.kind(blockX, y - drop, blockZ);
			if (below != AIR && below != WEB) {
				return below == HAZARD;
			}
		}

		return true;
	}

	/** The middle first, then the sides, then the corners. */
	private static final int[] HANG_X = {0, 1, -1, 0, 0, 1, 1, -1, -1};
	private static final int[] HANG_Z = {0, 0, 0, 1, -1, 1, -1, 1, -1};

	/** The cell a bot is in. It may be hanging over an edge while standing on the block beside it. */
	public long cellAt(final Vec3 pos) {
		int y = Mth.floor(pos.y + 0.5);
		for (int i = 0; i < HANG_X.length; i++) {
			int x = Mth.floor(pos.x + HANG_X[i] * HALF_WIDTH);
			int z = Mth.floor(pos.z + HANG_Z[i] * HALF_WIDTH);
			if (this.canStand(x, y, z) || this.isDoorway(x, y, z)) {
				return BlockPos.asLong(x, y, z);
			}
		}

		return BlockPos.asLong(Mth.floor(pos.x), y, Mth.floor(pos.z));
	}

	/** The ground below a target that may be jumping or flying. */
	long groundBelow(final Vec3 pos) {
		int x = Mth.floor(pos.x);
		int y = Mth.floor(pos.y + 0.5);
		int z = Mth.floor(pos.z);
		for (int drop = 0; drop < 12; drop++) {
			if (this.canStand(x, y - drop, z) || this.isDoorway(x, y - drop, z)) {
				return BlockPos.asLong(x, y - drop, z);
			}
		}

		return this.cellAt(pos);
	}
}
