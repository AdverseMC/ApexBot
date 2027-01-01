package dev.apexbot.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import dev.apexbot.build.Build;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/** Every face of a build that can be seen from somewhere. Made once for each number of layers, because that takes longer than drawing it. */
final class BuildModel implements BlockAndTintGetter {
	/** More takes too long to draw, and too much memory. Even with a million blocks, only those with gaps everywhere have that many. */
	private static final int MAX_FACES = 1_000_000;
	/** Inside chunks, liquids say where they are in a cube of this size, starting from 0. */
	private static final int CHUNK_MASK = 15;

	final Build build;
	/** How many layers are there, from the lowest one up. */
	final int layers;
	/** For the color of grass, leaves and water. */
	private final Biome biome;
	private final Map<ChunkSectionLayer, BlockFaces> faces = new EnumMap<>(ChunkSectionLayer.class);
	/** Chests, banners and others that Minecraft draws in their own way. */
	private final Map<BlockPos, BlockModelRenderState> special = new LinkedHashMap<>();

	/** Beside the game, as far as possible. */
	static CompletableFuture<BuildModel> make(final Build build, final int layers, final Biome biome) {
		return CompletableFuture.supplyAsync(() -> Set.copyOf(build.blocks().values()), Util.backgroundExecutor())
			.thenApplyAsync(BuildModel::special, Minecraft.getInstance())
			.thenApplyAsync(models -> new BuildModel(build, layers, biome, models), Util.backgroundExecutor());
	}

	/** Those of these blocks that Minecraft draws in their own way. It would fail if two threads ask for them at once. */
	private static Map<BlockState, BlockModelRenderState> special(final Set<BlockState> blocks) {
		BlockModelResolver models = new BlockModelResolver(Minecraft.getInstance().getModelManager());
		Map<BlockState, BlockModelRenderState> result = new HashMap<>();
		for (BlockState block : blocks) {
			BlockModelRenderState model = new BlockModelRenderState();
			models.update(model, block, BlockDisplayContext.create());
			if (model.specialRenderer != null) {
				result.put(block, model);
			}
		}

		return result;
	}

	private BuildModel(final Build build, final int layers, final Biome biome, final Map<BlockState, BlockModelRenderState> specialModels) {
		this.build = build;
		this.layers = layers;
		this.biome = biome;
		for (ChunkSectionLayer layer : ChunkSectionLayer.values()) {
			this.faces.put(layer, new BlockFaces());
		}

		Minecraft minecraft = Minecraft.getInstance();
		BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();
		ModelBlockRenderer blocks = new ModelBlockRenderer(true, true, minecraft.getBlockColors());
		FluidRenderer fluids = new FluidRenderer(minecraft.getModelManager().getFluidStateModelSet());
		boolean hasClearLeaves = minecraft.options.cutoutLeaves().get();
		BlockQuadOutput asUsual = (x, y, z, face, look) -> this.put(face.materialInfo().layer(), x, y, z, face, look);
		BlockQuadOutput opaque = (x, y, z, face, look) -> this.put(ChunkSectionLayer.SOLID, x, y, z, face, look);
		build.blocks().forEach((pos, state) -> {
			if (this.isLeftOut(pos) || this.isTooMuch() || this.isBuried(pos)) {
				return;
			}

			if (!state.getFluidState().isEmpty()) {
				this.faces.values().forEach(layer -> layer.moveTo(pos.getX() & ~CHUNK_MASK, pos.getY() & ~CHUNK_MASK, pos.getZ() & ~CHUNK_MASK));
				fluids.tesselate(this, pos, FluidFaces.into(this.faces), state, state.getFluidState());
				this.faces.values().forEach(layer -> layer.moveTo(0, 0, 0));
			}

			BlockModelRenderState model = specialModels.get(state);
			if (model != null) {
				this.special.put(pos, model);
			} else if (state.getRenderShape() == RenderShape.MODEL) {
				blocks.tesselateBlock(
					ModelBlockRenderer.forceOpaque(hasClearLeaves, state) ? opaque : asUsual, pos.getX(), pos.getY(), pos.getZ(), this, pos, state, models.get(state), state.getSeed(pos)
				);
			}
		});
	}

	private void put(
		final ChunkSectionLayer layer, final float x, final float y, final float z, final BakedQuad face, final QuadInstance look
	) {
		PoseStack pose = new PoseStack();
		pose.translate(x, y, z);
		this.faces.get(layer).putBakedQuad(pose.last(), face, look);
	}

	/** Then it is not complete, and should not be drawn. */
	boolean isTooMuch() {
		return this.faces.values().stream().mapToInt(BlockFaces::count).sum() > MAX_FACES;
	}

	/** The upper half of a door can be above all layers, but belongs to it. */
	private boolean isLeftOut(final BlockPos pos) {
		return pos.getY() >= this.layers && this.layers < this.build.size().getY();
	}

	private boolean isBuried(final BlockPos pos) {
		for (Direction side : Direction.values()) {
			if (!this.getBlockState(pos.relative(side)).isSolidRender()) {
				return false;
			}
		}

		return true;
	}

	/** All blocks where they are, seen from block 0 0 0. */
	void draw(final PoseStack pose, final SubmitNodeCollector out) {
		this.faces.forEach((layer, some) -> {
			if (some.count() > 0) {
				out.submitCustomGeometry(pose, type(layer), some::draw);
			}
		});
		this.special.forEach((pos, block) -> {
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

	// ---- What Minecraft asks about the blocks around ----

	@Override
	public BlockState getBlockState(final BlockPos pos) {
		return this.isLeftOut(pos) ? Blocks.AIR.defaultBlockState() : this.build.blocks().getOrDefault(pos, Blocks.AIR.defaultBlockState());
	}

	@Override
	public FluidState getFluidState(final BlockPos pos) {
		return this.getBlockState(pos).getFluidState();
	}

	@Override
	public @Nullable BlockEntity getBlockEntity(final BlockPos pos) {
		return null;
	}

	@Override
	public int getBlockTint(final BlockPos pos, final ColorResolver color) {
		return color.getColor(this.biome, pos.getX(), pos.getZ());
	}

	@Override
	public CardinalLighting cardinalLighting() {
		return CardinalLighting.DEFAULT;
	}

	@Override
	public LevelLightEngine getLightEngine() {
		return LevelLightEngine.EMPTY;
	}

	@Override
	public int getMinY() {
		return 0;
	}

	@Override
	public int getHeight() {
		return this.build.size().getY();
	}
}
