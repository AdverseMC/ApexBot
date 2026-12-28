package dev.apexbot.gui;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/** Where in a menu a build is drawn, and from where it is seen. */
record BuildPicture(Look look, int x0, int y0, int x1, int y1, Matrix3x2fc pose) implements PictureInPictureRenderState {
	/**
	 * As long as this stays the same, it does not have to be drawn again.
	 *
	 * @param turn around itself, in degrees
	 * @param tilt how far from above, in degrees
	 * @param scale how wide a block is
	 * @param moveX to the right, in blocks
	 * @param moveY down, in blocks
	 */
	record Look(BuildModel model, float turn, float tilt, float scale, float moveX, float moveY) {
	}

	@Override
	public float scale() {
		return this.look.scale();
	}

	@Override
	public @Nullable ScreenRectangle scissorArea() {
		return null;
	}

	@Override
	public ScreenRectangle bounds() {
		return PictureInPictureRenderState.getBounds(this.x0, this.y0, this.x1, this.y1, this.pose, null);
	}
}
