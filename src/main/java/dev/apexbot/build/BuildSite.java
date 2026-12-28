package dev.apexbot.build;

import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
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
 * <p>First everything goes that is in the way, also where the build has air. It is looked for again at the end.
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
	/** Without any progress for this long, everyone lets go of what they are doing and starts again with what is missing. */
	private static final int GIVE_UP = 15 * 20;
	/** How often to try again what is missing after everything was done. */
	private static final int REPAIRS = 2;
	/** Pistons and sand need a moment before one can see whether everything is right. */
	private static final int SETTLE_TICKS = 10;
	/** How many layers may be ahead of the lowest one nearby. More could leave a hole that nobody gets into. */
	private static final int AHEAD = 3;
	/** What is nearby: the same square of the ground, this many bits wide, and those around it. */
	private static final int NEARBY_BITS = 3;
	/** Looking at every block takes a while, so in big builds it happens less often: one tick later for this many blocks. */
	private static final int SCANNED_PER_TICK = 1000;
	private static final int MOST_SCAN_TICKS = 20;
	/** How often to look for parts that hang in the air. */
	private static final int SCANS_PER_HELP = 5;
	/** How far apart helper blocks for the same part are. */
	private static final int HELP_EVERY = 8;
	/** So long, whoever has placed a block has the next one next to it for itself. Others would first have to come. */
	private static final int KEEP_TICKS = 10;
	/** After this many bots have found no way to a block, the others need not try. */
	private static final int ENOUGH_TRIED = 4;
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
	private static final Direction[] UNCOVER_FROM = {Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.DOWN};
	/** How many bots may look for a place to stand in one tick. It takes a while. */
	private static final int PLANS_PER_TICK = 8;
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
		/** Null until somebody asks. */
		private @Nullable Boolean hasFreeSide;
		/** Who has found no place to do it from. Somebody else may, such as from the other side of a wall. */
		private final Set<UUID> outOfReachFor = new HashSet<>();
		private final Set<Direction> helpTried = EnumSet.noneOf(Direction.class);
		private @Nullable UUID claimant;
		private long claimedUntil;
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
		private Vec3 place = Vec3.ZERO;
		private long seenAt;
		private @Nullable Cell cell;
		/** What is kept for it. */
		private @Nullable Cell next;
		/** Where it goes, or is, to do that. */
		private @Nullable BlockPos spot;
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
	/** Those of them that can be done right now, as of the last look. */
	private final Set<Cell> ready = new LinkedHashSet<>();
	/** The height of the lowest block that is still missing in each square of the ground, without those that wait or can always be reached from one side. */
	private final Map<Long, Integer> lowest = new HashMap<>();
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
	/** Everywhere that a bot has tried to put scaffolding. */
	private final Set<BlockPos> scaffoldingTried = new HashSet<>();
	private final Map<UUID, Worker> workers = new HashMap<>();
	/** Who builds what is in each column, at height 0. More than one if there are more bots than columns. */
	private final Map<BlockPos, Set<UUID>> parts = new HashMap<>();
	private boolean isDivided;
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
	private long tickedAt = -1L;
	private long progressAt;
	private int plansLeft;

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
		this.obstacles = new HashSet<>(this.inTheWay());
		for (BlockPos pos : this.obstacles) {
			box = box.minmax(new AABB(pos));
		}

		this.workArea = box;
		if (this.obstacles.isEmpty()) {
			this.stage = Stage.BUILDING;
			this.undone().forEach(this::add);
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
			if (!this.scaffolding.contains(cell.pos)) {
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

		boolean wet = cell.wanted.getBlock() instanceof LiquidBlock;
		boolean loose = cell.wanted.getCollisionShape(this.level, cell.pos).isEmpty();
		return (this.hasPistons && BlockWork.isPowerSource(cell.wanted) ? POWER_LAST : 0) + 3 * cell.pos.getY() + (wet ? 2 : loose ? 1 : 0);
	}

	/** When clearing up, what is in a later group has to wait for all of the earlier ones. */
	private static int group(final int order) {
		return order < CLEARED_LAST / 2 ? 0 : Math.floorDiv(order, COLUMN_RANGE);
	}

	private void remove(final Cell cell) {
		Set<Cell> layer = this.open.get(cell.order);
		if (layer != null && layer.remove(cell)) {
			this.openAt.remove(cell.pos);
			this.ready.remove(cell);
			if (layer.isEmpty()) {
				this.open.remove(cell.order);
			}
		}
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
		this.plansLeft = PLANS_PER_TICK;
		if (now - this.progressAt > GIVE_UP) {
			this.open.clear();
			this.openAt.clear();
			this.ready.clear();
		}

		if (this.stage == Stage.BUILDING && now >= this.scanAt) {
			this.scan(now);
		}

		if (this.open.isEmpty() && now - this.progressAt >= SETTLE_TICKS) {
			this.nextStage(now);
		}
	}

	/** Has all of these taken away before anything else is built. */
	private void makeRoom(final Collection<BlockPos> blocks) {
		this.stage = Stage.MAKING_ROOM;
		blocks.forEach(pos -> this.add(new Cell(pos, Blocks.AIR.defaultBlockState(), false)));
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
		if (now.canBeReplaced() || BlockWork.comesByItself(now) || !BlockWork.canBePlaced(now) || now.getDestroySpeed(this.level, pos) < 0.0F) {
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
			this.stage = Stage.BUILDING;
			this.undone().forEach(this::add);
			return;
		}

		this.helpers.removeIf(pos -> this.level.getBlockState(pos).canBeReplaced());
		// Some may have appeared too late for the bot to notice
		this.scaffoldingTried.stream().filter(pos -> this.level.getBlockState(pos).is(Blocks.SCAFFOLDING) && !this.isWanted(pos)).forEach(pos -> {
			this.helpers.add(pos);
			this.scaffolding.add(pos);
		});
		if (this.stage == Stage.BUILDING && !this.helpers.isEmpty()) {
			this.stage = Stage.CLEARING_UP;
			this.helpers.forEach(pos -> this.add(new Cell(pos, Blocks.AIR.defaultBlockState(), true)));
			return;
		}

		// Water may have washed something away, or a block has lost its support
		List<Cell> undone = this.undone();
		List<BlockPos> inTheWay = this.stillInTheWay();
		if (!(undone.isEmpty() && inTheWay.isEmpty() && this.helpers.isEmpty()) && this.repairs++ < REPAIRS) {
			if (inTheWay.isEmpty()) {
				this.stage = Stage.BUILDING;
				undone.forEach(this::add);
			} else {
				// What is undone comes after that
				this.makeRoom(inTheWay);
			}

			return;
		}

		if (!this.doors.isEmpty()) {
			// Only now, because nobody gets in any more
			this.stage = Stage.BUILDING;
			this.repairs = Math.min(this.repairs, REPAIRS - 1);
			this.doors.forEach(this::add);
			this.doors.clear();
			return;
		}

		// Walled in, for example
		this.helpers.forEach(pos -> this.level.destroyBlock(pos, false));
		if (!this.scaffolding.isEmpty()) {
			this.level.getEntitiesOfClass(ItemEntity.class, this.bounds.inflate(DROPS_AROUND), drop -> drop.getItem().is(Items.SCAFFOLDING)).forEach(ItemEntity::discard);
		}

		if (!inTheWay.isEmpty()) {
			inTheWay.forEach(pos -> this.level.destroyBlock(pos, false));
			// Something may have hung on them
			undone = this.undone();
		}

		this.putInDirectly = undone.size() + inTheWay.size();
		// What holds others up comes first, and nothing may react before all of it is there
		undone.stream().sorted(Comparator.comparingInt(this::order)).forEach(cell -> BlockWork.put(this.level, cell.pos, cell.wanted));
		undone.forEach(cell -> BlockWork.wake(this.level, cell.pos));
		this.finish();
		this.stage = Stage.OVER;
		this.whenOver.forEach(Runnable::run);
		this.report.accept(this.outcome(undone, inTheWay.size()));
	}

	/** What no click decides, such as how a wire bends or the note of a note block. */
	private void finish() {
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
		Worker worker = this.workers.computeIfAbsent(who, key -> new Worker());
		worker.place = from;
		worker.seenAt = now;
		boolean someLeft = this.workers.values().removeIf(other -> now - other.seenAt > CLAIM_TICKS);
		this.isDivided &= !isNew && !someLeft;
		Cell cell;
		if (this.stage != Stage.BUILDING) {
			cell = this.claimForClearing(who, from, now);
		} else {
			if ((!this.isDivided || !this.withWork.contains(who)) && now - this.dividedAt >= DIVIDE_TICKS) {
				this.divide(now);
			}

			cell = this.search(who, from, now, inReach);
		}

		worker.cell = cell;
		if (cell != null) {
			cell.claimant = who;
			cell.claimedUntil = now + CLAIM_TICKS;
		}

		return cell;
	}

	/** Looks for everything that can be done right now. Whatever changes in between is noticed by {@link #settle}. */
	private void scan(final long now) {
		this.scanAt = now + Math.min(MOST_SCAN_TICKS, 1 + this.openAt.size() / SCANNED_PER_TICK);
		this.lowest.clear();
		this.withWork.clear();
		this.onlyPowerLeft = true;
		boolean someWait = false;
		for (Cell cell : this.openAt.values()) {
			this.withWork.addAll(this.parts.getOrDefault(columnOf(cell.pos), Set.of()));
			someWait |= cell.waits;
			if (!cell.waits && cell.order < POWER_LAST / 2) {
				this.onlyPowerLeft = false;
				if (!this.hasFreeSide(cell)) {
					this.lowest.merge(square(cell.pos.getX() >> NEARBY_BITS, cell.pos.getZ() >> NEARBY_BITS), cell.pos.getY(), Math::min);
				}
			}
		}

		this.ready.clear();
		this.openAt.values().forEach(this::lookAt);
		if (someWait && ++this.scans % SCANS_PER_HELP == 0) {
			this.help(now);
		}
	}

	private static long square(final int x, final int z) {
		return ChunkPos.pack(x, z);
	}

	/** Puts it with those that are ready, if it is. */
	private void lookAt(final Cell cell) {
		if (this.isTooFarAhead(cell) || this.isAboveGap(cell)) {
			return;
		}

		boolean waited = cell.waits;
		cell.waits = this.step(cell).kind() == Kind.WAIT;
		if (!cell.waits) {
			this.ready.add(cell);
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

		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				Integer low = this.lowest.get(square((cell.pos.getX() >> NEARBY_BITS) + x, (cell.pos.getZ() >> NEARBY_BITS) + z));
				if (low != null && cell.pos.getY() > low + AHEAD) {
					return true;
				}
			}
		}

		return false;
	}

	/** What comes next after its last block, then the lowest in its own part, then the nearest anywhere. */
	private @Nullable Cell search(final UUID who, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		TreeMap<Integer, List<Cell>> own = new TreeMap<>();
		List<Cell> others = new ArrayList<>();
		for (Cell cell : this.ready) {
			boolean taken = cell.claimedUntil > now && !who.equals(cell.claimant) || cell.keptUntil > now && !who.equals(cell.keptFor);
			if (taken || cell.notBefore > now || cell.outOfReachFor.contains(who)) {
				continue;
			} else if (cell.keptUntil > now && !this.isAboveGap(cell) && inReach.test(cell)) {
				return cell;
			} else if (this.isPartOf(who, cell)) {
				own.computeIfAbsent(cell.order, key -> new ArrayList<>()).add(cell);
			} else {
				others.add(cell);
			}
		}

		for (List<Cell> layer : own.values()) {
			Cell best = this.choose(who, layer, from, now, inReach);
			if (best != null) {
				return best;
			}
		}

		return this.choose(who, others, from, now, inReach);
	}

	/** Whether something just below still has to be built. It could not be reached any more with this on top. */
	private boolean isAboveGap(final Cell cell) {
		if (cell.wanted.isAir()) {
			return false;
		}

		for (BlockPos pos : BlockPos.betweenClosed(cell.pos.offset(-1, -1, -1), cell.pos.offset(1, -1, 1))) {
			Cell below = this.openAt.get(pos);
			boolean blocks = below != null && !below.isHelper && !below.waits && (below.order < POWER_LAST / 2 || below.isUncovered);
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

	/** One that is in reach, or else the nearest. */
	private @Nullable Cell choose(final UUID who, final List<Cell> cells, final Vec3 from, final long now, final Predicate<Cell> inReach) {
		Map<Cell, Double> distances = new HashMap<>();
		cells.forEach(cell -> distances.put(cell, Vec3.atCenterOf(cell.pos).distanceToSqr(from)));
		List<Cell> nearby = cells.stream().sorted(Comparator.comparingDouble(distances::get)).limit(CHOICES).collect(Collectors.toCollection(ArrayList::new));
		nearby.forEach(cell -> distances.merge(cell, this.isCrowded(who, cell.pos) ? CROWD : 0.0, Double::sum));
		nearby.sort(Comparator.comparingDouble(distances::get));
		Cell nearest = null;
		int checks = 0;
		for (Cell cell : nearby) {
			Step step = this.step(cell);
			cell.waits = step.kind() == Kind.WAIT;
			if (step.kind() == Kind.DONE) {
				this.settle(cell, now);
			} else if (cell.waits || this.isAboveGap(cell)) {
				this.ready.remove(cell);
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

	/** Whether it is not in its own part, and somebody else is much closer. That one is quicker. */
	private boolean isSomebodyThere(final UUID who, final Cell cell, final Vec3 from) {
		Vec3 pos = Vec3.atCenterOf(cell.pos);
		return !cell.wanted.isAir() && !this.isPartOf(who, cell) && from.distanceTo(pos) > NEXT_TO && this.workers.entrySet().stream().anyMatch(
			other -> !other.getKey().equals(who) && !cell.outOfReachFor.contains(other.getKey()) && other.getValue().place.distanceTo(pos) < NEXT_TO
		);
	}

	/** From the top to the bottom, all of them together. */
	private @Nullable Cell claimForClearing(final UUID who, final Vec3 from, final long now) {
		int busyGroup = Integer.MAX_VALUE;
		for (Map.Entry<Integer, Set<Cell>> entry : List.copyOf(this.open.entrySet())) {
			if (group(entry.getKey()) > busyGroup) {
				// Somebody may still need the scaffolding
				break;
			}

			List<Cell> layer = new ArrayList<>();
			for (Cell cell : entry.getValue()) {
				if (cell.claimedUntil > now && !who.equals(cell.claimant) || cell.notBefore > now || cell.outOfReachFor.contains(who)) {
					busyGroup = Math.min(busyGroup, group(cell.order));
				} else {
					layer.add(cell);
				}
			}

			Cell best = this.choose(who, layer, from, now, cell -> true);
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
		Map<BlockPos, Integer> columns = new HashMap<>();
		this.open.values().forEach(layer -> layer.forEach(cell -> columns.merge(columnOf(cell.pos), 1, Integer::sum)));
		this.divide(new ArrayList<>(columns.keySet()), columns, new ArrayList<>(this.workers.keySet()));
		this.withWork.clear();
		this.parts.values().forEach(this.withWork::addAll);
	}

	/** Cuts it in two across the longer side, again and again. Whoever is on one side already stays there. */
	private void divide(final List<BlockPos> ground, final Map<BlockPos, Integer> blocks, final List<UUID> crew) {
		if (crew.size() <= 1 || ground.size() <= 1) {
			ground.forEach(column -> this.parts.computeIfAbsent(column, key -> new HashSet<>()).addAll(crew));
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
		if (this.workers.containsKey(who)) {
			this.workers.get(who).spot = spot;
		}
	}

	/** Whether another bot is, or will be, so close to this place that they would push each other. */
	public boolean isCrowded(final UUID who, final BlockPos feet) {
		return this.workers.entrySet().stream().anyMatch(
			other -> !other.getKey().equals(who) && other.getValue().spot != null && other.getValue().spot.distManhattan(feet) <= 2
		);
	}

	/** Whether a bot with its feet there would be where another one is about to put a block. */
	public boolean isTaken(final UUID who, final BlockPos feet) {
		return this.workers.entrySet().stream().anyMatch(
			other -> !other.getKey().equals(who) && other.getValue().cell != null && (other.getValue().cell.pos.equals(feet) || other.getValue().cell.pos.equals(feet.above()))
		);
	}

	/** Whether a block still has to be placed or broken here. */
	public boolean isOpen(final BlockPos pos) {
		return this.openAt.containsKey(pos);
	}

	/** Whether the bot may look for a place to stand in this tick. */
	public boolean mayPlan() {
		return this.plansLeft-- > 0;
	}

	/** Something takes a while, such as breaking a hard block, but it goes on. */
	public void keepGoing(final long now) {
		this.progressAt = now;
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
		} else if (cell.wanted.isAir()) {
			// Taken away to get to a block behind it
			this.reopen(cell.pos);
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

	/** A bot may break this to get through, because it will be put back. */
	public boolean canReopen(final BlockPos pos) {
		return this.wanted.containsKey(pos) && !this.isOver();
	}

	/** A bot had to break this to get through. */
	public void reopen(final BlockPos pos) {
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

	/** There is nowhere to click from. If enough bots say so, helper blocks may change it. */
	public void unreachable(final Cell cell, final UUID who, final long now) {
		cell.outOfReachFor.add(who);
		if (cell.outOfReachFor.size() < ENOUGH_TRIED && !cell.outOfReachFor.containsAll(this.workers.keySet())) {
			cell.claimant = null;
			cell.claimedUntil = 0L;
			return;
		}

		cell.outOfReachFor.clear();
		if (!cell.isUncovered && (this.stage == Stage.MAKING_ROOM || !cell.wanted.isAir()) && this.uncover(cell)) {
			cell.claimant = null;
			cell.claimedUntil = 0L;
			return;
		}

		this.postpone(cell, now);
		if (cell.tries > 1 && !cell.isHelper && !cell.wanted.isAir() && this.openAt.get(cell.pos) == cell) {
			this.addHelpers(List.of(cell));
		}
	}

	/** If there are blocks on all sides, one of them has to go for a while. @return false if that is not so, or if it would not help */
	private boolean uncover(final Cell cell) {
		if (Arrays.stream(Direction.values()).anyMatch(side -> this.level.getBlockState(cell.pos.relative(side)).canBeReplaced())) {
			return false;
		}

		for (Direction side : UNCOVER_FROM) {
			BlockPos cover = cell.pos.relative(side);
			if (this.wanted.containsKey(cover) && !this.isOpen(cover) && this.level.getBlockState(cover.relative(side)).canBeReplaced()) {
				cell.isUncovered = true;
				this.add(new Cell(cover, Blocks.AIR.defaultBlockState(), false));
				return true;
			}
		}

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

	public boolean isScaffolding(final BlockPos pos) {
		return this.scaffolding.contains(pos);
	}

	public boolean isHelper(final BlockPos pos) {
		return this.helpers.contains(pos);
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

			List<Cell> group = this.connected(start, seen);
			if (group.stream().allMatch(cell -> cell.claimedUntil <= now && this.step(cell).kind() == Kind.WAIT)) {
				if (!this.addHelpers(group) && this.openAt.values().stream().noneMatch(cell -> cell.claimedUntil > now)) {
					// Nothing helps
					group.forEach(this::remove);
				}
			}
		}
	}

	/** Everything still to be done that is connected with this. */
	private List<Cell> connected(final Cell start, final Set<Cell> seen) {
		List<Cell> group = new ArrayList<>(List.of(start));
		seen.add(start);
		for (int i = 0; i < group.size(); i++) {
			for (Direction direction : Direction.values()) {
				Cell next = this.openAt.get(group.get(i).pos.relative(direction));
				if (next != null && seen.add(next)) {
					group.add(next);
				}
			}
		}

		return group;
	}

	private record Help(Cell cell, Direction side, List<BlockPos> column) {
	}

	/** Puts as few blocks as possible next to some of these. In a large group, that is in several places, so that many bots can go on from there. */
	private boolean addHelpers(final List<Cell> group) {
		List<Help> options = new ArrayList<>();
		for (Cell cell : group) {
			if (!cell.isHelper && cell.wanted.canSurvive(this.level, cell.pos)) {
				for (Direction side : HELP_FROM) {
					List<BlockPos> column = cell.helpTried.contains(side) ? List.of() : this.column(cell.pos.relative(side));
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

	/** Free places from this one down to the first that has something next to it. Empty if there are none, or if it is taken. */
	private List<BlockPos> column(final BlockPos top) {
		List<BlockPos> column = new ArrayList<>();
		for (BlockPos pos = top; column.size() < LONGEST_COLUMN; pos = pos.below()) {
			if (this.isWanted(pos) || !this.level.getBlockState(pos).canBeReplaced()) {
				return List.of();
			}

			column.add(pos);
			if (BlockWork.hasNeighbour(this.level, pos)) {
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
