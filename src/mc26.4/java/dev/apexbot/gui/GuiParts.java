package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.resources.Identifier;

/** Parts of Minecraft's own menus that are made differently on each version, for Minecraft 26.4 and later. */
final class GuiParts {
	static final int SLOT_SIZE = 18;
	private static final int BLACK = -16777216;
	private static final Identifier BOX = Identifier.withDefaultNamespace("widget/text_field");
	private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");

	private GuiParts() {
	}

	/** Like the one of the screen that creates a world. */
	static MenuTabBar tabBar(final TabManager tabs, final int width, final List<Page> pages) {
		MenuTabBar.Builder bar = MenuTabBar.builder(tabs, width);
		pages.forEach(page -> bar.addTab(page.getTabTitle(), page));
		return bar.build();
	}

	static void setVisible(final AbstractWidget widget, final boolean isVisible) {
		widget.setVisible(isVisible);
	}

	/** The background of a text box, and nothing shines through it. */
	static void drawBox(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		graphics.fill(x, y, x + width, y + height, BLACK);
		graphics.blitSprite(GuiPipeline.TEXTURED, BOX, x, y, width, height);
	}

	/** A part of a picture, in its full height. @param from where in the picture it starts */
	static void drawPart(
		final GuiGraphicsExtractor graphics, final Identifier picture, final int pictureWidth, final int height, final int from, final int x, final int y, final int width
	) {
		graphics.blitSprite(GuiPipeline.TEXTURED, picture, pictureWidth, height, from, 0, x, y, width, height);
	}

	/** An empty inventory slot. */
	static void drawSlot(final GuiGraphicsExtractor graphics, final int x, final int y) {
		graphics.blitSprite(GuiPipeline.TEXTURED, SLOT, x, y, SLOT_SIZE, SLOT_SIZE);
	}
}
