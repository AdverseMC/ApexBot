package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A box to tick, with one line of text. If that does not fit, it is only there completely when the mouse is over it. */
final class TickBox extends DrawnButton {
	static final int HEIGHT = 16;
	private static final int TEXT_LEFT = Style.TICK_SIZE + 5;

	private final Consumer<Boolean> ticking;
	private boolean isTicked;

	TickBox(final String text, final boolean isTicked, final Consumer<Boolean> ticking) {
		super(0, HEIGHT, Component.literal(text));
		this.isTicked = isTicked;
		this.ticking = ticking;
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.isTicked = !this.isTicked;
		this.ticking.accept(this.isTicked);
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.tick(graphics, this.getX(), this.getY() + 2, this.isTicked, this.isLit());
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		String text = this.getMessage().getString();
		String shown = Box.shorten(text, this.getWidth() - TEXT_LEFT);
		graphics.text(Minecraft.getInstance().font, shown, this.getX() + TEXT_LEFT, this.getY() + 4, this.isTicked ? Style.WHITE : Style.LILAC);
		if (!shown.equals(text) && this.isHovered()) {
			graphics.setTooltipForNextFrame(this.getMessage(), mouseX, mouseY);
		}
	}
}
