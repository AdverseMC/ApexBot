package dev.apexbot.gui;

import java.util.Map;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;

/** Gets the faces of water and lava, for Minecraft 26.3. */
final class FluidFaces {
	private FluidFaces() {
	}

	static FluidRenderer.Output into(final Map<ChunkSectionLayer, BlockFaces> faces) {
		return faces::get;
	}
}
