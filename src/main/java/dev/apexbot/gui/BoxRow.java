package dev.apexbot.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;

/** A box as wide as the list, with some buttons on it at the right. */
final class BoxRow extends DrawnList.Row {
	static final int HEIGHT = 23;
	private static final int GAP = 2;
	private static final int MARGIN = 3;

	private final AbstractWidget box;
	private final List<? extends AbstractWidget> buttons;

	/** @param buttons from left to right */
	BoxRow(final AbstractWidget box, final List<? extends AbstractWidget> buttons) {
		this.box = box;
		this.buttons = buttons;
	}

	/** What the buttons need. */
	static int width(final List<? extends AbstractWidget> buttons) {
		return buttons.stream().mapToInt(button -> button.getWidth() + GAP).sum() + MARGIN;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
		this.box.setPosition(this.getContentX(), this.getContentY());
		this.box.setWidth(this.getContentRight() - this.getContentX());
		widgets.accept(this.box);
		int x = this.getContentRight() + GAP - width(this.buttons);
		for (AbstractWidget button : this.buttons) {
			button.setPosition(x, this.getContentY() + (HEIGHT - button.getHeight()) / 2);
			widgets.accept(button);
			x = button.getRight() + GAP;
		}
	}

	/** The first one gets a click. */
	private List<AbstractWidget> widgets() {
		List<AbstractWidget> all = new ArrayList<>(this.buttons);
		all.add(this.box);
		return all;
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return this.widgets();
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return this.widgets();
	}
}
