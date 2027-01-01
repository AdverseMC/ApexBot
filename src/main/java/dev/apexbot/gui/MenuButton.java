package dev.apexbot.gui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A button with a text, in the style of the menu. */
class MenuButton extends DrawnButton {
	static final int HEIGHT = 18;

	private final Runnable action;
	private BooleanSupplier isMain = () -> false;

	MenuButton(final String text, final int width, final Runnable action) {
		super(width, HEIGHT, Component.literal(text));
		this.action = action;
	}

	/** @param explanation shown when the mouse is over it */
	MenuButton explain(final String explanation) {
		this.setTooltip(Tooltip.create(Component.literal(explanation)));
		return this;
	}

	/** @param isMainNow whether it is golden, because most players want this one next */
	MenuButton main(final BooleanSupplier isMainNow) {
		this.isMain = isMainNow;
		return this;
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.action.run();
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.button(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.active, this.isLit(), this.isMain.getAsBoolean());
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		drawText(graphics, this, this.isMain.getAsBoolean());
	}

	/** In the middle of a button. @param isGolden whether the button is, if it can be used */
	static void drawText(final GuiGraphicsExtractor graphics, final DrawnButton button, final boolean isGolden) {
		Font font = Minecraft.getInstance().font;
		boolean isDark = button.active && isGolden;
		int color = !button.active ? Style.DULL : isDark ? Style.ON_GOLD : Style.WHITE;
		int x = button.getX() + (button.getWidth() - font.width(button.getMessage())) / 2;
		// Dark text with a shadow would be hard to read
		graphics.text(font, button.getMessage(), x, button.getY() + (button.getHeight() - 8) / 2, color, !isDark);
	}
}
