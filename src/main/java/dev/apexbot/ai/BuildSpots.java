package dev.apexbot.ai;

import dev.apexbot.ai.nav.AirPath;
import dev.apexbot.ai.nav.DigPath;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.ai.nav.WalkMap;
import dev.apexbot.build.BlockWork;
import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.BuildSite.Cell;
import dev.apexbot.build.BuildSite.Others;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Finds a place from which a bot can do a step of a build. */
final class BuildSpots {
	/**
	 * @param feet the cell for the feet
	 * @param ground the height of the ground there. If the feet have to be higher, the bot climbs up on scaffolding
	 */
	record Spot(BlockPos feet, int ground) {
		BlockPos bottom() {
			return this.feet.atY(this.ground);
		}

		/** How much scaffolding it takes. */
		int height() {
			return this.feet.getY() - this.ground;
		}
	}

	private record Option(Spot spot, double cost) {
	}

	/** Not every place, because each has to be looked at. */
	private static final int[] FLYING_ACROSS = {-3, -1, 0, 1, 3};
	private static final int[] FLYING_UP = {1, 2, 0, -1, -3};
	private static final int WALKING_ACROSS = 3;
	/** How far below a block to look for the ground. */
	private static final int LOWEST_GROUND = 48;
	/** Each block of scaffolding to put up takes about as long as walking this far. */
	private static final double STACKING_COST = 5.0;
	/** The same for scaffolding that is there already. */
	private static final double CLIMBING_COST = 1.0;
	/** If there is more to do above the block, it is better to climb higher at once than to come back for each of them. This is for each block less. */
	private static final double TOO_LOW_COST = 6.0;
	/** On top of a wall, for example. Getting there takes a while, but then many blocks are in reach. */
	private static final double TOO_HIGH_COST = 15.0;
	/** Nobody can get in the way of somebody who stands on the block that they mine. Worth it if that takes long. */
	private static final double ON_TOP_GAIN = 25.0;
	/** How far around a build the bots walk to get to the other side of it. */
	private static final double DETOUR = 8.0;
	/** Two bots in one place push each other around. */
	private static final double CROWDED_COST = 6.0;
	/** How far around a bot and its block to look for a way at first. A map of a whole big build takes long. */
	private static final double NEARBY = 12.0;
	/** So long, a map of everything is good enough, although others go on building. */
	private static final int MAP_TICKS = 40;
	/** So far around a block to look for where to begin to dig, and how many places to look at. */
	private static final int DIG_AROUND = 12;
	private static final int DIG_CELLS = 5000;
	/** The same out of the build. */
	private static final int DIG_OUT_CELLS = 30_000;
	/** How far away from lava to look for a better place. */
	private static final double LAVA_AROUND = 7.0;
	/** How much of a roof to look at for a way up. */
	private static final int LARGEST_ROOF = 600;

	private final ApexBot bot;
	private final BuildSite site;
	private final BuildAim aim;
	/** Where the bot can get to on foot, as of the last search. */
	private @Nullable WalkMap ways;
	/** The last map of everything, and when it was made. After a search in vain, the next one often begins at the same place. */
	private @Nullable WalkMap allWays;
	private BlockPos allWaysFrom = BlockPos.ZERO;
	private long allWaysAt;
	/** The bots around the block of this search. */
	private Others others = new Others(List.of(), List.of());
	/** The places in the last search that would do, although there was no way to them. The best ones come first. */
	private final List<Spot> outOfReach = new ArrayList<>();
	private boolean isCrowded;
	/** Where a block would let scaffolding stand that leads up to one of those, or null. */
	private @Nullable BlockPos footing;
	/** What {@link #wayUpTo} has found since then, for every place on the same roof. Null where there is none. */
	private final Map<BlockPos, @Nullable Spot> waysUp = new HashMap<>();

	BuildSpots(final ApexBot bot, final BuildSite site, final BuildAim aim) {
		this.bot = bot;
		this.site = site;
		this.aim = aim;
	}

	/**
	 * A place from which the block ends up the right way round. If there is none, one from which it can at least be placed.
	 *
	 * @param bad places that did not work
	 */
	@Nullable Spot find(final Cell cell, final Step step, final ItemStack item, final boolean flying, final Set<BlockPos> bad) {
		if (flying) {
			return this.findIn(cell, step, item, true, bad);
		}

		AABB everywhere = this.everywhere();
		AABB nearby = everywhere.intersect(this.bot.player().getBoundingBox().minmax(new AABB(cell.pos())).inflate(NEARBY, everywhere.getYsize(), NEARBY));
		this.mapWays(nearby);
		Spot spot = this.findIn(cell, step, item, false, bad);
		if (spot == null && this.hasNoWay() && !nearby.equals(everywhere)) {
			// Perhaps the way leads around the whole build
			this.mapAllWays(everywhere);
			spot = this.findIn(cell, step, item, false, bad);
		}

		return spot;
	}

