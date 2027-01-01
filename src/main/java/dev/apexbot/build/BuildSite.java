package dev.apexbot.build;

import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One build going up in one place, by any number of bots. The ground is divided among them, so that each builds a part of its own, with about as many
 * blocks as the others have. When one has finished its part, what is left is divided again. Whoever has to wait in its own part helps anywhere else. Everyone
 * asks for their next block with {@link #claim}, and gets one as long as there is any that can be placed right now, unless somebody else is much closer.
 *
 * <p>First almost everything goes that is in the way, also where the build has air. It is looked for again at the end.
 *
 * <p>Each part goes from the bottom to the top, because then the bots always have open space above. What needs a block above it, such as a hanging
 * lantern, waits until that is there. Doors come after everything else, because bots do not open them. If there are pistons, whatever gives power comes last, or they would push the unfinished build around.
 *
 * <p>A block can only be placed next to another one. Where there is none, bots put helper blocks. In survival mode they also climb on scaffolding. All of
 * that stays until everything is built, and is taken away at the end. What no bot could do is then put in without a click, so that nothing is missing.
 */
public final class BuildSite {
	/** Someone who does not renew a claim in this time has left, or has to fight. */
	private static final int CLAIM_TICKS = 40;
	/** After a block did not work, it has to wait this long, and longer each time. */
	private static final int RETRY_TICKS = 10;
	private static final int TRIES = 4;
	/** The same if there is no way to it. Others may be about to open one. Not as long as {@link #NOBODY_BUSY}. */
	private static final int NO_WAY_TICKS = 50;
	/** Without any progress for this long, everyone lets go of what they are doing and starts again with what is missing. */
	private static final int GIVE_UP = 15 * 20;
	/** In survival mode longer, for every block of height: so long it takes to climb down and up again somewhere else, while the others can only wait. */
	private static final int CLIMBING_TICKS = 20;
	/** The same if nobody has had anything to do for this long. */
	private static final int NOBODY_BUSY = 3 * 20;
	/** How often to try again what is missing after everything was done. */
	private static final int REPAIRS = 3;
	/** So long, nobody builds in front of somebody who was mining. That one says so in every tick. */
	private static final int MINING_TICKS = 3;
	/** How far away what somebody mines can be, rounded up. */
	private static final int MINING_REACH = 6;
	/** Seen from that far beside it, a block is still in the way. */
	private static final double MINING_MARGIN = 0.1;
	/** A way that was opened to a block deep inside stays open this long at most. Two of them could wait for each other. */
	private static final int SHAFT_TICKS = 1200;
	/** So often, a block is taken away to get to the same one. */
	private static final int MOST_COVERS = 24;
	/** How many places to look at for a way to a block that is buried, and what breaking a block counts there, compared to a step through the open. */
	private static final int SHAFT_CELLS = 6000;
	/** So far, fire jumps from one block to another. */
	private static final int FIRE_AROUND = 4;
	/** Fewer free blocks than this, with something all around them, are not worth getting into. */
	private static final int LARGEST_POCKET = 60;
	/** The deepest stairs to a buried block, and how much room it takes to jump up a step. */
	private static final int DEEPEST_STAIRS = 16;
	private static final int STAIRS_HEIGHT = 3;
	private static final double COVER_COST = 6.0;
	private static final double HARD_COVER_COST = 2.0;
	/** So often, the same water or lava is filled up. It may come back from somewhere else. */
	private static final int MOST_DAMS = 6;
	/** How often to look for more of them while there are any. Two springs of water make a third one. */
	private static final int SPRING_TICKS = 100;
	/** Longer, for every so many blocks of the box. */
	private static final int SPRING_BLOCKS = 2000;
	/** Pistons and sand need a moment before one can see whether everything is right. */
	private static final int SETTLE_TICKS = 10;
	/** How many layers may be ahead of the lowest one nearby. More could leave a hole that nobody gets into. */
	private static final int AHEAD = 3;
	/** After this long, a block that somebody is still trying to do no longer holds up those above it. */
	private static final int HOLD_UP_TICKS = 100;
	/** The same if several bots have tried for so long, one after the other. */
	private static final int HARD_TICKS = 300;
	/** What is nearby: the same square of the ground, this many bits wide, and those around it. */
	private static final int NEARBY_BITS = 3;
	/** Looking at every block takes a while, so in big builds it happens less often: one tick later for this many blocks. */
	private static final int SCANNED_PER_TICK = 1000;
	private static final int MOST_SCAN_TICKS = 20;
	/** How often to look for parts that hang in the air. */
	private static final int SCANS_PER_HELP = 5;
	/** So far away, what others build may still help. */
	private static final int HELPED_AROUND = 16;
	/** How far apart helper blocks for the same part are. */
	private static final int HELP_EVERY = 8;
	/** So long, whoever has placed a block has the next one next to it for itself. Others would first have to come. */
	private static final int KEEP_TICKS = 10;
	/** After this many bots have found no way to a block, the others need not try. */
	private static final int ENOUGH_TRIED = 4;
	/** A hole that somebody has dug to get through stays open this long, because others may need it, too. */
	private static final int HOLE_TICKS = 200;
	/** So often, the same block may be broken for that. Otherwise some could go on forever. */
	private static final int MOST_DUG = 3;
	/** Scaffolding stays for this long after the last block was taken away, if somebody up there may need it to get down. */
	private static final int WAY_DOWN_TICKS = 200;
	/** How far away such a column may be, and how far they can fall without it. */
	private static final int WAY_DOWN_AROUND = 16;
	private static final int SAFE_DROP = 3;
	/** How long it takes at most until a column of scaffolding has come down. */
	private static final int COMING_DOWN_TICKS = 60;
	/** From the top of some scaffolding, one gets to what is at most so far above it. */
	private static final int WAY_UP_REACH = 5;
	/** The shortest time between dividing the work and doing it again. */
	private static final int DIVIDE_TICKS = 10;
	/** How many of the nearest blocks to check for one that needs no walking. */
	private static final int REACH_CHECKS = 8;
	/** Blocks this close to another bot are for that one, because it is there already. */
	private static final double NEXT_TO = 5.0;
	/** How many of the nearest blocks to choose from. */
	private static final int CHOICES = 48;
	/** The order of power sources is above that of everything else that is built. */
	private static final int POWER_LAST = 1_000_000;
	private static final int LONGEST_COLUMN = 48;
	/** Where to look for scaffolding that has dropped. */
	private static final double DROPS_AROUND = 8.0;
	/** After everything else. Each column of scaffolding then has a range of its own, wide enough for any height. */
	private static final int CLEARED_LAST = 10_000_000;
	private static final int COLUMN_RANGE = 10_000;
	/** Below the block first, then beside it. */
	private static final Direction[] HELP_FROM = {Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
	private static final Direction[] HELP_BELOW = {Direction.DOWN};

	/** About so long, bots may look for a place to stand in one tick, on average. The others have to wait for the next one. */
	private static final long PLANNING_NANOS = 10_000_000L;
	/** The average is over about so many. */
	private static final double PLANS_COUNTED = 50.0;
	/** Some take much longer than others. So more bots may try than there is time for on average. */
	private static final int SPARE_PLANNERS = 4;
	/** Bots so close to each other would push each other. */
	private static final int TOO_CLOSE = 2;
	/** Counted as this much further away for each bot that is busy nearby, so that they spread out. */
	private static final double CROWD = 9.0;

	/** What to do with one block. */
	public static final class Cell {
		private final BlockPos pos;
		private final BlockState wanted;
		private final boolean isHelper;
		/** Whatever is lower comes first. */
		private int order;
		private int tries;
		/** When someone last looked, something else had to be there first. */
		private boolean waits;
		/** It was walled in, so a block next to it was taken away again. */
		private boolean isUncovered;
		/** For sorting: how far it is from the bot that is asking. */
		private double distance;
		/** Null until somebody asks. */
		private @Nullable Boolean hasFreeSide;
		/** Who has found no place to do it from. Somebody else may, such as from the other side of a wall. */
		private final Set<UUID> outOfReachFor = new HashSet<>();
		/** Who is locked in, and leaves it to somebody who is not. */
		private final Set<UUID> leftBy = new HashSet<>();
		private final Set<Direction> helpTried = EnumSet.noneOf(Direction.class);
		/** The block that was asked for so that scaffolding can stand nearby, or null. */
		private @Nullable BlockPos footing;
		private @Nullable UUID claimant;
		private long claimedUntil;
		/** When its claimant began. */
		private long claimedAt;
		/** When somebody first claimed it, or -1. */
		private long triedAt = -1L;
		/** Who has just placed the block it was waiting for. */
		private @Nullable UUID keptFor;
		private long keptUntil;
		private long notBefore;

		private Cell(final BlockPos pos, final BlockState wanted, final boolean isHelper) {
			this.pos = pos;
			this.wanted = wanted;
			this.isHelper = isHelper;
		}

		public BlockPos pos() {
			return this.pos;
		}

		public BlockState wanted() {
			return this.wanted;
		}

		/** Only there for a while, so any block will do. */
		public boolean isHelper() {
			return this.isHelper;
		}
	}

	/** One bot that builds here. */
	private static final class Worker {
		private final UUID who;
		private Vec3 place = Vec3.ZERO;
		private long seenAt;
		private @Nullable Cell cell;
		/** What is kept for it. */
		private @Nullable Cell next;
		/** Where it goes, or is, to do that. */
		private @Nullable BlockPos spot;
		/** Whether it has nothing to do and there is no way out for it. */
		private boolean isLockedIn;
		/** The columns that it builds, at height 0. */
		private final List<BlockPos> part = new ArrayList<>();
		/** Where it stands while it mines, or will stand, or null if it never has. */
		private @Nullable BlockPos minesFrom;
		private Vec3 minesWithEyeAt = Vec3.ZERO;
		private BlockPos mined = BlockPos.ZERO;
		private long minesUntil = -1L;

		private Worker(final UUID who) {
			this.who = who;
		}

		/** Whether a block there would be between it and what it mines, or wall it in. */
		private boolean needsFree(final BlockPos pos) {
			int up = pos.getY() - this.minesFrom.getY();
			int beside = Math.abs(pos.getX() - this.minesFrom.getX()) + Math.abs(pos.getZ() - this.minesFrom.getZ());
			return up == 1 && beside <= 1 || up == 2 && beside == 0
				|| new AABB(pos).inflate(MINING_MARGIN).clip(this.minesWithEyeAt, Vec3.atCenterOf(this.mined)).isPresent();
		}
	}

	/**
	 * A block of the build that was taken away to get to others.
	 *
	 * @param behind where those are. It is not put back before they are done
	 */
	private record Shaft(Set<BlockPos> behind, long until) {
	}

	private enum Stage {
		MAKING_ROOM, BUILDING, CLEARING_UP, OVER
	}

	/** So that the menu can say which one it means. */
	private static int lastId;

	private final int id = ++lastId;
	private String name;
	private final Build build;
	private final Rotation turn;
	private final GameType mode;
	private final ServerLevel level;
	private final BlockPos center;
	private final Map<BlockPos, BlockState> wanted = new HashMap<>();
	/** Where the heads of beds will be. They come with the other half, but only if nothing is there. */
	private final Set<BlockPos> bedHeads = new HashSet<>();
	private final AABB bounds;
	/** Together with everything that was in the way at the start. */
	private final AABB workArea;
	/** What was in the way at the start. */
	private final Set<BlockPos> obstacles;
	private final Consumer<String> report;
	/** What is still to be done, by height. */
	private final TreeMap<Integer, Set<Cell>> open = new TreeMap<>();
	private final Map<BlockPos, Cell> openAt = new HashMap<>();
	/** Those of them that can be done right now, as of the last look, by column. */
	private final Map<BlockPos, Set<Cell>> ready = new LinkedHashMap<>();
	/** The same by square of the ground, to find the nearest ones. */
	private final Long2ObjectOpenHashMap<Set<Cell>> readyAround = new Long2ObjectOpenHashMap<>();
	/** How high one can build in each square of the ground, as of the last look: not far above the lowest block that is still missing nearby. */
	private final Long2IntOpenHashMap limits = new Long2IntOpenHashMap();
	/** How many blocks are still to be done in each column, at height 0. */
	private final Map<BlockPos, Integer> columns = new HashMap<>();
	/** Who has anything left to build in its own part. */
	private final Set<UUID> withWork = new HashSet<>();
	/** Only power sources are left, and what waits for them. */
	private boolean onlyPowerLeft;
	private long scanAt;
	private int scans;
	/** Everything that was put up for a while and has to go again. */
	private final Set<BlockPos> helpers = new HashSet<>();
	/** Those of them that are scaffolding. */
	private final Set<BlockPos> scaffolding = new HashSet<>();
	/** Those of them that scaffolding stands on, because it cannot stand on slabs, stairs or leaves. They stay as long as the scaffolding. */
	private final Set<BlockPos> footings = new HashSet<>();
	/** Until when nobody should step on the scaffolding in a column, at height 0, because someone has just broken it. */
	private final Map<BlockPos, Long> comingDown = new HashMap<>();
	/** Everywhere that a bot has tried to put scaffolding. */
	private final Set<BlockPos> scaffoldingTried = new HashSet<>();
	private final Map<UUID, Worker> workers = new HashMap<>();
	/** The same by where they are, and by where they go. */
	private final Nearby<Worker> workersAt = new Nearby<>();
	private final Nearby<Worker> workersTo = new Nearby<>();
	/** The same by where they mine, or last did. */
	private final Nearby<Worker> miners = new Nearby<>();
	/** Until when any of them does. */
	private long minedUntil = -1L;
	private final Map<BlockPos, Shaft> shafts = new HashMap<>();
	/** The stairs that lead down to buried blocks: what has to go for each of them, from the top to the bottom. */
	private final Map<BlockPos, List<BlockPos>> stairs = new HashMap<>();
	/** How many blocks were taken away to get to each of these. */
	private final Map<BlockPos, Integer> covers = new HashMap<>();
	/** How often each spring was filled up. */
	private final Map<BlockPos, Integer> dams = new HashMap<>();
	private long springsAt;
	/** Somebody's fireplace next to the build, for example. */
	private final Set<BlockPos> firesBefore;
	/** What comes first because a dam in the air needs something to click on. */
	private final Set<BlockPos> underSprings = new HashSet<>();
	/** When somebody last checked whether all of them are still here. */
	private long workersCheckedAt = -1L;
	/** Who builds what is in each column, at height 0. More than one if there are more bots than columns. */
	private final Map<BlockPos, Set<UUID>> parts = new HashMap<>();
	private boolean isDivided;
	/** Who is digging a way out right now, and where. */
	private final Map<UUID, BlockPos> diggers = new HashMap<>();
	/** How often each block was broken for that. */
	private final Map<BlockPos, Integer> dug = new HashMap<>();
	private long dividedAt = Long.MIN_VALUE / 2L;
	private final boolean hasPistons;
	/** For when everything else is built, and nobody has to go in or out any more. */
	private final List<Cell> doors = new ArrayList<>();
	private int putInDirectly;
	private final List<Runnable> whenOver = new ArrayList<>();
	/** For each time that bots were sent, whether some of them are still on their way. */
	private final List<BooleanSupplier> arrivals = new ArrayList<>();
	/** The most blocks that have been right at the same time. */
	private int mostDone;
	private Stage stage;
	private int repairs;
	/** The fewest blocks that were wrong when they looked at the end. As long as there are fewer each time, they go on. */
	private int fewestWrong = Integer.MAX_VALUE;
	/** How many blocks were missing when everything on the list was last done or given up. */
	private int missingBefore = Integer.MAX_VALUE;
	private long tickedAt = -1L;
	private long progressAt;
	/** When somebody last had a block to do. */
	private long busyAt;
	/** Until when the last hole that somebody has dug stays open. Everyone may have to wait for that. */
	private long holeUntil;
	/** How long it takes a bot to look for a place to stand, on average. */
	private double nanosPerPlan;
	/** Who wants to look for one, and when they last said so. Whoever has waited longest comes first. */
	private final Map<UUID, Long> waiting = new LinkedHashMap<>();
	/** Who may do it in this tick, as long as there is time. */
	private final Set<UUID> planners = new HashSet<>();
	private boolean isAnyoneWaiting;
	private long plannedNanos;

	/**
	 * @param build turned already
	 * @param turn how much
	 * @param mode of the first bots
	 * @param center where the {@link Selection#center() center} of the build goes
	 * @param report is told once how it went
	 */
	public BuildSite(
		final String name, final Build build, final Rotation turn, final GameType mode, final ServerLevel level, final BlockPos center, final long now, final Consumer<String> report
	) {
		this.name = name;
		this.build = build;
		this.turn = turn;
		this.mode = mode;
		this.level = level;
		this.center = center;
		this.report = report;
		this.progressAt = now;
		this.limits.defaultReturnValue(Integer.MAX_VALUE);
		this.hasPistons = build.blocks().values().stream().anyMatch(block -> block.getBlock() instanceof PistonBaseBlock);
		AABB box = null;
		for (Map.Entry<BlockPos, BlockState> block : build.blocks().entrySet()) {
			BlockPos pos = center.offset(block.getKey());
			this.wanted.put(pos, block.getValue());
			if (block.getValue().getBlock() instanceof BedBlock) {
				this.bedHeads.add(pos.relative(block.getValue().getValue(BedBlock.FACING)));
			}

			if (BlockWork.isDoor(block.getValue())) {
				this.doors.add(new Cell(pos, block.getValue(), false));
			}

			box = box == null ? new AABB(pos) : box.minmax(new AABB(pos));
		}

		this.bounds = box;
		this.firesBefore = this.fires();
		this.obstacles = new HashSet<>(this.inTheWay());
		for (BlockPos pos : this.obstacles) {
			box = box.minmax(new AABB(pos));
		}

		this.workArea = box;
		if (this.obstacles.isEmpty()) {
			this.beginBuilding();
		} else {
			this.makeRoom(this.obstacles);
		}
	}

	public int id() {
		return this.id;
	}

	public String name() {
		return this.name;
	}

	/** After the saved build. */
	public void rename(final String newName) {
		this.name = newName;
	}

	public Build build() {
		return this.build;
	}

	public Rotation turn() {
		return this.turn;
	}

	/** Of the first bots. */
	public GameType mode() {
		return this.mode;
	}

	public ServerLevel level() {
		return this.level;
	}

	public BlockPos center() {
		return this.center;
	}

	/** From the first block to the last, without the air around them. */
	public AABB bounds() {
		return this.bounds;
	}

	/** Everywhere that bots may have something to do. */
	public AABB workArea() {
		return this.workArea;
	}

	/** How many blocks no bot could place or take away, once it is over. */
	public int putInDirectly() {
		return this.putInDirectly;
	}

	/** Runs this as soon as nothing is left to do. */
	public void whenOver(final Runnable action) {
		this.whenOver.add(action);
	}

	public boolean isOver() {
		return this.stage == Stage.OVER;
	}

	/** Everyone leaves, and what is built stays. */
	public void stop() {
		if (!this.isOver()) {
			this.stage = Stage.OVER;
			this.whenOver.forEach(Runnable::run);
		}
	}

	/** @param isComing whether some of the bots that were sent are still on their way */
	public void expect(final BooleanSupplier isComing) {
		this.arrivals.add(isComing);
	}

	public boolean isExpectingBuilders() {
		return this.arrivals.stream().anyMatch(BooleanSupplier::getAsBoolean);
	}

	/** How many blocks are as they should be. Never fewer than before, even if some have to be done again. */
	public int done() {
		if (this.stage == Stage.MAKING_ROOM) {
			return this.mostDone;
		}

		int left = this.stage == Stage.BUILDING ? this.open.values().stream().mapToInt(Set::size).sum() : 0;
		this.mostDone = Math.max(this.mostDone, this.wanted.size() - left - this.doors.size());
		return this.mostDone;
	}

	public boolean isClearingUp() {
		return this.stage == Stage.CLEARING_UP;
	}

	private void add(final Cell cell) {
		if (this.openAt.containsKey(cell.pos)) {
			return;
		}

		cell.order = this.order(cell);
		this.open.computeIfAbsent(cell.order, key -> new LinkedHashSet<>()).add(cell);
		this.openAt.put(cell.pos, cell);
		this.columns.merge(columnOf(cell.pos), 1, Integer::sum);
		// Look at it soon
		this.scanAt = Math.min(this.scanAt, this.tickedAt + 1L);
	}

	/**
	 * Lower layers first. Within a layer, first what others can hold on to, and water at last. When clearing up, from the top down, and scaffolding
	 * after everything else that it may be needed for. The columns on roofs come before those that lead up there. Each goes from the bottom up, because then
	 * the rest of it comes down by itself.
	 */
	private int order(final Cell cell) {
		if (cell.wanted.isAir()) {
			if (this.footings.contains(cell.pos)) {
				// Together with the column on it
				return CLEARED_LAST - COLUMN_RANGE * (cell.pos.getY() + 1) + COLUMN_RANGE / 2;
			} else if (!this.scaffolding.contains(cell.pos)) {
				return -cell.pos.getY();
			}

			BlockPos bottom = cell.pos;
			while (this.scaffolding.contains(bottom.below())) {
				bottom = bottom.below();
			}

			return CLEARED_LAST - COLUMN_RANGE * bottom.getY() + cell.pos.getY() - bottom.getY();
		}

		if (this.stage == Stage.CLEARING_UP) {
			// A way in for somebody who takes away helper blocks. It has to stay open until all of those are gone
			return 2 * CLEARED_LAST + cell.pos.getY();
		}

		if (cell.isHelper && this.dams.containsKey(cell.pos) || this.underSprings.contains(cell.pos)) {
			return -POWER_LAST - cell.pos.getY();
		}

		boolean wet = cell.wanted.getBlock() instanceof LiquidBlock;
		boolean loose = cell.wanted.getCollisionShape(this.level, cell.pos).isEmpty();
		return (this.hasPistons && BlockWork.isPowerSource(cell.wanted) ? POWER_LAST : 0) + 3 * cell.pos.getY() + (wet ? 2 : loose ? 1 : 0);
	}

	/** The height at which a column of scaffolding begins, from the order of one of its blocks. */
	private static int beginOf(final int order) {
		return CLEARED_LAST / COLUMN_RANGE - Math.floorDiv(order, COLUMN_RANGE);
	}

	private void remove(final Cell cell) {
		Set<Cell> layer = this.open.get(cell.order);
		if (layer != null && layer.remove(cell)) {
			this.openAt.remove(cell.pos);
			this.columns.computeIfPresent(columnOf(cell.pos), (column, count) -> count > 1 ? count - 1 : null);
			this.setReady(cell, false);
			if (layer.isEmpty()) {
				this.open.remove(cell.order);
			}
		}
	}

	private void setReady(final Cell cell, final boolean isReady) {
		BlockPos column = columnOf(cell.pos);
		long square = square(cell.pos.getX() >> NEARBY_BITS, cell.pos.getZ() >> NEARBY_BITS);
		if (isReady) {
			this.ready.computeIfAbsent(column, key -> new LinkedHashSet<>()).add(cell);
			this.readyAround.computeIfAbsent(square, key -> new LinkedHashSet<>()).add(cell);
		} else if (this.ready.containsKey(column)) {
			this.ready.get(column).remove(cell);
			Set<Cell> around = this.readyAround.get(square);
			if (around != null && around.remove(cell) && around.isEmpty()) {
				this.readyAround.remove(square);
			}
		}
	}

	private void clearReady() {
		this.ready.clear();
		this.readyAround.clear();
	}

	// ---- Handing out work ----

	/** The bots call this each tick, but only the first call counts. */
	public void tick(final long now) {
		if (this.tickedAt == now || this.isOver()) {
			return;
		}

		// While everyone was fighting, nothing could go on
		this.progressAt = this.tickedAt < 0L ? now : this.progressAt + now - this.tickedAt - 1L;
		this.tickedAt = now;
		this.waiting.values().removeIf(askedAt -> askedAt < now - 1L);
		// What took longer than that is made up for in the next ticks
		this.plannedNanos = Math.max(0L, this.plannedNanos - PLANNING_NANOS);
		this.isAnyoneWaiting = !this.waiting.isEmpty();
		this.planners.clear();
		this.waiting.keySet().stream().limit(SPARE_PLANNERS + (long)(SPARE_PLANNERS * PLANNING_NANOS / Math.max(1.0, this.nanosPerPlan))).forEach(this.planners::add);
		if (now - this.progressAt > this.giveUpTicks() || !this.workers.isEmpty() && now - Math.max(this.holeUntil, Math.max(this.busyAt, this.progressAt)) > NOBODY_BUSY) {
			this.open.clear();
			this.openAt.clear();
			this.columns.clear();
			this.clearReady();
		}

		if (now >= this.scanAt) {
			if (this.stage == Stage.BUILDING) {
				this.scan(now);
			} else if (this.stage == Stage.CLEARING_UP) {
				this.scanForClearing(now);
			}
		}

		if (!this.dams.isEmpty() && now >= this.springsAt && (this.stage == Stage.MAKING_ROOM || this.stage == Stage.BUILDING)) {
			this.springsAt = now + SPRING_TICKS + this.build.size().getX() * this.build.size().getY() * this.build.size().getZ() / SPRING_BLOCKS;
			this.fillSprings();
		}

		if (this.stage == Stage.MAKING_ROOM && this.openAt.size() < this.workers.size()) {
			// Not enough for everyone. The rest of it goes while the others begin to build
			this.beginBuilding();
		}

		if (this.open.isEmpty() && now - this.progressAt >= SETTLE_TICKS) {
			this.nextStage(now);
		}
	}

	private long giveUpTicks() {
		return GIVE_UP + (this.mode == GameType.SURVIVAL ? CLIMBING_TICKS * (long)this.workArea.getYsize() : 0L);
	}

	private void beginBuilding() {
		this.stage = Stage.BUILDING;
		this.undone().forEach(this::add);
		this.fillSprings();
	}

	/** They come before everything else: mining takes five times as long in water, and nobody walks into lava then. */
	private void fillSprings() {
		this.springs().stream().filter(pos -> !this.openAt.containsKey(pos) && this.dams.merge(pos, 1, Integer::sum) <= MOST_DAMS).forEach(pos -> {
			this.helpers.add(pos);
			this.add(new Cell(pos, Blocks.DIRT.defaultBlockState(), true));
			this.buildUpTo(pos);
		});
	}

	/** One over a hole has nothing next to it to click on. So what is missing below it comes first. */
	private void buildUpTo(final BlockPos spring) {
		List<BlockPos> column = new ArrayList<>();
		for (BlockPos pos = spring; !BlockWork.hasNeighbour(this.level, pos); ) {
			pos = pos.below();
			if (column.size() == LONGEST_COLUMN || !this.level.getBlockState(pos).canBeReplaced()) {
				return;
			}

			column.add(pos);
		}

		for (BlockPos pos : column) {
			BlockState block = this.wanted.get(pos);
			this.remove(this.openAt.getOrDefault(pos, new Cell(pos, Blocks.AIR.defaultBlockState(), false)));
			this.underSprings.add(pos);
			if (block == null) {
				this.helpers.add(pos);
			}

			this.add(new Cell(pos, block == null ? Blocks.DIRT.defaultBlockState() : block, block == null));
		}
	}

	/**
	 * Water and lava that nobody has saved. A helper block in each spring ends it, as players do. Not if it belongs to a lake or the sea that goes on outside of the build, because
	 * it would come back.
	 */
	private List<BlockPos> springs() {
		Selection box = this.build.at(this.level, this.center);
		List<BlockPos> found = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		for (BlockPos start : BlockPos.betweenClosed(box.low(), box.high())) {
			if (!this.isSpring(start) || seen.contains(start)) {
				continue;
			}

			boolean isInside = true;
			List<BlockPos> water = new ArrayList<>(List.of(start.immutable()));
			seen.add(water.getFirst());
			for (int i = 0; i < water.size(); i++) {
				for (Direction side : Direction.values()) {
					BlockPos next = water.get(i).relative(side);
					if (!this.isSpring(next)) {
						continue;
					} else if (!isIn(box, next)) {
						isInside = false;
					} else if (seen.add(next)) {
						water.add(next);
					}
				}
			}

			if (isInside) {
				found.addAll(water);
			}
		}

		return found;
	}

	private static boolean isIn(final Selection box, final BlockPos pos) {
		return pos.getX() >= box.low().getX() && pos.getX() <= box.high().getX() && pos.getY() >= box.low().getY() && pos.getY() <= box.high().getY()
			&& pos.getZ() >= box.low().getZ() && pos.getZ() <= box.high().getZ();
	}

	private boolean isSpring(final BlockPos pos) {
		BlockState now = this.level.getBlockState(pos);
		return now.getBlock() instanceof LiquidBlock && now.getFluidState().isSource() && !this.wanted.containsKey(pos);
	}

	/** Has all of these taken away before anything else is built. */
	private void makeRoom(final Collection<BlockPos> blocks) {
		this.stage = Stage.MAKING_ROOM;
		this.fillSprings();
		blocks.forEach(pos -> this.add(new Cell(pos, Blocks.AIR.defaultBlockState(), false)));
	}

	/** Has everything taken away that was only there for a while. */
	private void clearUp() {
		this.stage = Stage.CLEARING_UP;
		this.helpers.forEach(pos -> this.add(new Cell(pos, Blocks.AIR.defaultBlockState(), true)));
	}

	/** Everything in the box of the build that has to go. */
	private List<BlockPos> inTheWay() {
		Selection box = this.build.at(this.level, this.center);
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(box.low(), box.high())) {
			if (this.isInTheWay(pos)) {
				found.add(pos.immutable());
			}
		}

		return found;
	}

	/** Not what belongs to another block, such as the upper half of a door, nor what nobody could put back or break, such as a portal or bedrock. */
	private boolean isInTheWay(final BlockPos pos) {
		BlockState now = this.level.getBlockState(pos);
		if (BlockWork.isGone(this.level, pos) || BlockWork.comesByItself(now) || !BlockWork.canBePlaced(now) || now.getDestroySpeed(this.level, pos) < 0.0F) {
			return false;
		}

		BlockState block = this.wanted.get(pos);
		return block == null ? !this.helpers.contains(pos) : !BlockWork.isSame(now, block) && this.stepAt(pos, block).kind() == Kind.DIG;
	}

	/** The same at the end, only where nothing should be. Pistons may have pushed blocks of the build there, and those have to stay. */
	private List<BlockPos> stillInTheWay() {
		return this.inTheWay().stream().filter(pos -> !this.wanted.containsKey(pos) && (!this.hasPistons || this.obstacles.contains(pos))).toList();
	}

	/** Every block that is not as it should be, without the doors that come later. */
	private List<Cell> undone() {
		Set<BlockPos> later = this.doors.stream().map(Cell::pos).collect(Collectors.toSet());
		return this.wanted.entrySet().stream().filter(block -> !later.contains(block.getKey()) && this.stepAt(block.getKey(), block.getValue()).kind() != Kind.DONE)
			.map(block -> new Cell(block.getKey(), block.getValue(), false)).toList();
	}

	private void nextStage(final long now) {
		this.progressAt = now;
		if (this.stage == Stage.MAKING_ROOM) {
			this.beginBuilding();
			return;
		}

		this.helpers.removeIf(pos -> this.level.getBlockState(pos).canBeReplaced());
		// Some may have appeared too late for the bot to notice
		this.scaffoldingTried.stream().filter(pos -> this.level.getBlockState(pos).is(Blocks.SCAFFOLDING) && !this.isWanted(pos)).forEach(pos -> {
			this.helpers.add(pos);
			this.scaffolding.add(pos);
		});
		if (this.stage == Stage.BUILDING && !this.helpers.isEmpty()) {
			// What was given up is easier to get to while the scaffolding still stands. If trying again has not helped, it has to wait until after that
			List<Cell> missing = this.undone();
			if (!missing.isEmpty() && missing.size() < this.missingBefore) {
				this.missingBefore = missing.size();
				missing.forEach(this::add);
			} else {
				this.clearUp();
			}

			return;
		}

		// Water may have washed something away, or a block has lost its support
		List<Cell> undone = this.undone();
		List<BlockPos> inTheWay = this.stillInTheWay();
		List<BlockPos> springs = this.springs();
		int wrong = undone.size() + inTheWay.size() + springs.size() + this.helpers.size();
		if (wrong < this.fewestWrong) {
			// It is worth going on
			this.fewestWrong = wrong;
			this.repairs = 0;
			this.covers.clear();
		}

		if (wrong > 0 && this.repairs++ < REPAIRS) {
			if (!inTheWay.isEmpty()) {
				// What is undone comes after that
				this.makeRoom(inTheWay);
			} else if (undone.isEmpty() && springs.isEmpty()) {
				// Only helper blocks are left that nobody could get to
				this.clearUp();
			} else {
				this.beginBuilding();
			}

			return;
		}

		if (!this.doors.isEmpty()) {
			// Only now, because nobody gets in any more
			this.stage = Stage.BUILDING;
			this.repairs = Math.min(this.repairs, REPAIRS - 1);
			this.fewestWrong = Integer.MAX_VALUE;
			this.doors.forEach(this::add);
			this.doors.clear();
			return;
		}

		// Walled in, for example
		this.helpers.forEach(pos -> this.level.destroyBlock(pos, false));
		if (!this.scaffolding.isEmpty()) {
			this.level.getEntitiesOfClass(ItemEntity.class, this.bounds.inflate(DROPS_AROUND), drop -> drop.getItem().is(Items.SCAFFOLDING)).forEach(ItemEntity::discard);
		}

		springs.forEach(pos -> this.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL));
		if (!inTheWay.isEmpty()) {
			inTheWay.forEach(pos -> this.level.destroyBlock(pos, false));
			// Something may have hung on them
			undone = this.undone();
		}

		this.putInDirectly = undone.size() + inTheWay.size() + springs.size();
		// What holds others up comes first, and nothing may react before all of it is there
		undone.stream().sorted(Comparator.comparingInt(this::order)).forEach(cell -> BlockWork.put(this.level, cell.pos, cell.wanted));
		if (this.hasPistons) {
			this.restore();
		} else {
			undone.forEach(cell -> BlockWork.wake(this.level, cell.pos));
		}

		this.finish();
		this.stage = Stage.OVER;
		this.whenOver.forEach(Runnable::run);
		this.report.accept(this.outcome(undone, inTheWay.size() + springs.size()));
	}

	/** Pistons may have moved something while others were still building. Everything goes back to where it was saved, and nothing notices, or they would move again. */
	private void restore() {
		// The heads of pistons come last, because they would take what they belong to with them
		this.wanted.entrySet().stream().sorted(Comparator.comparing(block -> !(this.level.getBlockState(block.getKey()).getBlock() instanceof PistonBaseBlock)))
			.forEach(block -> BlockWork.restore(this.level, block.getKey(), block.getValue()));
		Selection box = this.build.at(this.level, this.center);
		Map<BlockPos, BlockState> all = this.build.complete().blocks();
		for (BlockPos pos : BlockPos.betweenClosed(box.low(), box.high())) {
			BlockState now = this.level.getBlockState(pos);
			BlockState head = all.get(pos.subtract(this.center));
			if (head != null && head.is(Blocks.PISTON_HEAD)) {
				this.level.setBlock(pos, head, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			} else if (head == null && (now.is(Blocks.PISTON_HEAD) || now.is(Blocks.MOVING_PISTON) || this.isInTheWay(pos))) {
				this.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	/** Every fire in and around the box of the build. */
	private Set<BlockPos> fires() {
		Selection box = this.build.at(this.level, this.center);
		return BlockPos.betweenClosedStream(box.low().offset(-FIRE_AROUND, -FIRE_AROUND, -FIRE_AROUND), box.high().offset(FIRE_AROUND, FIRE_AROUND, FIRE_AROUND))
			.filter(pos -> this.level.getBlockState(pos).is(BlockTags.FIRE)).map(BlockPos::immutable).collect(Collectors.toSet());
	}

	/** What no click decides, such as how a wire bends or the note of a note block. */
	private void finish() {
		// Lava may have set something on fire. From just outside, it would come back
		Selection box = this.build.at(this.level, this.center);
		this.fires().stream().filter(pos -> !this.wanted.containsKey(pos) && (isIn(box, pos) || !this.firesBefore.contains(pos))).forEach(pos -> this.level.removeBlock(pos, false));
		this.wanted.forEach((pos, block) -> {
			BlockState now = this.level.getBlockState(pos);
			BlockState exact = now.is(block.getBlock()) ? BlockWork.exactly(now, block) : now;
			if (exact != now) {
				this.level.setBlock(pos, exact, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		});
	}

	/**
	 * @param helped blocks that no bot could place
	 * @param removed how many blocks were in the way that no bot could break
	 */
	private String outcome(final List<Cell> helped, final int removed) {
		Map<String, Integer> missing = new TreeMap<>();
		this.wanted.entrySet().stream().filter(block -> !BlockWork.isSame(this.level.getBlockState(block.getKey()), block.getValue()))
			.forEach(block -> missing.merge(block.getValue().getBlock().getName().getString(), 1, Integer::sum));
		Map<String, Integer> direct = new TreeMap<>();
		helped.forEach(cell -> direct.merge(cell.wanted.getBlock().getName().getString(), 1, Integer::sum));
		int missed = missing.values().stream().mapToInt(Integer::intValue).sum();
		String text = "Finished " + this.name + ": " + (this.wanted.size() - missed) + " of " + this.wanted.size() + " blocks";
		return text + (direct.isEmpty() ? "" : ". The bots could not get to these, so they were put in directly: " + list(direct))
			+ (removed == 0 ? "" : ". Blocks in the way that the bots could not get to, so they were removed directly: " + removed) + (missing.isEmpty() ? "" : ". Missing: " + list(missing));
	}

	private static String list(final Map<String, Integer> blocks) {
		return blocks.entrySet().stream().map(block -> block.getValue() + " " + block.getKey()).collect(Collectors.joining(", "));
	}

	private Step stepAt(final BlockPos pos, final BlockState block) {
		return BlockWork.next(this.level, pos, block);
	}

	/** What the cell needs next. */
	public Step step(final Cell cell) {
		if (cell.isHelper && !cell.wanted.isAir()) {
			boolean there = !this.level.getBlockState(cell.pos).canBeReplaced();
			return there ? new Step(Kind.DONE, Items.AIR) : new Step(BlockWork.hasNeighbour(this.level, cell.pos) ? Kind.PLACE : Kind.WAIT, Items.AIR);
		}

		return this.stepAt(cell.pos, cell.wanted);
	}

	/** Call this after a click. If it has put the right block there the wrong way round, this turns it. */
	public void turn(final Cell cell) {
		BlockState now = this.level.getBlockState(cell.pos);
		if (now.is(cell.wanted.getBlock()) && this.step(cell).kind() == Kind.DIG) {
			BlockWork.put(this.level, cell.pos, cell.wanted);
			BlockWork.wake(this.level, cell.pos);
		}
	}

	/**
	 * The next block for a bot, or null if there is nothing for it to do right now.
	 *
	 * @param from what is near this comes first
	 * @param inReach whether the bot can do it from where it is. Those come before all others in the same layer
	 */
	public @Nullable Cell claim(final UUID who, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		boolean isNew = !this.workers.containsKey(who);
		Worker worker = this.workers.computeIfAbsent(who, Worker::new);
		this.workersAt.move(worker, isNew ? null : BlockPos.containing(worker.place), BlockPos.containing(from));
		worker.place = from;
		worker.seenAt = now;
		this.isDivided &= !isNew && !this.forgetWhoLeft(now);
		Cell cell;
		if (this.stage == Stage.MAKING_ROOM) {
			cell = this.claimForMakingRoom(who, from, now);
		} else if (this.stage == Stage.CLEARING_UP) {
			cell = this.chooseAnywhere(who, from, now, one -> true);
		} else {
			if ((!this.isDivided || !this.withWork.contains(who)) && now - this.dividedAt >= DIVIDE_TICKS) {
				this.divide(now);
			}

			cell = this.search(who, worker, from, now, inReach);
		}

		worker.cell = cell;
		if (cell != null) {
			worker.isLockedIn = false;
			cell.claimedAt = who.equals(cell.claimant) ? cell.claimedAt : now;
			cell.triedAt = cell.triedAt < 0L ? now : cell.triedAt;
			cell.claimant = who;
			cell.claimedUntil = now + CLAIM_TICKS;
			this.busyAt = now;
		}

		return cell;
	}

	/** Once per tick is enough. @return whether anybody has left */
	private boolean forgetWhoLeft(final long now) {
		if (this.workersCheckedAt == now) {
			return false;
		}

		this.workersCheckedAt = now;
		return this.workers.values().removeIf(worker -> {
			boolean hasLeft = now - worker.seenAt > CLAIM_TICKS;
			if (hasLeft) {
				this.workersAt.move(worker, BlockPos.containing(worker.place), null);
				this.workersTo.move(worker, worker.spot, null);
				this.miners.move(worker, worker.minesFrom, null);
			}

			return hasLeft;
		});
	}

	/** Looks for everything that can be done right now. Whatever changes in between is noticed by {@link #settle}. */
	private void scan(final long now) {
		this.scanAt = now + Math.min(MOST_SCAN_TICKS, 1 + this.openAt.size() / SCANNED_PER_TICK);
		this.limits.clear();
		this.withWork.clear();
		this.workers.forEach((who, worker) -> {
			if (worker.part.stream().anyMatch(this.columns::containsKey)) {
				this.withWork.add(who);
			}
		});
		// Without those that wait or can always be reached from one side
		Long2IntOpenHashMap lowest = new Long2IntOpenHashMap();
		lowest.defaultReturnValue(Integer.MAX_VALUE);
		this.onlyPowerLeft = true;
		boolean someWait = false;
		for (Cell cell : this.openAt.values()) {
			someWait |= cell.waits;
			if (!cell.waits && cell.order < POWER_LAST / 2) {
				this.onlyPowerLeft = false;
				if (!this.hasFreeSide(cell) && !this.isHard(cell, now)) {
					long square = square(cell.pos.getX() >> NEARBY_BITS, cell.pos.getZ() >> NEARBY_BITS);
					lowest.put(square, Math.min(lowest.get(square), cell.pos.getY()));
				}
			}
		}

		for (Long2IntMap.Entry low : lowest.long2IntEntrySet()) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					long square = square(ChunkPos.getX(low.getLongKey()) + x, ChunkPos.getZ(low.getLongKey()) + z);
					this.limits.put(square, Math.min(this.limits.get(square), low.getIntValue() + AHEAD));
				}
			}
		}

		this.clearReady();
		this.openAt.values().forEach(this::lookAt);
		if (someWait && ++this.scans % SCANS_PER_HELP == 0) {
			this.help(now);
		}
	}

	/** More than one bot has failed already, or one is taking very long. Then the others need not wait for it, because it may never work. */
	private boolean isHard(final Cell cell, final long now) {
		return cell.tries > 0 || cell.outOfReachFor.size() > 1 || cell.claimedUntil > now && now - cell.claimedAt > HOLD_UP_TICKS
			|| cell.triedAt >= 0L && now - cell.triedAt > HARD_TICKS;
	}

	/**
	 * Finds everything that can go without anybody nearby needing it any more. Helper blocks go first, from the top down. Then scaffolding, that on roofs
	 * before that which leads up there. Of each column only the lowest is broken, because the rest comes down by itself.
	 */
	private void scanForClearing(final long now) {
		this.scanAt = now + Math.min(MOST_SCAN_TICKS, 1 + this.openAt.size() / SCANNED_PER_TICK);
		List.copyOf(this.openAt.values()).stream().filter(cell -> this.step(cell).kind() == Kind.DONE).forEach(cell -> this.settle(cell, now));
		this.clearReady();
		Map<Long, TreeSet<Integer>> begins = new HashMap<>();
		boolean someHelpers = false;
		List<BlockPos> climbers = now - this.progressAt > WAY_DOWN_TICKS ? List.of() : this.level.players().stream()
			.filter(player -> this.workers.containsKey(player.getUUID()) && !this.workers.get(player.getUUID()).isLockedIn && !player.getAbilities().mayfly).map(player -> player.blockPosition()).toList();
		for (Cell cell : this.openAt.values()) {
			if (cell.outOfReachFor.size() < ENOUGH_TRIED && cell.wanted.isAir()) {
				// Otherwise what stands nearby does not help anybody to get there
				int height = this.scaffolding.contains(cell.pos) ? beginOf(cell.order) : cell.pos.getY();
				begins.computeIfAbsent(square(cell.pos.getX() >> NEARBY_BITS, cell.pos.getZ() >> NEARBY_BITS), key -> new TreeSet<>()).add(height);
			}

			someHelpers |= cell.wanted.isAir();
		}

		for (Cell cell : this.openAt.values()) {
			boolean stands = this.scaffolding.contains(cell.pos);
			Cell before = this.openAt.get(stands ? cell.pos.below() : cell.pos.above());
			boolean isNext = before == null || !before.wanted.isAir() || !this.footings.contains(cell.pos) && this.scaffolding.contains(before.pos) != stands;
			if (cell.wanted.isAir() ? isNext && !this.isNeededNearby(cell, begins) && !(stands && this.isWayDown(cell, climbers)) : !someHelpers) {
				this.setReady(cell, true);
			}
		}
	}

	/** Whether to wait for somebody who stands still near some scaffolding. Not for those who are locked in, nor if that has held everyone up for a while. */
	public boolean mayComeDown(final UUID who) {
		return this.workers.containsKey(who) && !this.workers.get(who).isLockedIn && this.tickedAt - this.progressAt <= WAY_DOWN_TICKS;
	}

	/** Whether somebody up there may have no other way down than this column. That is someone near its top. */
	private boolean isWayDown(final Cell bottom, final List<BlockPos> climbers) {
		if (!this.scaffolding.contains(bottom.pos.above(SAFE_DROP))) {
			return false;
		}

		BlockPos top = bottom.pos;
		while (this.scaffolding.contains(top)) {
			top = top.above();
		}

		int height = top.getY();
		return climbers.stream().anyMatch(feet -> feet.getY() > bottom.pos.getY() + SAFE_DROP && Math.abs(feet.getY() - height) <= SAFE_DROP && isWithin(feet, bottom.pos, WAY_DOWN_AROUND));
	}

	/**
	 * Whether scaffolding may be the way up to something else that has to go first.
	 *
	 * @param begins the heights at which that begins in each square of the ground
	 */
	private boolean isNeededNearby(final Cell cell, final Map<Long, TreeSet<Integer>> begins) {
		if (!this.scaffolding.contains(cell.pos)) {
			return false;
		}

		BlockPos top = cell.pos;
		while (this.scaffolding.contains(top.above()) && this.isOpen(top.above())) {
			top = top.above();
		}

		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				TreeSet<Integer> others = begins.get(square((cell.pos.getX() >> NEARBY_BITS) + x, (cell.pos.getZ() >> NEARBY_BITS) + z));
				// What begins only a little higher can be reached without this one
				Integer next = others == null ? null : others.higher(cell.pos.getY() + SAFE_DROP);
				if (next != null && next <= top.getY() + WAY_UP_REACH) {
					return true;
				}
			}
		}

		return false;
	}

	private static long square(final int x, final int z) {
		return ChunkPos.pack(x, z);
	}

	/** Puts it with those that are ready, if it is. */
	private void lookAt(final Cell cell) {
		if (this.stage != Stage.BUILDING || this.isTooFarAhead(cell) || this.isAboveGap(cell)) {
			return;
		}

		boolean waited = cell.waits;
		cell.waits = this.step(cell).kind() == Kind.WAIT;
		if (!cell.waits) {
			this.setReady(cell, true);
			if (waited) {
				this.keep(cell);
			}
		}
	}

	/** Whoever has just placed the block that this one was waiting for is the quickest to do it. */
	private void keep(final Cell cell) {
		for (Direction direction : Direction.values()) {
			Cell neighbour = this.openAt.get(cell.pos.relative(direction));
			Worker worker = neighbour == null || neighbour.claimedUntil <= this.tickedAt ? null : this.workers.get(neighbour.claimant);
			boolean hasOne = worker != null && worker.next != null && worker.next.keptUntil > this.tickedAt && this.openAt.get(worker.next.pos) == worker.next;
			if (worker != null && !hasOne && this.step(neighbour).kind() == Kind.DONE) {
				worker.next = cell;
				cell.keptFor = neighbour.claimant;
				cell.keptUntil = this.tickedAt + KEEP_TICKS;
				return;
			}
		}
	}

	private boolean isTooFarAhead(final Cell cell) {
		if (cell.order >= POWER_LAST / 2) {
			return !this.onlyPowerLeft;
		}

		return cell.pos.getY() > this.limits.get(square(cell.pos.getX() >> NEARBY_BITS, cell.pos.getZ() >> NEARBY_BITS));
	}

	/** What comes next after its last block, then the lowest in its own part, then the nearest anywhere. */
	private @Nullable Cell search(final UUID who, final Worker worker, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		Cell next = worker.next;
		boolean isNextReady = next != null && next.keptUntil > now && this.ready.getOrDefault(columnOf(next.pos), Set.of()).contains(next);
		if (isNextReady && this.isFor(who, next, now) && !this.isAboveGap(next) && inReach.test(next)) {
			return next;
		}

		TreeMap<Integer, List<Cell>> own = new TreeMap<>();
		for (BlockPos column : worker.part) {
			for (Cell cell : this.ready.getOrDefault(column, Set.of())) {
				if (this.isFor(who, cell, now)) {
					own.computeIfAbsent(cell.order, key -> new ArrayList<>()).add(cell);
				}
			}
		}

		for (List<Cell> layer : own.values()) {
			Cell best = this.choose(who, layer, from, now, inReach);
			if (best != null) {
				return best;
			}
		}

		// Those of its own part cannot be done right now, so it does not matter that they are among them
		return this.chooseAnywhere(who, from, now, inReach);
	}


	/** Whether nobody else does it, or is about to, and this bot has not failed to get there. */
	private boolean isFor(final UUID who, final Cell cell, final long now) {
		boolean taken = cell.claimedUntil > now && !who.equals(cell.claimant) || cell.keptUntil > now && !who.equals(cell.keptFor);
		return !taken && cell.notBefore <= now && !cell.outOfReachFor.contains(who) && !cell.leftBy.contains(who)
			&& (cell.wanted.isAir() || !this.isHeldOpen(cell) && !this.isInMinersWay(cell.pos, who));
	}

	/** Whether somebody still needs the hole here to get to something behind it. */
	private boolean isHeldOpen(final Cell cell) {
		Shaft shaft = this.shafts.isEmpty() ? null : this.shafts.get(cell.pos);
		return shaft != null && this.tickedAt < shaft.until && shaft.behind.stream().map(this.openAt::get).anyMatch(other -> other != null && !other.waits);
	}

	/**
	 * A bot is about to mine a block, or does it already. Call this in every tick.
	 *
	 * @param feet where it stands then
	 * @param eye where its eyes are then
	 */
	public void mines(final UUID who, final BlockPos feet, final Vec3 eye, final BlockPos block) {
		Worker worker = this.workers.get(who);
		if (worker != null) {
			this.miners.move(worker, worker.minesFrom, feet);
			worker.minesFrom = feet.immutable();
			worker.minesWithEyeAt = eye;
			worker.mined = block;
			worker.minesUntil = this.tickedAt + MINING_TICKS;
			this.minedUntil = worker.minesUntil;
		}
	}

	/** Whether a block there would keep somebody else from mining. It can wait until that one has finished. */
	public boolean isInMinersWay(final BlockPos pos, final UUID who) {
		return this.tickedAt <= this.minedUntil
			&& this.miners.isAny(pos, MINING_REACH, miner -> miner.minesUntil >= this.tickedAt && !miner.who.equals(who) && miner.needsFree(pos));
	}

	/** Whether something just below still has to be built. It could not be reached any more with this on top. */
	private boolean isAboveGap(final Cell cell) {
		if (cell.wanted.isAir()) {
			return false;
		}

		for (BlockPos pos : BlockPos.betweenClosed(cell.pos.offset(-1, -1, -1), cell.pos.offset(1, -1, 1))) {
			Cell below = this.openAt.get(pos);
			boolean blocks = below != null && !below.isHelper && !below.waits && (below.order < POWER_LAST / 2 || below.isUncovered)
				&& (below.triedAt < 0L || this.tickedAt - below.triedAt <= HARD_TICKS || below.wanted.isAir() && below.claimedUntil > this.tickedAt);
			if (blocks && (pos.equals(cell.pos.below()) || !this.hasFreeSide(below))) {
				return true;
			}
		}

		return false;
	}

	/** Whether one side of it stays open to the outside, such as that of an outer wall. Then it can always be reached from there. */
	private boolean hasFreeSide(final Cell cell) {
		if (cell.hasFreeSide == null) {
			cell.hasFreeSide = Direction.Plane.HORIZONTAL.stream().anyMatch(side -> {
				BlockPos beside = cell.pos.relative(side);
				return this.level.getBlockState(beside).canBeReplaced() && (this.isWayOut(beside, side) || this.isWayOut(beside, Direction.UP));
			});
		}

		return cell.hasFreeSide;
	}

	/** Whether nothing of the build is, or will be, from there on in this direction. */
	private boolean isWayOut(final BlockPos from, final Direction direction) {
		for (BlockPos pos = from; this.bounds.contains(Vec3.atCenterOf(pos)); pos = pos.relative(direction)) {
			if (this.isWanted(pos)) {
				return false;
			}
		}

		return true;
	}

	/** The nearest ones of all that were added. Sorting everything would take long. */
	private static final class Closest {
		private final Vec3 from;
		/** The furthest of them first. */
		private final PriorityQueue<Cell> cells = new PriorityQueue<>(Comparator.comparingDouble(cell -> -cell.distance));

		private Closest(final Vec3 from) {
			this.from = from;
		}

		/** Whether something so far away, squared, would be one of them. */
		private boolean isCloseEnough(final double distance) {
			return this.cells.size() < CHOICES || distance < this.cells.peek().distance;
		}

		private void add(final Cell cell) {
			double distance = Vec3.atCenterOf(cell.pos).distanceToSqr(this.from);
			if (this.isCloseEnough(distance)) {
				cell.distance = distance;
				this.cells.add(cell);
				if (this.cells.size() > CHOICES) {
					this.cells.poll();
				}
			}
		}
	}

	private record Square(double distance, Set<Cell> cells) {
	}

	private @Nullable Cell choose(final UUID who, final List<Cell> cells, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		Closest closest = new Closest(from);
		cells.forEach(closest::add);
		return this.choose(who, closest, now, inReach);
	}

	/** From everything that is ready. The nearest squares of the ground come first, and those that are too far away are left out. */
	private @Nullable Cell chooseAnywhere(final UUID who, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		List<Square> squares = new ArrayList<>(this.readyAround.size());
		for (Long2ObjectMap.Entry<Set<Cell>> square : this.readyAround.long2ObjectEntrySet()) {
			double x = distanceTo(ChunkPos.getX(square.getLongKey()), from.x);
			double z = distanceTo(ChunkPos.getZ(square.getLongKey()), from.z);
			squares.add(new Square(x * x + z * z, square.getValue()));
		}

		squares.sort(Comparator.comparingDouble(Square::distance));
		Closest closest = new Closest(from);
		for (Square square : squares) {
			if (!closest.isCloseEnough(square.distance)) {
				break;
			}

			for (Cell cell : square.cells) {
				if (this.isFor(who, cell, now)) {
					closest.add(cell);
				}
			}
		}

		return this.choose(who, closest, now, inReach);
	}

	/** Along one axis, to the middle of the nearest block of a square. */
	private static double distanceTo(final int square, final double from) {
		double first = (square << NEARBY_BITS) + 0.5;
		double last = first + (1 << NEARBY_BITS) - 1.0;
		return Math.max(0.0, Math.max(first - from, from - last));
	}

	/** One that is in reach, or else the nearest. */
	private @Nullable Cell choose(final UUID who, final Closest closest, final long now, final Predicate<Cell> inReach) {
		Vec3 from = closest.from;
		List<Cell> nearby = new ArrayList<>(closest.cells);
		nearby.forEach(cell -> cell.distance += this.isCrowded(who, cell.pos) ? CROWD : 0.0);
		nearby.sort(Comparator.comparingDouble(cell -> cell.distance));
		Cell nearest = null;
		int checks = 0;
		for (Cell cell : nearby) {
			Step step = this.step(cell);
			cell.waits = step.kind() == Kind.WAIT;
			if (step.kind() == Kind.DONE) {
				this.settle(cell, now);
			} else if (cell.waits || this.isAboveGap(cell)) {
				this.setReady(cell, false);
			} else if (this.isSomebodyThere(who, cell, from)) {
				continue;
			} else if (inReach.test(cell)) {
				return cell;
			} else {
				nearest = nearest == null ? cell : nearest;
				if (++checks >= REACH_CHECKS) {
					break;
				}
			}
		}

		return nearest;
	}

	/** Whether somebody else goes, or is, so close to this place that they would push each other. */
	private boolean isCrowded(final UUID who, final BlockPos pos) {
		return this.workersTo.isAny(pos, TOO_CLOSE, other -> other.spot.distManhattan(pos) <= TOO_CLOSE && !other.who.equals(who));
	}

	/** Whether it is not in its own part, and somebody else is much closer. That one is quicker. */
	private boolean isSomebodyThere(final UUID who, final Cell cell, final Vec3 from) {
		Vec3 pos = Vec3.atCenterOf(cell.pos);
		// Helper blocks go one after the other, so whoever has taken away the last one is still there
		boolean matters = !cell.wanted.isAir() || cell.isHelper && !this.scaffolding.contains(cell.pos);
		return matters && !this.isPartOf(who, cell) && from.distanceTo(pos) > NEXT_TO && this.workersAt.isAny(
			cell.pos, Mth.ceil(NEXT_TO), other -> other.place.distanceTo(pos) < NEXT_TO && !other.who.equals(who) && !cell.outOfReachFor.contains(other.who)
		);
	}

	/** From the top to the bottom, all of them together. */
	private @Nullable Cell claimForMakingRoom(final UUID who, final Vec3 from, final long now) {
		for (Set<Cell> layer : List.copyOf(this.open.values())) {
			Cell best = this.choose(who, layer.stream().filter(cell -> this.isFor(who, cell, now)).toList(), from, now, cell -> true);
			if (best != null) {
				return best;
			}
		}

		return null;
	}

	/** @return false if someone else has taken it over */
	public boolean renew(final Cell cell, final UUID who, final long now) {
		if (!who.equals(cell.claimant) || this.openAt.get(cell.pos) != cell) {
			return false;
		}

		cell.claimedUntil = now + CLAIM_TICKS;
		this.busyAt = now;
		if (this.workers.containsKey(who)) {
			this.workers.get(who).seenAt = now;
		}

		return true;
	}

	// ---- Dividing the work ----

	private static BlockPos columnOf(final BlockPos pos) {
		return pos.atY(0);
	}

	private boolean isPartOf(final UUID who, final Cell cell) {
		return this.parts.getOrDefault(columnOf(cell.pos), Set.of()).contains(who);
	}

	/** Gives each bot a part of the ground, and everything that is left to build above it. */
	private void divide(final long now) {
		this.isDivided = true;
		this.dividedAt = now;
		this.parts.clear();
		this.workers.values().forEach(worker -> worker.part.clear());
		this.divide(new ArrayList<>(this.columns.keySet()), this.columns, new ArrayList<>(this.workers.keySet()));
		this.withWork.clear();
		this.parts.values().forEach(this.withWork::addAll);
	}

	/** Cuts it in two across the longer side, again and again. Whoever is on one side already stays there. */
	private void divide(final List<BlockPos> ground, final Map<BlockPos, Integer> blocks, final List<UUID> crew) {
		if (crew.size() <= 1 || ground.size() <= 1) {
			ground.forEach(column -> this.parts.computeIfAbsent(column, key -> new HashSet<>()).addAll(crew));
			crew.forEach(who -> this.workers.get(who).part.addAll(ground));
			return;
		}

		Direction.Axis axis = width(ground, Direction.Axis.X) >= width(ground, Direction.Axis.Z) ? Direction.Axis.X : Direction.Axis.Z;
		Direction.Axis other = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		ground.sort(Comparator.<BlockPos>comparingInt(column -> column.get(axis)).thenComparingInt(column -> column.get(other)));
		crew.sort(Comparator.comparingDouble(who -> this.workers.get(who).place.get(axis)));
		int half = crew.size() / 2;
		double share = ground.stream().mapToInt(blocks::get).sum() * (double)half / crew.size();
		int cut = 1;
		for (double sum = blocks.get(ground.getFirst()); cut < ground.size() - 1 && sum + blocks.get(ground.get(cut)) / 2.0 <= share; cut++) {
			sum += blocks.get(ground.get(cut));
		}

		this.divide(new ArrayList<>(ground.subList(0, cut)), blocks, new ArrayList<>(crew.subList(0, half)));
		this.divide(new ArrayList<>(ground.subList(cut, ground.size())), blocks, new ArrayList<>(crew.subList(half, crew.size())));
	}

	private static int width(final List<BlockPos> ground, final Direction.Axis axis) {
		IntSummaryStatistics range = ground.stream().mapToInt(column -> column.get(axis)).summaryStatistics();
		return range.getMax() - range.getMin();
	}

	/** Tells the others where a bot is going to be, or null if it goes nowhere. */
	public void goTo(final UUID who, final @Nullable BlockPos spot) {
		Worker worker = this.workers.get(who);
		if (worker != null) {
			this.workersTo.move(worker, worker.spot, spot);
			worker.spot = spot;
		}
	}

	/**
	 * What other bots in some area are about to do.
	 *
	 * @param spots where they are, or will be
	 * @param blocks where they are about to put a block
	 */
	public record Others(List<BlockPos> spots, List<BlockPos> blocks) {
		/** Whether one of them is so close to this place that they would push each other. */
		public boolean isCrowded(final BlockPos feet) {
			for (BlockPos spot : this.spots) {
				if (spot.distManhattan(feet) <= TOO_CLOSE) {
					return true;
				}
			}

			return false;
		}

		/** Whether a bot with its feet there would be where another one puts its block. */
		public boolean isTaken(final BlockPos feet) {
			return this.blocks.contains(feet) || this.blocks.contains(feet.above());
		}
	}

	/** @param reach how many blocks from there, along both sides of the ground */
	public Others othersNear(final UUID who, final BlockPos center, final int reach) {
		Others others = new Others(new ArrayList<>(), new ArrayList<>());
		this.workers.forEach((other, worker) -> {
			if (!other.equals(who) && worker.spot != null && isWithin(worker.spot, center, reach)) {
				others.spots.add(worker.spot);
			}

			if (!other.equals(who) && worker.cell != null && isWithin(worker.cell.pos, center, reach)) {
				others.blocks.add(worker.cell.pos);
			}
		});
		return others;
	}

	private static boolean isWithin(final BlockPos pos, final BlockPos center, final int reach) {
		return Math.abs(pos.getX() - center.getX()) <= reach && Math.abs(pos.getZ() - center.getZ()) <= reach;
	}

	/** Whether a block still has to be placed or broken here. */
	public boolean isOpen(final BlockPos pos) {
		return this.openAt.containsKey(pos);
	}

	/** Whether the bot may look for a place to stand in this tick. */
	public boolean mayPlan(final UUID who) {
		if (this.plannedNanos < PLANNING_NANOS && (!this.isAnyoneWaiting || this.planners.contains(who))) {
			this.waiting.remove(who);
			return true;
		}

		this.waiting.put(who, this.tickedAt);
		return false;
	}

	/** @param nanos how long a bot has been looking for a place to stand */
	public void hasPlanned(final long nanos) {
		this.plannedNanos += nanos;
		this.nanosPerPlan += (nanos - this.nanosPerPlan) / PLANS_COUNTED;
	}

	/** Something takes a while, such as breaking a hard block, but it goes on. */
	public void keepGoing(final long now) {
		this.progressAt = now;
	}

	/** Somebody has something to do that is not a block. */
	public void keepBusy(final long now) {
		this.busyAt = now;
	}

	public void settle(final Cell cell, final long now) {
		for (Direction direction : Direction.values()) {
			// Before anyone else sees them
			Cell neighbour = this.openAt.get(cell.pos.relative(direction));
			if (neighbour != null) {
				this.lookAt(neighbour);
			}
		}

		this.remove(cell);
		this.progressAt = now;
		if (cell.isHelper && cell.wanted.isAir()) {
			this.helpers.remove(cell.pos);
			if (this.scaffolding.contains(cell.pos)) {
				this.comingDown.put(columnOf(cell.pos), now + COMING_DOWN_TICKS);
			}
		} else if (cell.wanted.isAir()) {
			// Taken away to get to a block behind it
			this.reopen(cell.pos);
		}

		Shaft shaft = cell.wanted.isAir() ? this.shafts.get(cell.pos) : null;
		if (shaft != null) {
			List.copyOf(shaft.behind).stream().filter(this.stairs::containsKey).forEach(this::digStairs);
		}

		// Whatever did not work next to it may be possible now
		for (Direction direction : Direction.values()) {
			Cell neighbour = this.openAt.get(cell.pos.relative(direction));
			if (neighbour != null) {
				neighbour.tries = 0;
				neighbour.notBefore = 0L;
				neighbour.outOfReachFor.clear();
				this.lookAt(neighbour);
			}
		}

		for (BlockPos pos : BlockPos.betweenClosed(cell.pos.offset(-1, 1, -1), cell.pos.offset(1, 1, 1))) {
			Cell above = this.openAt.get(pos);
			if (above != null) {
				this.lookAt(above);
			}
		}
	}

	/** A bot may break this to get through, because it will be put back. Not what does something, such as a chest or a piston, nor what others climb on. */
	public boolean canDig(final BlockPos pos) {
		return this.dug.getOrDefault(pos, 0) < MOST_DUG && this.mayGoForAWhile(pos);
	}

	private boolean mayGoForAWhile(final BlockPos pos) {
		BlockState block = this.level.getBlockState(pos);
		return (this.wanted.containsKey(pos) || this.helpers.contains(pos)) && block.getDestroySpeed(this.level, pos) >= 0.0F && !BlockWork.reactsToClick(this.level, pos)
			&& !(block.getBlock() instanceof PistonBaseBlock) && !BlockWork.comesByItself(block) && !BlockWork.isPowerSource(block)
			&& !this.scaffolding.contains(pos) && !this.scaffolding.contains(pos.above());
	}

	/** A bot with nothing to do has looked for a way out. If there is none, no scaffolding has to stay for it. */
	public void isLockedIn(final UUID who, final boolean isLockedIn) {
		if (this.workers.containsKey(who)) {
			this.workers.get(who).isLockedIn = isLockedIn;
		}
	}

	/**
	 * A bot that is locked in need not dig if someone else has nothing to do.
	 *
	 * @return false if everyone is busy, or locked in, too
	 */
	public boolean leaveToOthers(final Cell cell, final UUID who) {
		this.isLockedIn(who, true);
		boolean isAnyoneFree = this.workers.entrySet().stream()
			.anyMatch(other -> !other.getKey().equals(who) && other.getValue().cell == null && !other.getValue().isLockedIn && !cell.outOfReachFor.contains(other.getKey()));
		if (isAnyoneFree) {
			cell.leftBy.add(who);
			cell.claimant = null;
			cell.claimedUntil = 0L;
		}

		return isAnyoneFree;
	}

	/** @param place where a bot is while it digs, or null once it has stopped */
	public void digsAt(final UUID who, final @Nullable BlockPos place) {
		if (place == null) {
			this.diggers.remove(who);
		} else {
			this.diggers.put(who, place);
		}
	}

	/** Whether somebody digs at one of these places. */
	public boolean isDigging(final Predicate<BlockPos> places) {
		return this.diggers.values().stream().anyMatch(places);
	}

	/** Whether several bots have found no way to do it. */
	public boolean hasFailed(final Cell cell) {
		return cell.tries > 0;
	}

	/** Nobody else does this one until then. */
	public void reserve(final Cell cell, final UUID who, final long until) {
		cell.keptFor = who;
		cell.keptUntil = until;
	}

	/** A bot has broken this to get through. */
	public void reopen(final BlockPos pos, final long now) {
		this.dug.merge(pos.immutable(), 1, Integer::sum);
		this.holeUntil = now + HOLE_TICKS;
		// That one was not given up
		this.missingBefore = Integer.MAX_VALUE;
		this.reopen(pos);
		if (this.openAt.containsKey(pos)) {
			this.openAt.get(pos).notBefore = now + HOLE_TICKS;
			// The others can go on above it at once
			this.openAt.get(pos).triedAt = now - HARD_TICKS - 1L;
		}
	}

	/** It was taken away only for a while. */
	private void reopen(final BlockPos pos) {
		if (this.stage == Stage.MAKING_ROOM || !this.wanted.containsKey(pos)) {
			// Everything that is missing comes after that anyway
			return;
		}

		this.add(new Cell(pos.immutable(), this.wanted.get(pos), false));
	}

	/** Somebody is standing there. That is nobody's fault, so it can be tried again and again. */
	public void release(final Cell cell, final long now) {
		cell.claimant = null;
		cell.claimedUntil = 0L;
		cell.notBefore = now + RETRY_TICKS;
	}

	/** It did not work. Someone tries again later, but not forever. */
	public void postpone(final Cell cell, final long now) {
		cell.claimant = null;
		cell.claimedUntil = 0L;
		cell.notBefore = now + RETRY_TICKS * ++cell.tries;
		if (cell.tries >= TRIES) {
			this.remove(cell);
		}
	}

	/** The others are in the way right now. That says nothing about whether it works. */
	public void waitForRoom(final Cell cell, final long now) {
		cell.claimant = null;
		cell.claimedUntil = 0L;
		cell.notBefore = now + RETRY_TICKS;
	}

	/** There is nowhere to click from. If enough bots say so, helper blocks may change it. */
	public void unreachable(final Cell cell, final UUID who, final long now) {
		cell.outOfReachFor.add(who);
		cell.leftBy.clear();
		if (cell.outOfReachFor.size() < ENOUGH_TRIED && !cell.outOfReachFor.containsAll(this.workers.keySet())) {
			cell.claimant = null;
			cell.claimedUntil = 0L;
			return;
		}

		cell.outOfReachFor.clear();
		if (this.stage != Stage.CLEARING_UP && this.uncover(cell)) {
			cell.claimant = null;
			cell.claimedUntil = 0L;
			return;
		}

		this.postpone(cell, now);
		if (cell.tries > 1 && !cell.isHelper && !cell.wanted.isAir() && this.openAt.get(cell.pos) == cell) {
			this.addHelpers(List.of(cell));
		}
	}

	/**
	 * The same if there would be a place, but no way to it. Everyone who is where the bot could go would find that out, too.
	 *
	 * @param isInReach whether the bot can walk to a place
	 */
	public void noWayTo(final Cell cell, final UUID who, final Predicate<BlockPos> isInReach, final long now) {
		cell.outOfReachFor.addAll(this.whoIsIn(isInReach));
		this.unreachable(cell, who, now);
		if (cell.notBefore > now) {
			cell.notBefore = now + NO_WAY_TICKS;
		}
	}

	/**
	 * A bot has found no way to a cell, but scaffolding could lead there if it had something to stand on. That comes first then.
	 *
	 * @param pos where to put a block for that
	 * @return false if that has been tried
	 */
	public boolean addFooting(final Cell cell, final BlockPos pos, final long now) {
		if (cell.footing == null) {
			cell.footing = pos.immutable();
			this.footings.add(cell.footing);
			this.helpers.add(cell.footing);
			this.add(new Cell(cell.footing, Blocks.DIRT.defaultBlockState(), true));
		} else if (!this.openAt.containsKey(cell.footing)) {
			return false;
		}

		this.release(cell, now);
		cell.notBefore = now + NO_WAY_TICKS;
		return true;
	}

	/** Everyone who is at one of these places. */
	private Set<UUID> whoIsIn(final Predicate<BlockPos> places) {
		return this.workers.entrySet().stream().filter(worker -> {
			BlockPos feet = BlockPos.containing(worker.getValue().place).below();
			return places.test(feet) || places.test(feet.below());
		}).map(Map.Entry::getKey).collect(Collectors.toSet());
	}

	/**
	 * While clearing up, a bot has found no way to a block, such as one in an attic that is closed by now. If nobody can get there, it goes at the very end.
	 *
	 * @param isInRoom whether one can walk to a place from there
	 * @param isInReach whether the bot can walk to a place. Whoever is there cannot get to the block either
	 */
	public void giveUpRoom(final Cell cell, final UUID who, final Predicate<BlockPos> isInRoom, final Predicate<BlockPos> isInReach) {
		Set<UUID> outside = this.whoIsIn(isInReach);
		outside.add(who);
		cell.claimant = null;
		cell.claimedUntil = 0L;
		for (Cell other : List.copyOf(this.openAt.values())) {
			// Scaffolding may lean against that room, but stand where one can get to it
			if (other == cell || isAtOrBeside(other.pos, isInRoom) && !isAtOrBeside(this.bottomOf(other.pos), isInReach)) {
				other.outOfReachFor.addAll(outside);
				if (other.outOfReachFor.containsAll(this.workers.keySet())) {
					this.remove(other);
				}
			}
		}
	}

	private static boolean isAtOrBeside(final BlockPos pos, final Predicate<BlockPos> places) {
		return places.test(pos) || Arrays.stream(Direction.values()).anyMatch(side -> places.test(pos.relative(side)));
	}

	/** Where the scaffolding that this belongs to begins. The place itself if it is something else. */
	private BlockPos bottomOf(final BlockPos pos) {
		BlockPos bottom = pos;
		while (this.scaffolding.contains(bottom) && this.scaffolding.contains(bottom.below()) && this.isOpen(bottom.below())) {
			bottom = bottom.below();
		}

		return bottom;
	}

	/** One place on the way from a buried block to the open. */
	private record Dug(BlockPos pos, @Nullable Dug before, double cost) {
	}

	/**
	 * If a block is buried, those that cover it have to go for a while, one after the other and the outermost first. All of them are put back once it is done.
	 *
	 * @return false if nothing covers it, or if what does must not be broken
	 */
	private boolean uncover(final Cell cell) {
		if (this.covers.getOrDefault(cell.pos, 0) >= MOST_COVERS) {
			return false;
		}

		List<BlockPos> covering = this.covering(cell.pos);
		if (covering.isEmpty()) {
			return false;
		}

		cell.isUncovered = true;
		cell.notBefore = this.tickedAt + RETRY_TICKS;
		this.covers.merge(cell.pos, 1, Integer::sum);
		List<BlockPos> down = covering.getLast().getY() > cell.pos.getY() ? this.stairsTo(cell.pos) : List.of();
		if (down.isEmpty()) {
			this.openShaft(covering.getLast(), covering.subList(0, covering.size() - 1), cell.pos);
		} else {
			// A hole straight down would be a trap
			this.stairs.put(cell.pos, down);
			this.digStairs(cell.pos);
		}

		return true;
	}

	/** @param others what is between that and the buried block, and has to go after it */
	private void openShaft(final BlockPos pos, final List<BlockPos> others, final BlockPos buried) {
		Set<BlockPos> behind = new HashSet<>(others);
		behind.add(buried);
		this.shafts.merge(pos, new Shaft(behind, this.tickedAt + SHAFT_TICKS), (before, now) -> {
			now.behind.addAll(before.behind);
			return now;
		});
		// If it is there already, it goes anyway
		this.add(new Cell(pos, Blocks.AIR.defaultBlockState(), false));
	}

	/** Goes on with the stairs to a buried block. What is not in the open yet has to wait, because nobody could get to it. */
	private void digStairs(final BlockPos buried) {
		List<BlockPos> left = this.stairs.getOrDefault(buried, List.of()).stream().filter(pos -> !this.isFree(pos)).toList();
		Cell cell = this.openAt.get(buried);
		if (left.isEmpty() || cell == null) {
			this.stairs.remove(buried);
			if (cell != null) {
				cell.notBefore = 0L;
				cell.outOfReachFor.clear();
			}

			return;
		}

		cell.notBefore = this.tickedAt + GIVE_UP;
		for (BlockPos pos : left) {
			if (this.isFree(pos.above()) || Direction.Plane.HORIZONTAL.stream().anyMatch(side -> this.isFree(pos.relative(side)))) {
				this.openShaft(pos, List.of(), buried);
			}
		}
	}

	/**
	 * What has to go for stairs down to a place beside a buried block, and right above it. They lead away from it in the direction that takes the least work.
	 *
	 * @return from the top to the bottom, or nothing if there is something in every direction that must not be broken
	 */
	private List<BlockPos> stairsTo(final BlockPos buried) {
		List<BlockPos> best = List.of();
		double least = Double.POSITIVE_INFINITY;
		Set<BlockPos> pockets = new HashSet<>();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			List<BlockPos> digs = new ArrayList<>();
			double cost = this.digInto(digs, buried.above());
			boolean isOut = false;
			for (int step = 0; step < DEEPEST_STAIRS && !isOut && cost < least; step++) {
				BlockPos feet = buried.relative(side, step + 1).above(step + 1);
				isOut = this.isFree(feet) && this.isFree(feet.above()) && this.isInTheOpen(feet, pockets);
				int free = 0;
				for (BlockPos pos = feet; !isOut && free < STAIRS_HEIGHT && cost < least; pos = pos.above()) {
					free = this.isFree(pos) ? free + 1 : 0;
					cost += this.digInto(digs, pos);
				}
			}

			if (isOut && cost < least) {
				least = cost;
				digs.sort(Comparator.comparingInt(pos -> -pos.getY()));
				best = digs;
			}
		}

		return best;
	}

	/** @return what it costs to have this place free */
	private double digInto(final List<BlockPos> digs, final BlockPos pos) {
		if (this.isFree(pos)) {
			return 0.0;
		}

		digs.add(pos);
		Cell known = this.openAt.get(pos);
		return known != null && known.wanted.isAir() ? 1.0 : this.mayGoForAWhile(pos) ? COVER_COST + HARD_COVER_COST * this.level.getBlockState(pos).getDestroySpeed(this.level, pos) : Double.POSITIVE_INFINITY;
	}
	/** The fewest blocks between this one and the next place with room to stand, from the inside to the outside. Empty if there are none, or if there is no way. */
	private List<BlockPos> covering(final BlockPos start) {
		PriorityQueue<Dug> next = new PriorityQueue<>(Comparator.comparingDouble(Dug::cost));
		Set<BlockPos> seen = new HashSet<>();
		Set<BlockPos> pockets = new HashSet<>();
		next.add(new Dug(start, null, 0.0));
		while (!next.isEmpty() && seen.size() < SHAFT_CELLS) {
			Dug here = next.poll();
			if (!seen.add(here.pos)) {
				continue;
			}

			if (here.before != null && this.isFree(here.pos) && (this.isFree(here.pos.above()) || this.isFree(here.pos.below())) && this.isInTheOpen(here.pos, pockets)) {
				List<BlockPos> covering = new ArrayList<>();
				for (Dug step = here; step.before != null; step = step.before) {
					if (!this.isFree(step.pos)) {
						covering.addFirst(step.pos);
					}
				}

				return covering;
			}

			for (Direction side : Direction.values()) {
				BlockPos pos = here.pos.relative(side);
				Cell known = this.openAt.get(pos);
				double cost = this.isFree(pos) || known != null && known.wanted.isAir() ? 1.0
					: this.mayGoForAWhile(pos) ? COVER_COST + HARD_COVER_COST * this.level.getBlockState(pos).getDestroySpeed(this.level, pos) : Double.POSITIVE_INFINITY;
				if (cost < Double.POSITIVE_INFINITY && !seen.contains(pos)) {
					next.add(new Dug(pos, here, here.cost + cost));
				}
			}
		}

		return List.of();
	}

	private boolean isFree(final BlockPos pos) {
		return this.level.getBlockState(pos).canBeReplaced();
	}

	/**
	 * Whether free places go on from here. A few blocks that are missing in the middle of the ground have room for somebody, but nobody gets in.
	 *
	 * @param pockets every place that was found to be closed
	 */
	private boolean isInTheOpen(final BlockPos start, final Set<BlockPos> pockets) {
		if (pockets.contains(start)) {
			return false;
		}

		Set<BlockPos> seen = new HashSet<>(Set.of(start));
		Deque<BlockPos> next = new ArrayDeque<>(seen);
		while (!next.isEmpty()) {
			BlockPos pos = next.remove();
			for (Direction side : Direction.values()) {
				BlockPos beside = pos.relative(side);
				if (this.isFree(beside) && seen.add(beside)) {
					next.add(beside);
				}
			}

			if (seen.size() > LARGEST_POCKET) {
				return true;
			}
		}

		pockets.addAll(seen);
		return false;
	}

	// ---- Helper blocks ----

	/** A bot is about to put scaffolding here. It may not work. */
	public void tryScaffolding(final BlockPos pos) {
		this.scaffoldingTried.add(pos.immutable());
	}

	/** A bot has put scaffolding here. */
	public void addScaffolding(final BlockPos pos) {
		this.helpers.add(pos.immutable());
		this.scaffolding.add(pos.immutable());
		if (this.stage == Stage.CLEARING_UP) {
			this.add(new Cell(pos.immutable(), Blocks.AIR.defaultBlockState(), true));
		}
	}

	/** Whether the scaffolding above or below this place may be gone in a moment. */
	public boolean isComingDown(final BlockPos pos) {
		return this.comingDown.getOrDefault(columnOf(pos), 0L) > this.tickedAt;
	}

	public boolean isScaffolding(final BlockPos pos) {
		return this.scaffolding.contains(pos);
	}

	/** Whether this is a helper block that goes before the scaffolding does, so that none can stand on it. */
	public boolean isShortLived(final BlockPos pos) {
		return this.helpers.contains(pos) && !this.footings.contains(pos);
	}

	/** Whether something should be here in the end. */
	public boolean isWanted(final BlockPos pos) {
		return this.wanted.containsKey(pos) || this.bedHeads.contains(pos);
	}

	/** Everything that hangs in the air, with nothing next to it that could be done first, gets something to hold on to. */
	private void help(final long now) {
		Set<Cell> seen = new HashSet<>();
		for (Cell start : List.copyOf(this.openAt.values())) {
			if (seen.contains(start) || start.wanted.isAir() || !start.waits) {
				continue;
			}

			List<Cell> group = this.hangingWith(start, seen, now);
			if (!group.isEmpty() && !this.isSoonCloser(group)) {
				if (!this.addHelpers(group) && this.openAt.values().stream().noneMatch(cell -> cell.claimedUntil > now && isWithin(cell.pos, start.pos, HELPED_AROUND))) {
					// Nothing helps, and nobody nearby builds anything that could
					group.forEach(this::remove);
				}
			}
		}
	}

	/** Whether it will take fewer helper blocks once what can be built around it is there, such as the walls below a roof. */
	private boolean isSoonCloser(final List<Cell> group) {
		int now = LONGEST_COLUMN + 1;
		int soon = now;
		for (Cell cell : group) {
			for (Direction side : HELP_FROM) {
				int shortNow = this.column(cell.pos.relative(side), false).size();
				int shortSoon = this.column(cell.pos.relative(side), true).size();
				now = shortNow == 0 ? now : Math.min(now, shortNow);
				soon = shortSoon == 0 ? soon : Math.min(soon, shortSoon);
			}
		}

		return soon < now;
	}

	/** Whether something is going to be built next to this place that nothing keeps from being done. */
	private boolean isSoonBeside(final BlockPos pos) {
		for (Direction side : Direction.values()) {
			Cell cell = this.openAt.get(pos.relative(side));
			if (cell != null && !cell.isHelper && !cell.waits && !cell.wanted.isAir() && cell.order < POWER_LAST / 2 && !this.isHard(cell, this.tickedAt)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * Everything still to be done that is connected with this, or nothing if some of it does not have to wait. Then the rest can go on from there.
	 *
	 * @param seen everything that was looked at for others
	 */
	private List<Cell> hangingWith(final Cell start, final Set<Cell> seen, final long now) {
		Set<Cell> group = new LinkedHashSet<>(List.of(start));
		Deque<Cell> next = new ArrayDeque<>(group);
		while (!next.isEmpty()) {
			Cell cell = next.remove();
			// If another search has been here, it stopped before it had seen all of it
			if (!seen.add(cell) || cell.claimedUntil > now || this.step(cell).kind() != Kind.WAIT) {
				return List.of();
			}

			for (Direction direction : Direction.values()) {
				Cell neighbour = this.openAt.get(cell.pos.relative(direction));
				if (neighbour != null && group.add(neighbour)) {
					next.add(neighbour);
				}
			}
		}

		return List.copyOf(group);
	}

	private record Help(Cell cell, Direction side, List<BlockPos> column) {
	}

	/** Puts as few blocks as possible next to some of these. In a large group, that is in several places, so that many bots can go on from there. */
	private boolean addHelpers(final List<Cell> group) {
		List<Help> options = new ArrayList<>();
		for (Cell cell : group) {
			if (cell.isHelper || cell.wanted.canSurvive(this.level, cell.pos)) {
				// The helper block below another one may have been given up
				for (Direction side : cell.isHelper ? HELP_BELOW : HELP_FROM) {
					List<BlockPos> column = cell.helpTried.contains(side) ? List.of() : this.column(cell.pos.relative(side), false);
					if (!column.isEmpty()) {
						options.add(new Help(cell, side, column));
					}
				}
			}
		}

		options.sort(Comparator.<Help>comparingInt(help -> help.column.size()).thenComparingInt(help -> help.cell.order));
		List<Help> chosen = new ArrayList<>();
		for (Help help : options) {
			boolean isShort = help.column.size() == options.getFirst().column.size();
			if (isShort && chosen.size() < Math.max(1, this.workers.size() / 2) && chosen.stream().allMatch(other -> other.cell.pos.distManhattan(help.cell.pos) >= HELP_EVERY)) {
				chosen.add(help);
				help.cell.helpTried.add(help.side);
				help.column.forEach(pos -> this.add(new Cell(pos, Blocks.DIRT.defaultBlockState(), true)));
				this.helpers.addAll(help.column);
			}
		}

		return !chosen.isEmpty();
	}

	/**
	 * Free places from this one down to the first that has something next to it. Empty if there are none, or if it is taken.
	 *
	 * @param soon whether what is going to be built counts, too
	 */
	private List<BlockPos> column(final BlockPos top, final boolean soon) {
		List<BlockPos> column = new ArrayList<>();
		for (BlockPos pos = top; column.size() < LONGEST_COLUMN; pos = pos.below()) {
			if (this.isWanted(pos) || !this.level.getBlockState(pos).canBeReplaced()) {
				return List.of();
			}

			column.add(pos);
			if (BlockWork.hasNeighbour(this.level, pos) || soon && this.isSoonBeside(pos)) {
				return column;
			}
		}

		return List.of();
	}

	/** For showing to people. */
	public String describe() {
		int left = this.open.values().stream().mapToInt(Set::size).sum();
		return switch (this.stage) {
			case MAKING_ROOM -> "removing " + left + " blocks in the way";
			case BUILDING -> left + this.doors.size() + " of " + this.wanted.size() + " blocks left";
			case CLEARING_UP -> "taking away " + left + " helper blocks and scaffolding";
			case OVER -> "finished";
		};
	}
}
