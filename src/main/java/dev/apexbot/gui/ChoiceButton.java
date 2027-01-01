package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** One of several choices next to each other. The chosen one is golden. */
final class ChoiceButton extends DrawnButton {
	private final Runnable choosing;
	private boolean isChosen;

	ChoiceButton(final String name, final int width, final String explanation, final Runnable choosing) {
		super(width, MenuButton.HEIGHT, Component.literal(name));
		this.choosing = choosing;
		this.setTooltip(Tooltip.create(Component.literal(explanation)));
	}

	void setChosen(final boolean isChosenNow) {
		this.isChosen = isChosenNow;
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.choosing.run();
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.active, this.isLit(), this.isChosen);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		MenuButton.drawText(graphics, this, this.isChosen);
	}
}