	/**
	 * After a search in vain: if there was only no way, all others who are where this bot could go need not try. While clearing up, the same goes for
	 * everything else in that room.
	 *
	 * @return false if that was not the reason
	 */
	boolean giveUp(final Cell cell) {
		if (!this.hasNoWay()) {
			return false;
		} else if (!this.site.isClearingUp()) {
			if (this.footing != null && this.site.addFooting(cell, this.footing, this.bot.now())) {
				return true;
			}

			this.site.noWayTo(cell, this.bot.body().uuid(), this::canWalkTo, this.bot.now());
			return true;
		}

		WalkMap room = new WalkMap(this.bot.terrain(), Vec3.atBottomCenterOf(this.outOfReach.getFirst().bottom()), this.site.workArea().inflate(DETOUR), 1);
		this.site.giveUpRoom(cell, this.bot.body().uuid(), pos -> room.stepsTo(pos) >= 0, this::canWalkTo);
		return true;
	}

	/** After a search in vain: whether there would have been a place if no other bot was using it. */
	boolean isCrowded() {
		return this.isCrowded;
	}

	/** Whether there would have been a place in the last search, but no way to it. */
	boolean hasNoWay() {
		return !this.outOfReach.isEmpty();
	}

	/** After {@link #hasNoWay}: whether the bot cannot even get out of the build. */
	boolean isLockedIn() {
		return this.ways.nearest(pos -> WalkMap.isBeside(this.site.bounds(), pos)) == null;
	}

	/** On foot to the nearest place outside of the build, beginning where the bot is. Empty if there is no way. */
	List<BlockPos> wayOut() {
		this.mapAllWays(this.everywhere());
		AABB build = this.site.bounds().inflate(1.0);
		// Not in scaffolding, because it can only be taken away when nobody is in it
		BlockPos outside = this.ways.nearest(pos -> WalkMap.isBeside(build, pos) && !this.bot.terrain().isScaffolding(pos) && !this.isOnScaffolding(pos));
		List<BlockPos> way = new ArrayList<>();
		if (outside != null) {
			way.add(this.start());
			way.addAll(this.ways.wayTo(outside));
		}

		return way;
	}

	private AABB everywhere() {
		return this.site.workArea().minmax(this.bot.player().getBoundingBox()).inflate(DETOUR);
	}

	/** Whether the bot could walk to this place in the last search. */
	boolean isInReach(final BlockPos feet) {
		return this.canWalkTo(feet);
	}

	/** Out of the build, breaking as little as possible. Null if that is not possible. */
	@Nullable List<BlockPos> digOut() {
		AABB bounds = this.site.bounds();
		return DigPath.find(this.bot.terrain(), List.of(this.start()), this.site::canDig, pos -> WalkMap.isBeside(bounds, pos), pos -> {
			double across = Math.min(Math.min(pos.getX() - bounds.minX, bounds.maxX - pos.getX()), Math.min(pos.getZ() - bounds.minZ, bounds.maxZ - pos.getZ()));
			return Math.max(0.0, across) + Math.max(0.0, pos.getY() - bounds.minY - 1.0);
		}, DIG_OUT_CELLS);
	}

	/** The same to where it could have done something in the last search. It walks as near as it can first. */
	@Nullable List<BlockPos> digIn(final Cell cell) {
		Set<BlockPos> goals = this.outOfReach.stream().map(Spot::bottom).collect(Collectors.toSet());
		List<BlockPos> dug = DigPath.find(this.bot.terrain(), this.ways.placesAround(cell.pos(), DIG_AROUND), this.site::canDig, goals::contains, cell.pos()::distManhattan, DIG_CELLS);
		if (dug == null) {
			return null;
		}

		List<BlockPos> path = new ArrayList<>(List.of(this.start()));
		path.addAll(this.ways.wayTo(dug.getFirst()));
		path.addAll(dug.subList(1, dug.size()));
		return path;
	}

	private BlockPos start() {
		return BlockPos.of(this.bot.terrain().cellAt(this.bot.position()));
	}

	private void mapWays(final AABB area) {
		this.ways = new WalkMap(this.bot.terrain(), this.bot.position(), area, BuildJob.DEEPEST_DROP);
		this.waysUp.clear();
	}

