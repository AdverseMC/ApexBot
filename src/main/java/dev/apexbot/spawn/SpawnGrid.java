package dev.apexbot.spawn;

import dev.apexbot.ai.nav.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Places for a crowd: a square with one on each block, row by row, and the given point in the middle. Blocks where nobody can
 * stand are left out. As many are added around the square.
 */
final class SpawnGrid {
	private static final int UP_AND_DOWN = 8;
	private static final int MAX_DROP = 128;
	/** How far around the square to look for more places. */
	private static final int MAX_EXTRA = 24;

	private final ServerLevel level;
	private final Vec3 middle;
	private final int count;
	private final int width;
	private final int depth;
	private final int startX;
	private final int startZ;
	private int index;
	/** 0 in the square itself, then the distance to it. */
	private int ring;
	private int ringIndex;

	SpawnGrid(final ServerLevel level, final Vec3 middle, final int count) {
		this.level = level;
		this.middle = this.above(middle);
		this.count = count;
		this.width = Mth.ceil(Math.sqrt(count));
		this.depth = Mth.positiveCeilDiv(count, this.width);
		this.startX = (int)Math.round(middle.x - this.width / 2.0);
		this.startZ = (int)Math.round(middle.z - this.depth / 2.0);
	}

	/** Whoever asks may be flying. */
	private Vec3 above(final Vec3 position) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(position).mutable();
		for (int i = 0; i < MAX_DROP && this.level.isLoaded(pos) && !this.level.isOutsideBuildHeight(pos); i++) {
			if (!this.isOpen(pos.below())) {
				return new Vec3(position.x, i == 0 ? position.y : pos.getY(), position.z);
			}

			pos.move(Direction.DOWN);
		}

		return position;
	}

	/** The middle if there is no room left. */
	Vec3 next() {
		while (this.index < this.count) {
			int row = this.index / this.width;
			// The last row may be shorter. Then it is in the middle, too
			int inRow = Math.min(this.width, this.count - row * this.width);
			Vec3 place = this.placeIn(this.startX + (this.width - inRow) / 2 + this.index % this.width, this.startZ + row);
			this.index++;
			if (place != null) {
				return place;
			}
		}

		while (this.ring <= MAX_EXTRA) {
			int across = this.width + 2 * this.ring;
			int down = this.depth + 2 * this.ring;
			while (this.ring > 0 && this.ringIndex < across * down) {
				int x = this.ringIndex % across;
				int z = this.ringIndex / across;
				this.ringIndex++;
				if (x == 0 || z == 0 || x == across - 1 || z == down - 1) {
					Vec3 place = this.placeIn(this.startX - this.ring + x, this.startZ - this.ring + z);
					if (place != null) {
						return place;
					}
				}
			}

			this.ring++;
			this.ringIndex = 0;
		}

		return this.middle;
	}

	/** On the ground of that column, as close as possible to the height of the middle. Null if there is no safe place. */
	private Vec3 placeIn(final int x, final int z) {
		BlockPos column = new BlockPos(x, Mth.floor(this.middle.y), z);
		// 0, 1, -1, 2, -2 ...
		for (int step = 0; step <= 2 * UP_AND_DOWN; step++) {
			BlockPos pos = column.above((step & 1) == 0 ? -step / 2 : (step + 1) / 2);
			if (this.canStandAt(pos)) {
				return Vec3.atBottomCenterOf(pos);
			}
		}

		return null;
	}

	private boolean canStandAt(final BlockPos pos) {
		if (!this.level.isLoaded(pos) || !this.level.getWorldBorder().isWithinBounds(pos) || !this.isOpen(pos) || !this.isOpen(pos.above())) {
			return false;
		}

		BlockState floor = this.level.getBlockState(pos.below());
		VoxelShape shape = floor.getCollisionShape(this.level, pos.below());
		// Not on fences, which are higher than they look
		return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 1.0 + Mth.EPSILON && !floor.is(Terrain.HAZARDS);
	}

	private boolean isOpen(final BlockPos pos) {
		BlockState state = this.level.getBlockState(pos);
		return state.getCollisionShape(this.level, pos).isEmpty() && state.getFluidState().isEmpty() && !state.is(Terrain.HAZARDS);
	}
}
