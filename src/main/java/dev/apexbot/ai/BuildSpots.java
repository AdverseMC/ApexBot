package dev.apexbot.ai;

import dev.apexbot.ai.nav.AirPath;
import dev.apexbot.ai.nav.Terrain;
import dev.apexbot.ai.nav.WalkMap;
import dev.apexbot.build.BlockWork.Step;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.BuildSite.Cell;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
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
	private static final int LOWEST_GROUND = 32;
	/** Each block of scaffolding to put up takes about as long as walking this far. */
	private static final double STACKING_COST = 5.0;
	/** The same for scaffolding that is there already. */
	private static final double CLIMBING_COST = 1.0;
	/** On top of a wall, for example. Getting there takes a while, but then many blocks are in reach. */
	private static final double TOO_HIGH_COST = 15.0;
	/** How far around a build the bots walk to get to the other side of it. */
	private static final double DETOUR = 8.0;
	/** Two bots in one place push each other around. */
	private static final double CROWDED_COST = 6.0;
	/** How much of a roof to look at for a way up. */
	private static final int LARGEST_ROOF = 600;

	private final ApexBot bot;
	private final BuildSite site;
	private final BuildAim aim;
	/** Where the bot can get to on foot, as of the last search. */
	private @Nullable WalkMap ways;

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
		if (!flying) {
			this.ways = new WalkMap(this.bot.terrain(), this.bot.position(), this.site.workArea().minmax(this.bot.player().getBoundingBox()).inflate(DETOUR), BuildJob.DEEPEST_DROP);
		}

		List<Option> options = flying ? this.inTheAir(cell.pos()) : this.onTheGround(cell.pos());
		options.removeIf(option -> this.site.isTaken(this.bot.body().uuid(), option.spot.feet));
		options.sort(Comparator.comparingDouble(Option::cost));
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
			double eyeHeight = this.bot.player().getEyeHeight(!flying && sneaks ? Pose.CROUCHING : Pose.STANDING);
			boolean inTheWay = cell.pos().equals(feet) || cell.pos().equals(feet.above());
			Vec3 eye = (flying ? Hover.in(feet) : Vec3.atBottomCenterOf(feet)).add(0.0, eyeHeight, 0.0);
			if (!inTheWay && !bad.contains(feet) && this.aim.find(eye, cell, step, item, sneaks, anyWay) != null) {
				if (flying || this.canWalkTo(option.spot.bottom()) || this.wayUpTo(option.spot) != null) {
					return option.spot;
				}
			}
		}

		return null;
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
		}

		Terrain terrain = this.bot.terrain();
		Spot best = null;
		double bestCost = Double.MAX_VALUE;
		Set<BlockPos> seen = new HashSet<>();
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
				return this.site.isHelper(pos.below()) ? NOWHERE : pos.getY();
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
		return this.site.isCrowded(this.bot.body().uuid(), feet) ? CROWDED_COST : 0.0;
	}

	private List<Option> onTheGround(final BlockPos cell) {
		List<Option> options = new ArrayList<>();
		for (int x = -WALKING_ACROSS; x <= WALKING_ACROSS; x++) {
			for (int z = -WALKING_ACROSS; z <= WALKING_ACROSS; z++) {
				this.addColumn(options, cell.offset(x, 2, z));
			}
		}

		return options;
	}

	/** Every height from which the cell could be in reach, on the first ground from the top down. */
	private void addColumn(final List<Option> options, final BlockPos top) {
		Terrain terrain = this.bot.terrain();
		// Down through scaffolding to what it stands on. Not on helper blocks, because they do not stay
		int ground = top.getY();
		while (!terrain.canStand(top.getX(), ground, top.getZ()) || this.isOnScaffolding(top.atY(ground)) || this.site.isHelper(top.atY(ground - 1))) {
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

			options.add(new Option(new Spot(feet, ground), cost + this.crowding(feet)));
			boolean there = terrain.isScaffolding(feet);
			if (this.site.isWanted(feet) || !there && !(firm && this.site.level().getBlockState(feet).canBeReplaced())) {
				// Scaffolding cannot be here
				return;
			}

			cost += there ? CLIMBING_COST : STACKING_COST;
		}
	}

	/** The nearest place to stand without scaffolding in it, or null if there is none around the bot. */
	@Nullable BlockPos besideScaffolding() {
		BlockPos feet = this.bot.player().blockPosition();
		return BlockPos.betweenClosedStream(feet.offset(-1, 0, -1), feet.offset(1, 0, 1)).map(BlockPos::immutable)
			.filter(pos -> this.bot.terrain().canStand(pos.getX(), pos.getY(), pos.getZ()) && !this.bot.terrain().isScaffolding(pos))
			.min(Comparator.comparingDouble(pos -> Vec3.atBottomCenterOf(pos).distanceToSqr(this.bot.position()))).orElse(null);
	}

	/** A place outside the build, to wait without being in the way. */
	BlockPos aside(final boolean flying) {
		Vec3 pos = this.bot.position();
		Vec3 center = this.site.bounds().getCenter();
		if (flying) {
			// Everyone somewhere else
			int number = Math.floorMod(this.bot.body().uuid().hashCode(), 49);
			return BlockPos.containing(center.x + number % 7 - 3, this.site.bounds().maxY + 4.0, center.z + number / 7 - 3);
		}

		double toWest = pos.x - this.site.bounds().minX;
		double toEast = this.site.bounds().maxX - pos.x;
		double toNorth = pos.z - this.site.bounds().minZ;
		double toSouth = this.site.bounds().maxZ - pos.z;
		double nearest = Math.min(Math.min(toWest, toEast), Math.min(toNorth, toSouth));
		BlockPos aside = null;
		// Not in scaffolding, because it can only be taken away when nobody is in it
		for (double away = 2.0; aside == null || away < DETOUR && this.site.isScaffolding(aside); away++) {
			double x = nearest == toWest ? this.site.bounds().minX - away : nearest == toEast ? this.site.bounds().maxX + away : pos.x;
			double z = nearest == toNorth ? this.site.bounds().minZ - away : nearest == toSouth ? this.site.bounds().maxZ + away : pos.z;
			aside = BlockPos.containing(x, pos.y, x != pos.x ? pos.z : z);
		}

		return aside;
	}
}