	private void mapAllWays(final AABB area) {
		BlockPos here = this.bot.player().blockPosition();
		if (this.allWays == null || !this.allWaysFrom.equals(here) || this.bot.now() - this.allWaysAt > MAP_TICKS) {
			this.mapWays(area);
			this.allWays = this.ways;
			this.allWaysFrom = here;
			this.allWaysAt = this.bot.now();
		}

		this.ways = this.allWays;
		this.waysUp.clear();
	}

	private @Nullable Spot findIn(final Cell cell, final Step step, final ItemStack item, final boolean flying, final Set<BlockPos> bad) {
		this.outOfReach.clear();
		this.footing = null;
		this.isCrowded = false;
		this.others = this.site.othersNear(this.bot.body().uuid(), cell.pos(), WALKING_ACROSS + 2);
		List<Option> options = flying ? this.inTheAir(cell.pos()) : this.onTheGround(cell.pos());
		if (!flying && step.kind() == Kind.DIG && BlockWork.isHard(this.site.level(), cell.pos()) && this.hasFloorBelow(cell.pos())) {
			options.replaceAll(option -> option.spot.feet.equals(cell.pos().above()) ? new Option(option.spot, option.cost - ON_TOP_GAIN) : option);
		}

		options.sort(Comparator.comparingDouble(Option::cost));
		Map<Boolean, List<Option>> byTaken = options.stream().collect(Collectors.partitioningBy(option -> this.others.isTaken(option.spot.feet)));
		Spot spot = this.findAnyWay(byTaken.get(false), cell, step, item, flying, bad);
		this.isCrowded = spot == null && this.findAnyWay(byTaken.get(true), cell, step, item, flying, bad) != null;
		return spot;
	}

	/** Whether somebody on this block does not fall deep once it is gone. */
	private boolean hasFloorBelow(final BlockPos block) {
		return IntStream.rangeClosed(1, BuildJob.DEEPEST_DROP).anyMatch(down -> !this.site.level().getBlockState(block.below(down)).getCollisionShape(this.site.level(), block.below(down)).isEmpty());
	}

	private @Nullable Spot findAnyWay(final List<Option> options, final Cell cell, final Step step, final ItemStack item, final boolean flying, final Set<BlockPos> bad) {
		Spot spot = this.find(options, cell, step, item, flying, bad, false);
		return spot != null || !step.onNeighbour() ? spot : this.find(options, cell, step, item, flying, bad, true);
	}

	private @Nullable Spot find(
		final List<Option> options, final Cell cell, final Step step, final ItemStack item, final boolean flying, final Set<BlockPos> bad, final boolean anyWay
	) {
		for (Option option : options) {
			BlockPos feet = option.spot.feet;
			// Whoever sneaks on scaffolding goes down
			boolean sneaks = step.onNeighbour() && (flying || !this.isOnScaffolding(feet) && option.spot.height() == 0);
			boolean inTheWay = cell.pos().equals(feet) || cell.pos().equals(feet.above());
			// It could open a trapdoor under itself, or break the scaffolding that holds it
			boolean wouldFall = !flying && (step.kind() == Kind.USE && cell.pos().equals(feet.below()) || this.site.isScaffolding(cell.pos()) && this.hangsInTheAir(feet));
			double height = option.spot.height() == 0 ? this.bot.terrain().standingHeight(feet) : feet.getY();
			Vec3 eye = this.eyeAt(flying ? Hover.in(feet) : new Vec3(feet.getX() + 0.5, height, feet.getZ() + 0.5), flying, sneaks);
			if (!inTheWay && !wouldFall && !bad.contains(feet) && this.aim.find(eye, cell, step, item, sneaks, anyWay) != null) {
				if (flying || this.canWalkTo(option.spot.bottom()) || this.wayUpTo(option.spot) != null) {
					return option.spot;
				}

				this.outOfReach.add(option.spot);
			}
		}

		return null;
	}

	/** Where its eyes are while it clicks. Someone who sneaks on the ground is not as tall. */
	Vec3 eyeAt(final Vec3 feet, final boolean flying, final boolean sneaks) {
		return feet.add(0.0, this.bot.player().getEyeHeight(!flying && sneaks ? Pose.CROUCHING : Pose.STANDING), 0.0);
	}

	/** The way on foot to a place from the last search. */
	List<BlockPos> wayTo(final BlockPos feet) {
		return this.ways.wayTo(feet);
	}

