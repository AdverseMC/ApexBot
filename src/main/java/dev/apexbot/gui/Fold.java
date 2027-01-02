package dev.apexbot.gui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A bar with a name in a {@link WidgetGrid}. A click on it opens or closes what belongs to it, downwards. */
final class Fold extends DrawnButton {
	static final int HEIGHT = 18;
	private static final int TEXT_TOP = 5;
	private static final int ARROW_LEFT = 8;
	private static final int TEXT_LEFT = 20;
	/** Until the game is closed, by what is in them. */
	private static final Map<String, Boolean> OPEN = new HashMap<>();

	private final String key;
	private final boolean isOpenAtFirst;
	private final Glide openness = new Glide();
	private List<? extends AbstractWidget> cells = List.of();
	private String count = "";

	/** @param key under which it is remembered whether it is open */
	Fold(final String name, final String key, final boolean isOpenAtFirst) {
		super(0, HEIGHT, Component.literal(name));
		this.key = key;
		this.isOpenAtFirst = isOpenAtFirst;
		this.openness.jump(this.isOpen() ? 1.0 : 0.0);
	}

	boolean isOpen() {
		return OPEN.getOrDefault(this.key, this.isOpenAtFirst);
	}

	void setOpen(final boolean isOpen) {
		OPEN.put(this.key, isOpen);
		this.openness.go(isOpen ? 1.0 : 0.0);
	}

	/** @param newCount in words, such as "3 kits" */
	void show(final List<? extends AbstractWidget> newCells, final String newCount) {
		this.cells = newCells;
		this.count = newCount;
		if (this.openness.target() != (this.isOpen() ? 1.0 : 0.0)) {
			// The same one was clicked on another screen
			this.openness.jump(this.isOpen() ? 1.0 : 0.0);
		}
	}

	List<? extends AbstractWidget> cells() {
		return this.cells;
	}

	/** How much of it can be seen, from 0 to 1. */
	double openness() {
		return this.openness.now();
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.setOpen(!this.isOpen());
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isLit(), false);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		int x = this.getX() + ARROW_LEFT;
		int y = this.getY() + this.getHeight() / 2;
		for (int i = 0; i < 4; i++) {
			// Points down if it is open, else to the right
			if (this.isOpen()) {
				graphics.fill(x - 1 + i, y - 2 + i, x + 6 - i, y - 1 + i, Style.GOLD);
			} else {
				graphics.fill(x + i, y - 3 + i, x + 1 + i, y + 4 - i, Style.GOLD);
			}
		}

		var font = Minecraft.getInstance().font;
		graphics.text(font, this.getMessage(), this.getX() + TEXT_LEFT, this.getY() + TEXT_TOP, this.isOpen() ? Style.GOLD : Style.WHITE);
		graphics.text(font, this.count, this.getRight() - font.width(this.count) - ARROW_LEFT, this.getY() + TEXT_TOP, Style.LILAC);
	}
}
