package dev.apexbot.gui;

import dev.apexbot.gui.Replay.Scene;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/** Where in a menu one moment of a move is drawn, and from where it is seen. */
record MovePicture(Scene scene, Camera camera, boolean showsPath, int x0, int y0, int x1, int y1, Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea) implements PictureInPictureRenderState {
	/**
	 * @param center what is in the middle
	 * @param turn around itself, in degrees
	 * @param tilt how far from above, in degrees
	 * @param scale how wide a block is
	 * @param moveX to the right, in blocks
	 * @param moveY down, in blocks
	 */
	record Camera(Vec3 center, float turn, float tilt, float scale, float moveX, float moveY) {
		/** How far right of the middle of the picture something is, and how far below it, in pixels of the menu. */
		double[] place(final Vec3 pos) {
			Vec3 from = pos.subtract(this.center);
			double angle = Math.toRadians(this.turn);
			double slope = Math.toRadians(this.tilt);
			double right = from.x * Math.cos(angle) + from.z * Math.sin(angle);
			double away = from.z * Math.cos(angle) - from.x * Math.sin(angle);
			return new double[] {(this.moveX - right) * this.scale, (this.moveY - from.y * Math.cos(slope) - away * Math.sin(slope)) * this.scale};
		}
	}

	static void draw(final GuiGraphicsExtractor graphics, final Scene scene, final Camera camera, final boolean showsPath, final ScreenRectangle area) {
		graphics.guiRenderState.addPicturesInPictureState(
			new MovePicture(scene, camera, showsPath, area.left(), area.top(), area.right(), area.bottom(), new Matrix3x2f(graphics.pose()), graphics.scissorStack.peek())
		);
	}

	@Override
	public float scale() {
		return this.camera.scale();
	}

	@Override
	public ScreenRectangle bounds() {
		return PictureInPictureRenderState.getBounds(this.x0, this.y0, this.x1, this.y1, this.pose, this.scissorArea);
	}
}