	/** Whether the bot has to climb down from the scaffolding it is on to get to the bottom of a spot. */
	boolean beginsDown(final Spot spot) {
		return this.ways.beginsDown(spot.bottom());
	}

	private boolean canWalkTo(final BlockPos feet) {
		return this.ways.stepsTo(feet) >= 0;
	}

	/**
	 * Where to climb up to a spot that the bot cannot walk to, such as one on a roof: scaffolding next to the edge, from which the bot can step across. Null
	 * if it can walk there, or if there is no such place.
	 */
	@Nullable Spot wayUpTo(final Spot spot) {
		int level = spot.ground;
		if (this.canWalkTo(spot.bottom())) {
			return null;
		} else if (this.waysUp.containsKey(spot.bottom())) {
			return this.waysUp.get(spot.bottom());
		}

		Terrain terrain = this.bot.terrain();
		Spot best = null;
		double bestCost = Double.MAX_VALUE;
		Set<BlockPos> seen = new HashSet<>();
		Set<BlockPos> sameRoof = new HashSet<>(Set.of(spot.bottom()));
		Deque<BlockPos> roof = new ArrayDeque<>();
		roof.add(spot.bottom());
		seen.add(spot.bottom());
		while (!roof.isEmpty() && seen.size() < LARGEST_ROOF) {
			BlockPos cell = roof.remove();
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos next = cell.relative(direction);
				if (!AirPath.isFree(terrain, next) || !seen.add(next)) {
					continue;
				}

				if (terrain.canStand(next.getX(), level, next.getZ()) && !this.isOnScaffolding(next)) {
					roof.add(next);
					sameRoof.add(next);
					continue;
				}

				int ground = this.groundOfColumn(next);
				double cost = this.ways.stepsTo(next.atY(ground)) + (this.isOnScaffolding(next) ? CLIMBING_COST : STACKING_COST) * (level - ground);
				if (ground > NOWHERE && this.canWalkTo(next.atY(ground)) && cost < bestCost) {
					best = new Spot(next, ground);
					bestCost = cost;
				}
			}
		}

		for (BlockPos place : sameRoof) {
			this.waysUp.put(place, best);
		}

