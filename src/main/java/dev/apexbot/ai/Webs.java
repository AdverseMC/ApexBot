package dev.apexbot.ai;

import dev.apexbot.ai.nav.Terrain;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Finding cobwebs around someone, and the water used against them. */
final class Webs {
	/** Just under that of a player, so that one right next to a cobweb does not count as touching it. */
	private static final double HALF_WIDTH = 0.29999;
	private static final double[] HEIGHTS = {0.1, 1.0, 1.7};
	private static final double CHECKS_PER_BLOCK = 5.0;

	/** Where to click on the ground, as parts of a block. */
	private static final double[] SPOTS = {0.1, 0.3, 0.5, 0.7, 0.9};

	private Webs() {
	}

	/** The highest cobweb touching someone, or null. */
	static @Nullable BlockPos highest(final Terrain terrain, final Entity entity) {
		for (int i = HEIGHTS.length - 1; i >= 0; i--) {
			List<BlockPos> webs = at(terrain, entity, entity.getY() + HEIGHTS[i]);
			if (!webs.isEmpty()) {
				return webs.getFirst();
			}
		}

		return null;
	}

	/** All cobwebs touching someone. */
	static List<BlockPos> touching(final Terrain terrain, final Entity entity) {
		List<BlockPos> found = List.of();
		for (double height : HEIGHTS) {
			List<BlockPos> webs = at(terrain, entity, entity.getY() + height);
			if (found.isEmpty()) {
				found = webs;
			} else {
				found.addAll(webs);
			}
		}

		return found;
	}

	/** Whether someone is really inside a cobweb, and not just brushing against one beside them. */
	static boolean isInside(final List<BlockPos> touching, final Entity entity) {
		return touching.stream().anyMatch(web -> web.getX() == Mth.floor(entity.getX()) && web.getZ() == Mth.floor(entity.getZ()));
	}

	static @Nullable BlockPos atFeet(final Terrain terrain, final Entity entity) {
		List<BlockPos> webs = at(terrain, entity, entity.getY() + HEIGHTS[0]);
		return webs.isEmpty() ? null : webs.getFirst();
	}

	/** The way to the nearest place next to a cobweb at the feet, or null if there is no cobweb, or no such place. */
	static @Nullable Vec3 wayOut(final Terrain terrain, final Entity entity) {
		if (atFeet(terrain, entity) == null) {
			return null;
		}

		Vec3 pos = entity.position();
		int y = Mth.floor(pos.y + 0.1);
		Vec3 best = null;
		for (int x = Mth.floor(pos.x) - 1; x <= Mth.floor(pos.x) + 1; x++) {
			for (int z = Mth.floor(pos.z) - 1; z <= Mth.floor(pos.z) + 1; z++) {
				Vec3 way = new Vec3(x + 0.5 - pos.x, 0.0, z + 0.5 - pos.z);
				if (!terrain.isWeb(x, y, z) && !terrain.isWeb(x, y + 1, z) && terrain.canStand(x, y, z) && (best == null || way.lengthSqr() < best.lengthSqr())) {
					best = way;
				}
			}
		}

		return best;
	}

	/** Whether a cobweb would catch a hit on that point. */
	static boolean isBetween(final Terrain terrain, final Vec3 eye, final Vec3 point) {
		int steps = Mth.ceil(eye.distanceTo(point) * CHECKS_PER_BLOCK);
		for (int i = 1; i <= steps; i++) {
			Vec3 spot = eye.lerp(point, (double)i / steps);
			if (terrain.isWeb(Mth.floor(spot.x), Mth.floor(spot.y), Mth.floor(spot.z))) {
				return true;
			}
		}

		return false;
	}

	static boolean aboveFeet(final Terrain terrain, final Entity entity) {
		return !at(terrain, entity, entity.getY() + HEIGHTS[1]).isEmpty() || !at(terrain, entity, entity.getY() + HEIGHTS[2]).isEmpty();
	}

	/** All cobwebs touching someone at one height, the one below their middle first. */
	static List<BlockPos> at(final Terrain terrain, final Entity entity, final double height) {
		int y = Mth.floor(height);
		int middleX = Mth.floor(entity.getX());
		int middleZ = Mth.floor(entity.getZ());
		List<BlockPos> found = List.of();
		if (terrain.isWeb(middleX, y, middleZ)) {
			found = new ArrayList<>(4);
			found.add(new BlockPos(middleX, y, middleZ));
		}

		for (int x = Mth.floor(entity.getX() - HALF_WIDTH); x <= Mth.floor(entity.getX() + HALF_WIDTH); x++) {
			for (int z = Mth.floor(entity.getZ() - HALF_WIDTH); z <= Mth.floor(entity.getZ() + HALF_WIDTH); z++) {
				if ((x != middleX || z != middleZ) && terrain.isWeb(x, y, z)) {
					if (found.isEmpty()) {
						found = new ArrayList<>(4);
					}

					found.add(new BlockPos(x, y, z));
				}
			}
		}

		return found;
	}

	/** Can a bucket be emptied at that point: close enough, no wall in between, and no higher cobweb that would catch it? */
	static boolean canPourAt(final ApexBot bot, final BlockPos cell, final Vec3 point) {
		Vec3 eye = bot.player().getEyePosition();
		if (eye.distanceTo(point) > bot.tuning().webWaterReach || !bot.terrain().isClear(eye, point, 6)) {
			return false;
		}

		for (int i = 1; i <= 30; i++) {
			Vec3 spot = eye.lerp(point, i / 30.0);
			if (Mth.floor(spot.y) > cell.getY() && bot.terrain().isWeb(Mth.floor(spot.x), Mth.floor(spot.y), Mth.floor(spot.z))) {
				return false;
			}
		}

		return true;
	}

	/** Water source blocks near a cell. */
	static List<BlockPos> waterSources(final Terrain terrain, final BlockPos around) {
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(around.offset(-2, -2, -2), around.offset(2, 3, 2))) {
			if (terrain.isWaterSource(pos)) {
				found.add(pos.immutable());
			}
		}

		return found;
	}

	static @Nullable BlockPos nearest(final List<BlockPos> cells, final Vec3 to) {
		BlockPos nearest = null;
		for (BlockPos cell : cells) {
			if (nearest == null || cell.distToCenterSqr(to) < nearest.distToCenterSqr(to)) {
				nearest = cell;
			}
		}

		return nearest;
	}

	/** Turns to a part of the top of a block that nobody hides. @return false if there is none */
	static boolean aimAtTop(final ApexBot bot, final BlockPos ground) {
		Vec3 eye = bot.player().getEyePosition();
		List<Vec3> points = new ArrayList<>(SPOTS.length * SPOTS.length);
		for (double x : SPOTS) {
			for (double z : SPOTS) {
				points.add(new Vec3(ground.getX() + x, ground.getY() + 1.0, ground.getZ() + z));
			}
		}

		points.sort(Comparator.comparingDouble(eye::distanceToSqr));
		float yaw = bot.player().getYRot();
		float pitch = bot.player().getXRot();
		for (Vec3 point : points) {
			bot.lookAt(point);
			if (bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(ground) && hit.getDirection() == Direction.UP) {
				return true;
			}
		}

		bot.controls().look(yaw, pitch);
		return false;
	}
}
