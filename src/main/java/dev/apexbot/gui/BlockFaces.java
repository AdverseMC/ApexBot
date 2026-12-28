package dev.apexbot.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Vector3f;

/** Remembers the faces that Minecraft makes for blocks, so that they can be drawn from any side without making them again. */
final class BlockFaces implements VertexConsumer {
	/** Where it is, its color, and which part of the texture it gets. */
	private static final int NUMBERS_PER_CORNER = 6;

	private final IntArrayList corners = new IntArrayList();
	private float moveX;
	private float moveY;
	private float moveZ;

	/** Where the next faces go, in addition to where they say they are. */
	void moveTo(final int x, final int y, final int z) {
		this.moveX = x;
		this.moveY = y;
		this.moveZ = z;
	}

	int count() {
		return this.corners.size() / NUMBERS_PER_CORNER / 4;
	}

	/** Everything that Minecraft draws a block with ends up here. In a preview, all of it is in full light. */
	@Override
	public void addVertex(
		final float x, final float y, final float z, final int color, final float u, final float v, final int overlay, final int light, final float normalX, final float normalY, final float normalZ
	) {
		this.addCorner(x, y, z, color, u, v);
	}

	void addCorner(final float x, final float y, final float z, final int color, final float u, final float v) {
		this.corners.add(Float.floatToRawIntBits(x + this.moveX));
		this.corners.add(Float.floatToRawIntBits(y + this.moveY));
		this.corners.add(Float.floatToRawIntBits(z + this.moveZ));
		this.corners.add(color);
		this.corners.add(Float.floatToRawIntBits(u));
		this.corners.add(Float.floatToRawIntBits(v));
	}

	void draw(final PoseStack.Pose pose, final VertexConsumer out) {
		int[] numbers = this.corners.elements();
		Vector3f pos = new Vector3f();
		for (int i = 0; i < this.corners.size(); i += NUMBERS_PER_CORNER) {
			pose.pose().transformPosition(Float.intBitsToFloat(numbers[i]), Float.intBitsToFloat(numbers[i + 1]), Float.intBitsToFloat(numbers[i + 2]), pos);
			out.addVertex(
				pos.x, pos.y, pos.z, numbers[i + 3], Float.intBitsToFloat(numbers[i + 4]), Float.intBitsToFloat(numbers[i + 5]), OverlayTexture.NO_OVERLAY, LightCoordsUtil.FULL_BRIGHT, 0.0F, 1.0F, 0.0F
			);
		}
	}

	// ---- One number at a time, which Minecraft does not do for blocks ----

	@Override
	public VertexConsumer addVertex(final float x, final float y, final float z) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setColor(final int red, final int green, final int blue, final int alpha) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setColor(final int color) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setUv(final float u, final float v) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setUv1(final int u, final int v) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setUv2(final int u, final int v) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setUv3(final float u, final float v) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setNormal(final float x, final float y, final float z) {
		throw new UnsupportedOperationException();
	}

	@Override
	public VertexConsumer setLineWidth(final float width) {
		throw new UnsupportedOperationException();
	}
}