		return best;
	}

	private static final int NOWHERE = Integer.MIN_VALUE;

	/** The ground on which scaffolding up to there can stand, or {@link #NOWHERE}. */
	private int groundOfColumn(final BlockPos top) {
		Terrain terrain = this.bot.terrain();
		for (BlockPos pos = top.below(); pos.getY() > top.getY() - LOWEST_GROUND; pos = pos.below()) {
			boolean there = terrain.isScaffolding(pos);
			if (!there && (this.site.isWanted(pos) || !this.site.level().getBlockState(pos).canBeReplaced())) {
				return NOWHERE;
			}

			if (!terrain.isScaffolding(pos.below()) && this.isFirm(pos.below())) {
				return this.site.isShortLived(pos.below()) ? NOWHERE : pos.getY();
			} else if (this.footing == null && !there && this.canWalkTo(pos)) {
				this.footing = pos;
			}
		}

		return NOWHERE;
	}

	/** Whether scaffolding can stand on this block. */
	private boolean isFirm(final BlockPos block) {
		return this.site.level().getBlockState(block).isFaceSturdy(this.site.level(), block, Direction.UP);
	}

	boolean isOnScaffolding(final BlockPos feet) {
		return this.bot.terrain().isScaffolding(feet.below());
	}

	private List<Option> inTheAir(final BlockPos cell) {
		List<Option> options = new ArrayList<>();
		for (int up : FLYING_UP) {
			for (int x : FLYING_ACROSS) {
				for (int z : FLYING_ACROSS) {
					BlockPos feet = cell.offset(x, up, z);
					if (AirPath.isFree(this.bot.terrain(), feet)) {
						// Where everything is still open
						double below = up < 0 ? 4.0 : 0.0;
						options.add(new Option(new Spot(feet, feet.getY()), Hover.in(feet).distanceTo(this.bot.position()) + below + this.crowding(feet)));
					}
				}
			}
		}

		return options;
	}

	private double crowding(final BlockPos feet) {
		return this.others.isCrowded(feet) ? CROWDED_COST : 0.0;
	}

	private List<Option> onTheGround(final BlockPos cell) {
		List<Option> options = new ArrayList<>();
		for (int x = -WALKING_ACROSS; x <= WALKING_ACROSS; x++) {
			for (int z = -WALKING_ACROSS; z <= WALKING_ACROSS; z++) {
				this.addColumn(options, cell.offset(x, 2, z), this.site.isOpen(cell.above()));
			}
		}

		return options;
	}

	/**
	 * Every height from which the cell could be in reach, on the first ground from the top down.
	 *
	 * @param goesOn whether there is more to do above the cell
	 */
	private void addColumn(final List<Option> options, final BlockPos top, final boolean goesOn) {
		Terrain terrain = this.bot.terrain();
		// Down through scaffolding to what it stands on. Not on helper blocks, because they do not stay
		int ground = top.getY();
		while (!terrain.canStand(top.getX(), ground, top.getZ()) || this.isOnScaffolding(top.atY(ground)) || this.site.isShortLived(top.atY(ground - 1))) {
			if (--ground < top.getY() - LOWEST_GROUND) {
				return;
			}
		}

		BlockPos bottom = top.atY(ground);
		boolean firm = this.isFirm(bottom.below());
		double cost = this.canWalkTo(bottom) ? this.ways.stepsTo(bottom) : TOO_HIGH_COST + Vec3.atBottomCenterOf(bottom).distanceTo(this.bot.position());
		for (int y = ground; y <= top.getY(); y++) {
			BlockPos feet = top.atY(y);
			if (!AirPath.isFree(terrain, feet)) {
				return;
			}

			double tooLow = goesOn && y > ground ? TOO_LOW_COST * (top.getY() - y) : 0.0;
			if (!this.isBesideLava(feet)) {
				options.add(new Option(new Spot(feet, ground), cost + tooLow + this.crowding(feet)));
			}

			boolean there = terrain.isScaffolding(feet);
			if (this.site.isWanted(feet) || !there && !(firm && this.site.level().getBlockState(feet).canBeReplaced())) {
				// Scaffolding cannot be here
				return;
			}

			cost += there ? CLIMBING_COST : STACKING_COST;
		}
	}

	/** Whether the scaffolding here has nothing below it, because only other scaffolding beside it holds it. Whoever climbs down falls out of it. */
	boolean hangsInTheAir(final BlockPos feet) {
		BlockPos lowest = this.bot.terrain().isScaffolding(feet) ? feet : feet.below();
		if (!this.bot.terrain().isScaffolding(lowest)) {
			return false;
		}

		while (this.bot.terrain().isScaffolding(lowest.below())) {
			lowest = lowest.below();
		}

		BlockPos bottom = lowest;
		return IntStream.rangeClosed(1, BuildJob.DEEPEST_DROP + 1).allMatch(down -> {
			// Other scaffolding further down may be gone soon, too
			BlockPos below = bottom.below(down);
			return this.site.level().getBlockState(below).canBeReplaced() || this.bot.terrain().isScaffolding(below);
		});
	}

	/** The nearest place to stand without scaffolding in it, or null if there is none around the bot. */
	@Nullable BlockPos besideScaffolding() {
		BlockPos feet = this.bot.player().blockPosition();
		return BlockPos.betweenClosedStream(feet.offset(-1, 0, -1), feet.offset(1, 0, 1)).map(BlockPos::immutable)
			.filter(pos -> this.bot.terrain().canStand(pos.getX(), pos.getY(), pos.getZ()) && !this.bot.terrain().isScaffolding(pos))
			.min(Comparator.comparingDouble(pos -> Vec3.atBottomCenterOf(pos).distanceToSqr(this.bot.position()))).orElse(null);
	}

	private boolean isBesideLava(final BlockPos feet) {
		return BlockPos.betweenClosedStream(feet.offset(-1, 0, -1), feet.offset(1, 1, 1)).anyMatch(this.bot.terrain()::isLava);
	}

	/** The next step to the nearest place without lava beside it, or null if there is none. */
	@Nullable BlockPos awayFromLava() {
		WalkMap around = new WalkMap(this.bot.terrain(), this.bot.position(), this.bot.player().getBoundingBox().inflate(LAVA_AROUND), BuildJob.DEEPEST_DROP);
		BlockPos place = around.nearest(pos -> !this.isBesideLava(pos));
		return place == null ? null : around.wayTo(place).stream().findFirst().orElse(place);
	}

	/** A place in the air above the build, to wait without being in the way. */
	BlockPos above() {
		Vec3 center = this.site.bounds().getCenter();
		// Everyone somewhere else
		int number = Math.floorMod(this.bot.body().uuid().hashCode(), 49);
		return BlockPos.containing(center.x + number % 7 - 3, this.site.bounds().maxY + 4.0, center.z + number / 7 - 3);
	}
}
