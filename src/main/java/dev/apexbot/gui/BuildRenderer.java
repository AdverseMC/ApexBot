package dev.apexbot.gui;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apexbot.gui.BuildPicture.Look;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Vec3i;
import net.minecraft.util.LightCoordsUtil;
import org.jspecify.annotations.Nullable;

/** Draws a build in 3D. Minecraft keeps the picture and puts it into the menu, as it does with the player in the inventory. */
final class BuildRenderer extends PictureInPictureRenderer<BuildPicture> {
	/** Minecraft leaves out what is further than 1000 pixels in front of the middle or behind it. */
	private static final float MAX_DEPTH = 900.0F;

	private @Nullable Look drawn;

	@Override
	public Class<BuildPicture> getRenderStateClass() {
		return BuildPicture.class;
	}

	@Override
	protected String getTextureLabel() {
		return "build preview";
	}

	@Override
	protected boolean textureIsReadyToBlit(final BuildPicture picture) {
		return picture.look().equals(this.drawn);
	}

	/** The middle of the picture. */
	@Override
	protected float getTranslateY(final int height, final int guiScale) {
		return height / 2.0F;
	}

	@Override
	protected void renderToTexture(final BuildPicture picture, final PoseStack pose, final SubmitNodeCollector out) {
		Look look = picture.look();
		this.drawn = look;
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
		BuildModel model = look.model();
		Vec3i size = model.build.size();
		pose.translate(look.moveX(), look.moveY(), 0.0F);
		// Flatter is not visible from the front
		double depth = (Math.sqrt(size.distSqr(Vec3i.ZERO)) / 2.0 + BuildCompass.reach(size)) * look.scale() * minecraft.getWindow().getGuiScale();
		pose.scale(1.0F, 1.0F, (float)Math.min(1.0, MAX_DEPTH / depth));
		// In menus, y goes down
		pose.rotate(Axis.ZP.rotationDegrees(180.0F));
		pose.rotate(Axis.XP.rotationDegrees(-look.tilt()));
		pose.rotate(Axis.YP.rotationDegrees(look.turn()));
		if (look.hasCompass()) {
			BuildCompass.draw(look, pose, out);
		}

		// Blocks are measured from the center, see Build
		pose.translate(-size.getX() / 2.0F + (size.getX() - 1) / 2, -size.getY() / 2.0F, -size.getZ() / 2.0F + (size.getZ() - 1) / 2);
		for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
			if (model.faces(layer).count() > 0) {
				out.submitCustomGeometry(pose, type(layer), model.faces(layer)::draw);
			}
		}

		model.special().forEach((pos, block) -> {
			pose.pushPose();
			pose.translate(pos.getX(), pos.getY(), pos.getZ());
			block.submit(pose, out, LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
			pose.popPose();
		});
	}

	private static RenderType type(final ChunkSectionLayer layer) {
		return switch (layer) {
			case SOLID -> RenderTypes.solidMovingBlock();
			case CUTOUT -> RenderTypes.cutoutMovingBlock();
			case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
		};
	}
}
