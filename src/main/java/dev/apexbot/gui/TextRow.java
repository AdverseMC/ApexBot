package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Text in the middle of a list, such as a heading. */
final class TextRow extends DrawnList.Row {
	private static final int LINE_HEIGHT = 10;
	private static final int WHITE = -1;

	private final Font font;
	private final List<FormattedCharSequence> lines;
	private final int top;

	/**
	 * @param width where to break it into lines
	 * @param top how far down in the row it starts
	 */
	TextRow(final Font font, final Component text, final int width, final int top) {
		this.font = font;
		this.lines = font.split(text, width);
		this.top = top;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
		for (int i = 0; i < this.lines.size(); i++) {
			graphics.centeredText(this.font, this.lines.get(i), this.getContentXMiddle(), this.getContentY() + this.top + i * LINE_HEIGHT, WHITE);
		}
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return List.of();
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return List.of();
	}
}
