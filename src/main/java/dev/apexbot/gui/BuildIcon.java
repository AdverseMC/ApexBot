package dev.apexbot.gui;

import dev.apexbot.gui.BuildPicture.Look;
import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Small;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/** The icon of a build: the build itself, as the preview shows it at first, unless somebody has chosen an item. */
final class BuildIcon extends DrawnWidget {
	static final int WIDTH = 56;
	static final int HEIGHT = 34;
	/** Of a block in a tiny build, in pixels of the menu. */
	private static final double MAX_BLOCK_SIZE = 20.0;
	/** By the numbers of the small builds. Not done until the server has answered and they are made. */
	private static final Map<Integer, CompletableFuture<BuildModel>> MODELS = new HashMap<>();
	/** Other ones after a change of resource packs. */
	private static @Nullable BlockStateModelSet blocks;

	private final Entry build;

	BuildIcon(final Entry build) {
		super(WIDTH, HEIGHT, Component.literal(build.title()));
		this.build = build;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		draw(graphics, this.build, this.getX(), this.getY(), WIDTH, HEIGHT);
	}

	static void draw(final GuiGraphicsExtractor graphics, final Entry build, final int x, final int y, final int width, final int height) {
		BuildModel model = build.small() == 0 ? null : model(build);
		if (model == null) {
			BigIcon.draw(graphics, BuildBox.icon(build), x + (width - BigIcon.SIZE) / 2, y + (height - BigIcon.SIZE) / 2);
		} else {
			Look look = new Look(model, BuildView.FIRST_TURN, BuildView.FIRST_TILT, scale(model.build.size(), width, height), 0.0F, 0.0F, false);
			BuildPicture.draw(graphics, look, x, y, x + width, y + height);
		}
	}

	/** So that it just fits. */
	private static float scale(final Vec3i size, final int roomWidth, final int roomHeight) {
		double turn = Math.toRadians(BuildView.FIRST_TURN);
		double tilt = Math.toRadians(BuildView.FIRST_TILT);
		double sin = Math.abs(Math.sin(turn));
		double cos = Math.abs(Math.cos(turn));
		double width = size.getX() * cos + size.getZ() * sin;
		double height = (size.getX() * sin + size.getZ() * cos) * Math.sin(tilt) + size.getY() * Math.cos(tilt);
		return (float)Math.min(MAX_BLOCK_SIZE, Math.min(roomWidth / width, roomHeight / height));
	}

	/** Null until it is there. Asks the server for it the first time. */
	private static @Nullable BuildModel model(final Entry build) {
		BlockStateModelSet now = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		if (now != blocks) {
			blocks = now;
			MODELS.clear();
		}

		return MODELS.computeIfAbsent(build.small(), number -> {
			MainMenu.ask(new Ask(Action.SMALL, build.name(), ""));
			return new CompletableFuture<>();
		}).getNow(null);
	}

	/** The answer. */
	static void show(final Small small) {
		CompletableFuture<BuildModel> waiting = MODELS.get(small.number());
		if (waiting != null) {
			Minecraft minecraft = Minecraft.getInstance();
			Biome biome = minecraft.level.getBiome(minecraft.player.blockPosition()).value();
			BuildModel.make(small.build(), small.build().size().getY(), biome).thenAccept(waiting::complete);
		}
	}

	/** Forgets all others. */
	static void keep(final List<Entry> builds) {
		MODELS.keySet().retainAll(builds.stream().map(Entry::small).toList());
	}
}
