package dev.apexbot.ai.nav;

import net.minecraft.world.phys.Vec3;

/**
 * Where a bot wants to go: to its target, or anywhere it can hit it from.
 *
 * @param cell the ground the target is standing on, or flying over
 * @param chest what to hit
 * @param reach how close the eyes have to be to it. 0 if only the cell itself will do
 */
record Destination(long cell, Vec3 chest, double reach) {
	private static final double EYE_HEIGHT = 1.62;
	private static final double CHEST_HEIGHT = 0.9;
	private static final int SPOTS = 5;

	static Destination of(final Terrain terrain, final Vec3 target, final double reach) {
		return new Destination(terrain.groundBelow(target), target.add(0.0, CHEST_HEIGHT, 0.0), reach);
	}

	/** Whether a bot with its feet there could hit the target. */
	boolean isInReachFrom(final Terrain terrain, final double x, final double y, final double z, final double margin) {
		double dx = this.chest.x - x;
		double dy = this.chest.y - y - EYE_HEIGHT;
		double dz = this.chest.z - z;
		double limit = this.reach - margin;
		return limit > 0.0 && dx * dx + dy * dy + dz * dz <= limit * limit && terrain.isClear(new Vec3(x, y + EYE_HEIGHT, z), this.chest, SPOTS);
	}
}
