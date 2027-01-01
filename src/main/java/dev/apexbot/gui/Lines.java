package dev.apexbot.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Lines in a picture in 3D. */
final class Lines {
	private Lines() {
	}

	/** As wide from every side, and no matter how close. @param width in pixels */
	static void draw(final PoseStack.Pose pose, final VertexConsumer corners, final Vector3fc start, final Vector3fc end, final float width, final int color) {
		Vector3f from = pose.pose().transformPosition(new Vector3f(start));
		Vector3f to = pose.pose().transformPosition(new Vector3f(end));
		Vector3f across = new Vector3f(from.y - to.y, to.x - from.x, 0.0F);
		if (across.length() < 0.01F) {
			// It points right at the player
			return;
		}

		across.normalize(width / 2.0F);
		corners.addVertex(from.x - across.x, from.y - across.y, from.z).setColor(color);
		corners.addVertex(from.x + across.x, from.y + across.y, from.z).setColor(color);
		corners.addVertex(to.x + across.x, to.y + across.y, to.z).setColor(color);
		corners.addVertex(to.x - across.x, to.y - across.y, to.z).setColor(color);
	}
}
