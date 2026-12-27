package dev.apexbot.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** One of several choices next to each other. Those that are not chosen look like a disabled button, but can be clicked to choose them instead. */
final class ChoiceButton extends DrawnButton {
	private static final int HEIGHT = 20;
	private static final int WHITE = -1;
	/** As on a disabled button. */
	private static final int GRAY = -6250336;

	private final Tooltip explanation;
	private final Runnable choosing;
	private boolean isGray;

	ChoiceButton(final String name, final String explanation, final Runnable choosing) {
		super(0, HEIGHT, Component.literal(name));
		this.explanation = Tooltip.create(Component.literal(explanation));
		this.choosing = choosing;
		this.setOverrideRenderHighlightedSprite(this::isLit);
		this.setUsable(true);
	}

	void setGray(final boolean gray) {
		this.isGray = gray;
	}

	/** Not while something else covers it, or it would get the clicks. */
	void setUsable(final boolean isUsable) {
		this.active = isUsable;
		this.setTooltip(isUsable ? this.explanation : null);
	}

	/** After a click, the button keeps the focus, but only with the keyboard does that say where one is. */
	private boolean isLit() {
		return this.active && (this.isHovered() || this.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard());
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.choosing.run();
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		boolean isUsable = this.active;
		boolean isLit = this.isLit();
		// Minecraft chooses the texture by this
		this.active = !this.isGray || isLit;
		super.drawBackground(graphics);
		this.active = isUsable;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		graphics.centeredText(Minecraft.getInstance().font, this.getMessage(), this.getX() + this.getWidth() / 2, this.getY() + (HEIGHT - 8) / 2, this.isGray && !this.isLit() ? GRAY : WHITE);
	}
}
