package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Progress;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Shows how much of a build is there, with Minecraft's own green bar of a boss. */
final class ProgressBar extends DrawnWidget {
	/** Of the pictures. A narrower bar shows only a part of them. */
	static final int MAX_WIDTH = 182;
	static final int HEIGHT = 5;
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("boss_bar/green_background");
	private static final Identifier FILLED = Identifier.withDefaultNamespace("boss_bar/green_progress");

	private Progress progress;

	ProgressBar(final int width, final Progress progress) {
		super(width, HEIGHT, Component.empty());
		this.show(progress);
	}

	void show(final Progress now) {
		this.progress = now;
		this.setMessage(Component.literal(now.percent() + " %"));
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		draw(graphics, this.getX(), this.getY(), this.getWidth(), this.progress);
	}

	static void draw(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final Progress progress) {
		drawPart(graphics, BACKGROUND, x, y, width, width);
		drawPart(graphics, FILLED, x, y, (int)((long)width * progress.done() / Math.max(progress.all(), 1)), width);
	}

	private static void drawPart(final GuiGraphicsExtractor graphics, final Identifier picture, final int x, final int y, final int filled, final int width) {
		int left = Math.min(filled, width - 1);
		if (left > 0) {
			GuiParts.drawPart(graphics, picture, MAX_WIDTH, HEIGHT, 0, x, y, left);
		}

		if (filled == width) {
			// The end of the picture, which closes the bar on the right
			GuiParts.drawPart(graphics, picture, MAX_WIDTH, HEIGHT, MAX_WIDTH - 1, x + width - 1, y, 1);
		}
	}
}
