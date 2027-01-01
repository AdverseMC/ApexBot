package dev.apexbot.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** One of many things in a {@link WidgetGrid}. The selected one has a golden frame. */
abstract class Box extends DrawnButton {
	private final BooleanSupplier isSelected;
	private final Runnable selecting;

	/** @param selecting after a click */
	Box(final int width, final int height, final String name, final BooleanSupplier isSelected, final Runnable selecting) {
		super(width, height, Component.literal(name));
		this.isSelected = isSelected;
		this.selecting = selecting;
	}

	/** The text itself if there is room for it. */
	static String shorten(final String text, final int width) {
		Font font = Minecraft.getInstance().font;
		return font.width(text) <= width ? text : font.plainSubstrByWidth(text, Math.max(width - font.width("..."), 0)) + "...";
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.selecting.run();
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isLit(), this.isSelected.getAsBoolean());
	}

	/** @param top from the top of the box */
	final void drawName(final GuiGraphicsExtractor graphics, final int top) {
		String name = shorten(this.getMessage().getString(), this.getWidth() - 6);
		graphics.centeredText(Minecraft.getInstance().font, name, this.getX() + this.getWidth() / 2, this.getY() + top, this.isSelected.getAsBoolean() ? Style.GOLD : Style.WHITE);
	}
}
