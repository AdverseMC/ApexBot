package dev.apexbot.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.apexbot.gui.BuildPicture.Look;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Vector3f;

/** Two faint lines below a build in the preview, with N, E, S and W at their ends, to see how far it is turned. */
final class BuildCompass {
	private static final int LINE_COLOR = 0x60FFFFFF;
	private static final int TEXT_COLOR = 0xA0FFFFFF;
	/** Up to here a line goes, and the letter is at the end. */
	private static final float LINE_PART = 0.6F;

	private BuildCompass() {
	}

	/** How far it reaches out of a build on each side, in blocks. */
	static float reach(final Vec3i size) {
		return 0.5F + 0.15F * Math.max(size.getX(), size.getZ());
	}

	/** @param pose starts in the middle of the build, and is turned as the build */
	static void draw(final Look look, final PoseStack pose, final SubmitNodeCollector out) {
		Vec3i size = look.model().build.size();
		float reach = reach(size);
		float width = Minecraft.getInstance().getWindow().getGuiScale();
		pose.pushPose();
		pose.translate(0.0F, -size.getY() / 2.0F, 0.0F);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			float edge = side.getAxis().choose(size.getX(), size.getY(), size.getZ()) / 2.0F;
			Vector3f way = side.step();
			out.submitCustomGeometry(pose, RenderTypes.debugQuads(), (now, corners) -> Lines.draw(now, corners, new Vector3f(), new Vector3f(way).mul(edge + LINE_PART * reach), width, LINE_COLOR));
			letter(side, new Vector3f(way).mul(edge + reach), look, pose, out);
		}

		pose.popPose();
	}

	/** It always faces the player, in the size of other text. */
	private static void letter(final Direction side, final Vector3f place, final Look look, final PoseStack pose, final SubmitNodeCollector out) {
		Font font = Minecraft.getInstance().font;
		String letter = side.getName().substring(0, 1).toUpperCase(Locale.ROOT);
		pose.pushPose();
		pose.translate(place.x, place.y, place.z);
		pose.rotate(Axis.YP.rotationDegrees(-look.turn()));
		pose.rotate(Axis.XP.rotationDegrees(look.tilt()));
		pose.rotate(Axis.ZP.rotationDegrees(-180.0F));
		pose.scale(1.0F / look.scale(), 1.0F / look.scale(), 1.0F);
		out.submitText(pose, -font.width(letter) / 2.0F, -4.0F, Component.literal(letter).getVisualOrderText(), false, Font.DisplayMode.NORMAL, LightCoordsUtil.FULL_BRIGHT, TEXT_COLOR, 0, 0);
		pose.popPose();
	}
}
