package dev.apexbot.build;

import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** White dots along the edges of a box of blocks, which only one player sees. They fade, so they have to be drawn again and again. */
final class Outline {
	/** Longer edges get the same number of dots, further apart. */
	private static final int MOST_DOTS = 32;
	private static final DustParticleOptions DOT = new DustParticleOptions(0xFFFFFF, 0.8F);

	private Outline() {
	}

	static void draw(final ServerPlayer player, final Selection box) {
		Vec3 low = Vec3.atLowerCornerOf(box.low());
		Vec3 size = Vec3.atLowerCornerOf(box.size());
		for (Direction.Axis along : Direction.Axis.values()) {
			double length = size.get(along);
			int dots = (int)Math.min(MOST_DOTS, length + 1.0);
			Direction.Axis one = along == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
			Direction.Axis other = along == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
			for (int edge = 0; edge < 4; edge++) {
				Vec3 corner = low.with(one, low.get(one) + (edge & 1) * size.get(one)).with(other, low.get(other) + (edge >> 1) * size.get(other));
				for (int i = 0; i < dots; i++) {
					Vec3 dot = corner.with(along, corner.get(along) + length * i / (dots - 1));
					box.level().sendParticles(player, DOT, true, false, dot.x, dot.y, dot.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
		}
	}
}
