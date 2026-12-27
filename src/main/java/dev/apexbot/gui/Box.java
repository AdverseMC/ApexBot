package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** One thing on a {@link BoxesPage}, with three dots in the corner to edit it. */
abstract class Box extends DrawnButton {
	static final int WHITE = -1;
	static final int GRAY = -6250336;
	/** Of the corner with the dots. */
	static final int DOTS_SIZE = 16;
	private static final int DOT_SIZE = 2;

	private final @Nullable String editText;

	/** @param editText shown when the mouse is over the dots. Null for a box without them */
	Box(final int width, final int height, final String name, final @Nullable String editText) {
		super(width, height, Component.literal(name));
		this.editText = editText;
	}

	/** After a click on the box. */
	abstract void open();

	/** After a click on the dots. */
	abstract void edit();

	/** The text itself if there is room for it. */
	static String shorten(final String text, final int width) {
		Font font = Minecraft.getInstance().font;
		return font.width(text) <= width ? text : font.plainSubstrByWidth(text, width - font.width("...")) + "...";
	}

	private boolean isOverDots(final double x, final double y) {
		return this.editText != null && this.isMouseOver(x, y) && x >= this.getRight() - DOTS_SIZE && y < this.getY() + DOTS_SIZE;
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		if (input instanceof MouseButtonEvent click && this.isOverDots(click.x(), click.y())) {
			this.edit();
		} else {
			this.open();
		}
	}

	/** Everything but the dots. */
	abstract void drawContents(GuiGraphicsExtractor graphics, Font font);

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		this.drawContents(graphics, Minecraft.getInstance().font);
		if (this.editText == null) {
			return;
		}

		boolean isOverDots = this.isHovered() && this.isOverDots(mouseX, mouseY);
		// The character for this is tiny in Minecraft's font
		int x = this.getRight() - (DOTS_SIZE + DOT_SIZE) / 2;
		for (int i = 0; i < 3; i++) {
			int y = this.getY() + 4 + i * 2 * DOT_SIZE;
			graphics.fill(x, y, x + DOT_SIZE, y + DOT_SIZE, isOverDots ? WHITE : GRAY);
		}

		if (isOverDots) {
			graphics.setTooltipForNextFrame(Component.literal(this.editText), mouseX, mouseY);
		}
	}
}