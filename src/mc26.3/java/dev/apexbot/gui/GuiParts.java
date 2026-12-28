package dev.apexbot.gui;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** Parts of Minecraft's own menus that are made differently on each version, for Minecraft 26.3. */
final class GuiParts {
	static final int SLOT_SIZE = 18;
	private static final int BLACK = -16777216;
	private static final Identifier BOX = Identifier.withDefaultNamespace("widget/text_field");
	private static final Identifier SLOT = Identifier.withDefaultNamespace("container/slot");

	private GuiParts() {
	}

	/** A picture that Minecraft's resource packs can change. */
	static void drawPicture(final GuiGraphicsExtractor graphics, final Identifier picture, final int x, final int y, final int width, final int height) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, picture, x, y, width, height);
	}

	static void drawPicture(final GuiGraphicsExtractor graphics, final Identifier picture, final int x, final int y, final int width, final int height, final float alpha) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, picture, x, y, width, height, alpha);
	}

	/** As beside Minecraft's tabs. */
	static void drawHeaderLine(final GuiGraphicsExtractor graphics, final int x, final int y, final int width) {
		graphics.blit(RenderPipelines.GUI_TEXTURED, Screen.HEADER_SEPARATOR, x, y, 0.0F, 0.0F, width, 2, 32, 2);
	}

	/** Draws something on top of the game in every frame, also without a screen. */
	static void drawOverGame(final Identifier name, final Consumer<GuiGraphicsExtractor> drawing) {
		HudElementRegistry.addLast(name, (graphics, tick) -> drawing.accept(graphics));
	}

	/** Draws something below and on top of one of the {@code VanillaHudElements}, whenever Minecraft draws that. Moves along if another mod moves it. */
	static void drawAround(final Identifier element, final Consumer<GuiGraphicsExtractor> below, final Consumer<GuiGraphicsExtractor> above) {
		HudElementRegistry.replaceElement(element, original -> (graphics, tick) -> {
			below.accept(graphics);
			original.extractRenderState(graphics, tick);
			above.accept(graphics);
		});
	}

	static void setVisible(final AbstractWidget widget, final boolean isVisible) {
		widget.visible = isVisible;
	}

	/** The background of a text box, and nothing shines through it. */
	static void drawBox(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		graphics.fill(x, y, x + width, y + height, BLACK);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BOX, x, y, width, height);
	}

	/** A part of a picture, in its full height. @param from where in the picture it starts */
	static void drawPart(
		final GuiGraphicsExtractor graphics, final Identifier picture, final int pictureWidth, final int height, final int from, final int x, final int y, final int width
	) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, picture, pictureWidth, height, from, 0, x, y, width, height);
	}

	static void drawPart(
		final GuiGraphicsExtractor graphics, final Identifier picture, final int pictureWidth, final int height, final int from, final int x, final int y, final int width, final float alpha
	) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, picture, pictureWidth, height, from, 0, x, y, width, height, ARGB.white(alpha));
	}

	/** An empty inventory slot. */
	static void drawSlot(final GuiGraphicsExtractor graphics, final int x, final int y) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT, x, y, SLOT_SIZE, SLOT_SIZE);
	}
}
