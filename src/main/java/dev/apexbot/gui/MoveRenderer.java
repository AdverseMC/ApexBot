package dev.apexbot.gui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.apexbot.gui.MovePicture.Camera;
import dev.apexbot.gui.Replay.Ring;
import dev.apexbot.gui.Replay.Scene;
import dev.apexbot.gui.Replay.Thing;
import dev.apexbot.teach.Frame;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws one moment of a move in 3D. The people in it are drawn by Minecraft itself. */
final class MoveRenderer extends PictureInPictureRenderer<MovePicture> {
	/** Minecraft leaves out what is further than 1000 pixels in front of the middle or behind it. */
	private static final float MAX_DEPTH = 900.0F;
	/** How much floor there is around everybody, in blocks. */
	private static final int FLOOR_MARGIN = 3;
	/** From the middle. More could not be seen. */
	private static final int MAX_FLOOR = 32;
	private static final int[] FLOOR = {0xFF2E2540, 0xFF261F36};
	private static final int[] TILE = {0xFF43375E, 0xFF3A2F52};
	/** So that shadows and blocks are on the floor, and not in it. */
	private static final float BELOW = 0.02F;
	private static final int FUTURE = 0x80C98A18;
	private static final int RING_PARTS = 28;
	/** Further in one tick is a pearl, and has no way in between. */
	private static final double LONGEST_STEP = 2.0;

	@Override
	public Class<MovePicture> getRenderStateClass() {
		return MovePicture.class;
	}

	@Override
	protected String getTextureLabel() {
		return "move preview";
	}

	/** The middle of the picture. */
	@Override
	protected float getTranslateY(final int height, final int guiScale) {
		return height / 2.0F;
	}

	@Override
	protected void renderToTexture(final MovePicture picture, final PoseStack pose, final SubmitNodeCollector out) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
		Scene scene = picture.scene();
		Camera camera = picture.camera();
		float pixel = minecraft.getWindow().getGuiScale();
		pose.translate(camera.moveX(), camera.moveY(), 0.0F);
		// Flatter is not visible from the front
		pose.scale(1.0F, 1.0F, Math.min(1.0F, MAX_DEPTH / (reach(scene, camera) * camera.scale() * pixel)));
		// In menus, y goes down
		pose.rotate(Axis.ZP.rotationDegrees(180.0F));
		Quaternionf view = Axis.XP.rotationDegrees(-camera.tilt()).mul(Axis.YP.rotationDegrees(camera.turn()));
		pose.rotate(view);
		pose.translate(camera.center().reverse());
		// The floor first, or it would be on the shadows
		out.order(-1).submitCustomGeometry(pose, RenderTypes.debugQuads(), (now, corners) -> floor(now, corners, scene.stage(), camera.center()));
		if (scene.blocks() != null) {
			BlockPos corner = scene.stage().corner();
			pose.pushPose();
			pose.translate(corner.getX(), corner.getY(), corner.getZ());
			scene.blocks().draw(pose, out);
			pose.popPose();
		}

		CameraRenderState eye = new CameraRenderState();
		// Thrown items always face whoever looks at them
		eye.orientation = new Quaternionf(view).conjugate().rotateY((float)Math.PI);
		for (Thing thing : scene.things()) {
			minecraft.getEntityRenderDispatcher().submit(thing.look(), eye, thing.pos().x, thing.pos().y, thing.pos().z, pose, out);
		}

		if (picture.showsPath()) {
			out.order(1).submitCustomGeometry(pose, RenderTypes.debugQuads(), (now, corners) -> path(now, corners, scene, 1.25F * pixel));
		}

		for (Ring ring : scene.rings()) {
			pose.pushPose();
			pose.translate(ring.pos());
			pose.rotate(new Quaternionf(view).conjugate());
			out.order(1).submitCustomGeometry(pose, RenderTypes.debugQuads(), (now, corners) -> ring(now, corners, ring, 1.5F * pixel));
			pose.popPose();
		}
	}

	/** How far the furthest thing can be from the middle. */
	private static float reach(final Scene scene, final Camera camera) {
		AABB all = scene.stage().bounds;
		double corner = Math.max(camera.center().distanceTo(all.getMinPosition()), camera.center().distanceTo(all.getMaxPosition()));
		return (float)Math.max(corner, all.getSize()) + 2.0F * FLOOR_MARGIN;
	}

	private static void floor(final PoseStack.Pose pose, final VertexConsumer corners, final Stage stage, final Vec3 center) {
		int fromX = Math.max(Mth.floor(stage.bounds.minX) - FLOOR_MARGIN, Mth.floor(center.x) - MAX_FLOOR);
		int fromZ = Math.max(Mth.floor(stage.bounds.minZ) - FLOOR_MARGIN, Mth.floor(center.z) - MAX_FLOOR);
		int toX = Math.min(Mth.floor(stage.bounds.maxX) + FLOOR_MARGIN, Mth.floor(center.x) + MAX_FLOOR);
		int toZ = Math.min(Mth.floor(stage.bounds.maxZ) + FLOOR_MARGIN, Mth.floor(center.z) + MAX_FLOOR);
		for (int x = fromX; x <= toX; x++) {
			for (int z = fromZ; z <= toZ; z++) {
				int shade = x + z & 1;
				List<Double> steps = stage.steps(new BlockPos(x, 0, z));
				// Somebody stood in a hole there
				if (steps.stream().noneMatch(height -> height < stage.floor)) {
					tile(pose, corners, x, (float)stage.floor - BELOW, z, FLOOR[shade]);
				}

				for (double height : steps) {
					tile(pose, corners, x, (float)height - BELOW, z, TILE[shade]);
				}
			}
		}
	}

	private static void tile(final PoseStack.Pose pose, final VertexConsumer corners, final int x, final float y, final int z, final int color) {
		corners.addVertex(pose, x, y, z).setColor(color);
		corners.addVertex(pose, x, y, z + 1).setColor(color);
		corners.addVertex(pose, x + 1, y, z + 1).setColor(color);
		corners.addVertex(pose, x + 1, y, z).setColor(color);
	}

	/** Golden up to now, and fainter for what comes. */
	private static void path(final PoseStack.Pose pose, final VertexConsumer corners, final Scene scene, final float width) {
		List<Frame> frames = scene.stage().frames();
		for (int i = 1; i < frames.size(); i++) {
			Vec3 from = frames.get(i - 1).pos();
			Vec3 to = frames.get(i).pos();
			if (frames.get(i).gliding() || to.subtract(from).horizontalDistance() <= LONGEST_STEP) {
				Lines.draw(pose, corners, from.toVector3f().add(0.0F, 0.05F, 0.0F), to.toVector3f().add(0.0F, 0.05F, 0.0F), width, i < scene.time() ? Style.GOLD : FUTURE);
			}
		}
	}

	/** Two circles that get larger and fainter. */
	private static void ring(final PoseStack.Pose pose, final VertexConsumer corners, final Ring ring, final float width) {
		for (double part : new double[] {1.0, 0.6}) {
			float radius = (float)((0.25 + 0.75 * ring.age()) * ring.size() * part);
			Vector3f last = new Vector3f(radius, 0.0F, 0.0F);
			for (int i = 1; i <= RING_PARTS; i++) {
				double angle = 2.0 * Math.PI * i / RING_PARTS;
				Vector3f next = new Vector3f((float)Math.cos(angle) * radius, (float)Math.sin(angle) * radius, 0.0F);
				Lines.draw(pose, corners, last, next, width, Style.fade(ring.color(), 1.0 - ring.age()));
				last = next;
			}
		}
	}
}
