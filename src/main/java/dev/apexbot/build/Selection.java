package dev.apexbot.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;

/**
 * A box of blocks.
 *
 * @param low the corner with the lowest coordinates
 * @param high the opposite one, which belongs to the box too
 */
public record Selection(ServerLevel level, BlockPos low, BlockPos high) {
	static Selection between(final ServerLevel level, final BlockPos one, final BlockPos other) {
		return new Selection(level, BlockPos.min(one, other), BlockPos.max(one, other));
	}

	public Vec3i size() {
		return this.high.subtract(this.low).offset(1, 1, 1);
	}

	/** The middle of the bottom. If a side is an even number of blocks long, there are two in the middle, and this is the one with the lower coordinate. */
	public BlockPos center() {
		return new BlockPos(Math.floorDiv(this.low.getX() + this.high.getX(), 2), this.low.getY(), Math.floorDiv(this.low.getZ() + this.high.getZ(), 2));
	}

	/** Including air. */
	public long volume() {
		Vec3i size = this.size();
		return (long)size.getX() * size.getY() * size.getZ();
	}
}
