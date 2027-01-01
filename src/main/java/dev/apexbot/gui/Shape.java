package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.CommonComponents;

/** Something of the {@link Style} that other widgets are on or beside. */
final class Shape extends DrawnWidget {
	private final Drawing drawing;

	interface Drawing {
		void draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height);
	}

	Shape(final Drawing drawing) {
		super(0, 0, CommonComponents.EMPTY);
		this.drawing = drawing;
	}

	void place(final int x, final int y, final int width, final int height) {
		this.setPosition(x, y);
		this.setSize(width, height);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		this.drawing.draw(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight());
	}
}
