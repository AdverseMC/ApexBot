package dev.apexbot.gui;

import java.util.Map;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.util.ARGB;

/** Gets the faces of water and lava, for Minecraft 26.4 and later. */
final class FluidFaces {
	private FluidFaces() {
	}

	static FluidRenderer.Output into(final Map<ChunkSectionLayer, BlockFaces> faces) {
		return (layer, x, y, z, face, color, brightness, light) -> {
			int shaded = ARGB.scaleRGB(color, brightness);
			for (int corner = 0; corner < 4; corner++) {
				var pos = face.position(corner);
				long texture = face.packedUV(corner);
				faces.get(layer).addCorner(x + pos.x(), y + pos.y(), z + pos.z(), shaded, UVPair.unpackU(texture), UVPair.unpackV(texture));
			}
		};
	}
}
