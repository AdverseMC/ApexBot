package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen that is drawn in the same way on every Minecraft version. Since 26.4, the graphics know the mouse position. */
abstract class DrawnScreen extends Screen {
	DrawnScreen(final Component title) {
		super(title);
	}

	/**
	 * @param widgets draws all those added as renderable
	 * @param drawing draws any other widget
	 */
	abstract void draw(GuiGraphicsExtractor graphics, Runnable widgets, Consumer<AbstractWidget> drawing);

	/** @param background draws Minecraft's own */
	abstract void drawBackground(GuiGraphicsExtractor graphics, Runnable background);

	/** Draws it while it is no longer the one on the screen. */
	final void drawAgain(final GuiGraphicsExtractor graphics) {
		this.extractRenderState(graphics);
	}

	@Override
	public final void extractRenderState(final GuiGraphicsExtractor graphics) {
		this.draw(graphics, () -> super.extractRenderState(graphics), widget -> widget.extractRenderState(graphics));
	}

	@Override
	public final void extractBackground(final GuiGraphicsExtractor graphics) {
		this.drawBackground(graphics, () -> super.extractBackground(graphics));
	}
}
