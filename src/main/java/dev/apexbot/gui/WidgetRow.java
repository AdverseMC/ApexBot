package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;

/** Widgets of the same width next to each other in a list. */
final class WidgetRow extends DrawnList.Row {
	static final int GAP = 4;

	private final List<? extends AbstractWidget> widgets;
	private final int cellWidth;
	private final boolean isCentered;

	/** @param isCentered whether a row that is not full is in the middle */
	WidgetRow(final List<? extends AbstractWidget> widgets, final int cellWidth, final boolean isCentered) {
		this.widgets = widgets;
		this.cellWidth = cellWidth;
		this.isCentered = isCentered;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		int x = this.isCentered ? this.getContentXMiddle() - (this.widgets.size() * (this.cellWidth + GAP) - GAP) / 2 : this.getContentX();
		for (AbstractWidget widget : this.widgets) {
			widget.setPosition(x, this.getContentY());
			drawing.accept(widget);
			x += this.cellWidth + GAP;
		}
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return this.widgets;
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return this.widgets;
	}
}
