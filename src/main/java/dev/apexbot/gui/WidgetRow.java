package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;

/** Widgets of the same width next to each other in a list. */
final class WidgetRow extends DrawnList.Row {
	static final int GAP = 3;

	private final List<? extends AbstractWidget> widgets;
	private final int cellWidth;
	private final int left;
	private int visibleHeight = Integer.MAX_VALUE;

	/** @param left how much is free before the first one */
	WidgetRow(final List<? extends AbstractWidget> widgets, final int cellWidth, final int left) {
		this.widgets = widgets;
		this.cellWidth = cellWidth;
		this.left = left;
	}

	/** Hides everything further down, for a row that is only partly open. */
	void cutOffAt(final int height) {
		this.visibleHeight = height;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		boolean isCut = this.visibleHeight != Integer.MAX_VALUE;
		if (isCut) {
			graphics.enableScissor(this.getContentX(), this.getContentY(), this.getContentX() + this.getWidth(), this.getContentY() + this.visibleHeight);
		}

		int x = this.getContentX() + this.left;
		for (AbstractWidget widget : this.widgets) {
			widget.setPosition(x, this.getContentY());
			drawing.accept(widget);
			x += this.cellWidth + GAP;
		}

		if (isCut) {
			graphics.disableScissor();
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
