package dev.apexbot.ai;

import dev.apexbot.build.BlockWork;
import dev.apexbot.build.BlockWork.Kind;
import dev.apexbot.build.BlockWork.Step;
import dev.apexbot.build.BuildSite.Cell;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/** Finds the exact point to click on for a step of a build, seen from any place, whether the bot is there yet or not. */
final class BuildAim {
	private static final double REACH = 4.4;
	/**
	 * Where on the side of a block, from 0 to 1. Slabs, stairs and doors depend on which half it is in. So never exactly in the middle, where rounding
	 * would decide.
	 */
	private static final double[][] POINTS = {
		{0.45, 0.45}, {0.45, 0.8}, {0.45, 0.2}, {0.2, 0.45}, {0.8, 0.45}, {0.2, 0.2}, {0.8, 0.8}, {0.2, 0.8}, {0.8, 0.2},
		// The upper edge. Below that, one looks right through scaffolding
		{0.45, 0.95}
	};

	private final ServerPlayer player;
	/** Look for a point that nobody stands in front of. */
	private boolean pastOthers;

	BuildAim(final ServerPlayer player) {
		this.player = player;
	}

	/**
	 * Where to click, or null if there is nothing suitable from there.
	 *
	 * @param eye where the eyes of the bot would be
	 * @param item what the bot would hold
	 * @param sneaking otherwise it must not click on chests and the like
	 * @param anyWay if it does not matter how the block will be turned
	 */
	@Nullable Vec3 find(final Vec3 eye, final Cell cell, final Step step, final ItemStack item, final boolean sneaking, final boolean anyWay) {
		if (!cell.pos().closerToCenterThan(eye, REACH + 1.5)) {
			return null;
		}

		// What a block looks like depends on how the player looks, so try it for a moment
		float yaw = this.player.getYRot();
		float pitch = this.player.getXRot();
		boolean sneaksNow = this.player.isShiftKeyDown();
		this.player.setShiftKeyDown(sneaking);
		try {
			for (Direction side : Direction.values()) {
				BlockPos block = step.onNeighbour() ? cell.pos().relative(side.getOpposite()) : cell.pos();
				boolean opens = step.onNeighbour() && !sneaking && BlockWork.reactsToClick(this.level(), block);
				boolean isThere = step.kind() == Kind.DIG ? BlockWork.canBreak(this.level(), block) : BlockWork.canClickOn(this.level(), block);
				Vec3 point = !opens && isThere ? this.findOn(eye, block, side, cell, step, item, anyWay) : null;
				if (point != null) {
					return point;
				}
			}

			return null;
		} finally {
			this.player.setShiftKeyDown(sneaksNow);
			this.player.setYRot(yaw);
			this.player.setXRot(pitch);
		}
	}

	/**
	 * The same for a block that the bot is breaking, past whoever stands or walks in front of it. Aiming somewhere else on the same block does not undo what is done already.
	 *
	 * @return null if they hide all of it
	 */
	@Nullable Vec3 findPastOthers(final Vec3 eye, final Cell cell, final Step step) {
		this.pastOthers = true;
		try {
			return this.find(eye, cell, step, ItemStack.EMPTY, false, true);
		} finally {
			this.pastOthers = false;
		}
	}

	private Level level() {
		return this.player.level();
	}

	private @Nullable Vec3 findOn(
		final Vec3 eye, final BlockPos block, final Direction side, final Cell cell, final Step step, final ItemStack item, final boolean anyWay
	) {
		AABB shape = this.level().getBlockState(block).getShape(this.level(), block).bounds().move(block);
		List<Direction.Axis> across = side.getAxis() == Direction.Axis.Y ? List.of(Direction.Axis.X, Direction.Axis.Z)
			: List.of(side.getAxis() == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X, Direction.Axis.Y);
		double depth = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? shape.max(side.getAxis()) : shape.min(side.getAxis());
		if ((eye.get(side.getAxis()) - depth) * side.getAxisDirection().getStep() <= 0.0) {
			// Seen from behind
			return null;
		}

		for (double[] share : POINTS) {
			Vec3 point = Vec3.ZERO.with(side.getAxis(), depth)
				.with(across.get(0), Mth.lerp(share[0], shape.min(across.get(0)), shape.max(across.get(0))))
				.with(across.get(1), Mth.lerp(share[1], shape.min(across.get(1)), shape.max(across.get(1))));
			if (point.closerThan(eye, REACH) && this.isRight(eye, point, block, side, cell, step, item, anyWay) && this.isVisible(eye, point, block, side)) {
				return point;
			}
		}

		return null;
	}

	/** Nothing else is in front of it. What the bot holds right now does not matter, although scaffolding looks solid to whoever holds some. */
	private boolean isVisible(final Vec3 eye, final Vec3 point, final BlockPos block, final Direction side) {
		Vec3 beyond = point.add(point.subtract(eye).normalize().scale(0.05));
		BlockHitResult hit = this.level().clip(new ClipContext(eye, beyond, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
		return hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block) && hit.getDirection() == side && !(this.pastOthers && this.isSomebodyBetween(eye, point));
	}

	private boolean isSomebodyBetween(final Vec3 eye, final Vec3 point) {
		return !this.level().getEntities(this.player, new AABB(eye, point).inflate(1.0), other -> {
			AABB body = other.getBoundingBox().inflate(other.getPickRadius());
			return other.isPickable() && !other.isSpectator() && (body.contains(eye) || body.clip(eye, point).isPresent());
		}).isEmpty();
	}

	/** Whether a click there would do what is wanted. */
	private boolean isRight(
		final Vec3 eye, final Vec3 point, final BlockPos block, final Direction side, final Cell cell, final Step step, final ItemStack item, final boolean anyWay
	) {
		if (step.kind() != Kind.PLACE && step.kind() != Kind.ADD) {
			return true;
		}

		Vec3 way = point.subtract(eye);
		this.player.setYRot((float)Math.toDegrees(Math.atan2(-way.x, way.z)));
		this.player.setXRot((float)-Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
		BlockPlaceContext context = new BlockPlaceContext(this.player, InteractionHand.MAIN_HAND, item, new BlockHitResult(point, side, block, false));
		if (!context.canPlace() || !context.getClickedPos().equals(cell.pos()) || !(item.getItem() instanceof BlockItem blockItem)) {
			return false;
		}

		if (cell.isHelper() || step.kind() == Kind.ADD) {
			return true;
		}

		BlockState placed = blockItem instanceof StandingAndWallBlockItem ? blockItem.getPlacementState(context) : blockItem.getBlock().getStateForPlacement(context);
		return placed != null && BlockWork.isGoodStart(this.level(), cell.pos(), placed, cell.wanted(), anyWay);
	}
}
