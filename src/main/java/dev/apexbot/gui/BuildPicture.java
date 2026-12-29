package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.jspecify.annotations.Nullable;

/** Where in a menu a build is drawn, and from where it is seen. */
record BuildPicture(Look look, int x0, int y0, int x1, int y1, Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea) implements PictureInPictureRenderState {
	/**
	 * As long as this stays the same, it does not have to be drawn again.
	 *
	 * @param turn around itself, in degrees
	 * @param tilt how far from above, in degrees
	 * @param scale how wide a block is
	 * @param moveX to the right, in blocks
	 * @param moveY down, in blocks
	 * @param hasCompass see {@link BuildCompass}
	 */
	record Look(BuildModel model, float turn, float tilt, float scale, float moveX, float moveY, boolean hasCompass) {
	}

	static void draw(final GuiGraphicsExtractor graphics, final Look look, final int x0, final int y0, final int x1, final int y1) {
		graphics.guiRenderState.addPicturesInPictureState(new BuildPicture(look, x0, y0, x1, y1, new Matrix3x2f(graphics.pose()), graphics.scissorStack.peek()));
	}

	@Override
	public float scale() {
		return this.look.scale();
	}

	@Override
	public ScreenRectangle bounds() {
		return PictureInPictureRenderState.getBounds(this.x0, this.y0, this.x1, this.y1, this.pose, this.scissorArea);
	}
}
