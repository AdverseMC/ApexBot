package dev.apexbot.gui;

import dev.apexbot.build.Outlines;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws what somebody has selected, and the room that a build takes, as a box with clear edges and see-through white sides. */
final class BoxesInWorld {
	private static final int EDGES = 0xFFFFFFFF;
	private static final int SIDES = 0x30FFFFFF;
	private static final int FIRST_CORNER = 0xFFFF4040;
	private static final int SECOND_CORNER = 0xFF4080FF;
	private static final float EDGE_WIDTH = 3.0F;
	/** Of edges behind blocks. */
	private static final float HIDDEN = 0.3F;
	/** A little outside of the blocks, or both would flicker where they touch. */
	private static final double GAP = 0.004;
	/** Corners are drawn around the box, so that their color wins. */
	private static final double CORNER_GAP = 0.012;

	private List<Outlines.Box> boxes = List.of();

	void update(final List<Outlines.Box> now) {
		this.boxes = now;
	}

	/** For every frame. */
	void draw() {
		for (Outlines.Box box : this.boxes) {
			if (box.first().isPresent() && box.second().isPresent()) {
				AABB all = new AABB(box.first().get()).minmax(new AABB(box.second().get())).inflate(GAP);
				drawSides(all);
				drawEdges(all, EDGES);
			}

			if (box.isSelection()) {
				drawCorner(box.first(), FIRST_CORNER);
				drawCorner(box.second(), SECOND_CORNER);
			}
		}
	}

	private static void drawCorner(final Optional<BlockPos> corner, final int color) {
		corner.ifPresent(pos -> drawEdges(new AABB(pos).inflate(CORNER_GAP), color));
	}

	/** Those behind blocks can be seen too, but only faintly. */
	private static void drawEdges(final AABB box, final int color) {
		Gizmos.cuboid(box, GizmoStyle.stroke(color, EDGE_WIDTH));
		Gizmos.cuboid(box, GizmoStyle.stroke(ARGB.multiplyAlpha(color, HIDDEN), EDGE_WIDTH)).setAlwaysOnTop();
	}

	/** Twice, because the game draws a side only for those who look at its front, and one can also stand inside. */
	private static void drawSides(final AABB box) {
		GizmoStyle style = GizmoStyle.fill(SIDES);
		Gizmos.cuboid(box, style);
		for (Direction side : Direction.values()) {
			// With the corners swapped, every side is at the opposite end and faces the other way
			Gizmos.rect(new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.minY, box.minZ), side, style);
		}
	}
}
