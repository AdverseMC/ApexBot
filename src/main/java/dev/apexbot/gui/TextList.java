package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Text to read, which scrolls if it is long. */
final class TextList extends DrawnList {
	private static final int LINE_HEIGHT = 12;
	private static final int MAX_WIDTH = 340;
	private static final int MARGIN = 30;

	private List<Paragraph> paragraphs = List.of();

	/** @param indent how far it is from the left side */
	record Paragraph(Component text, int color, int indent) {
		static final Paragraph EMPTY = new Paragraph(CommonComponents.EMPTY, Box.WHITE, 0);
	}

	TextList() {
		super(Minecraft.getInstance(), 0, 0, 0, LINE_HEIGHT);
	}

	/** Stays where it is scrolled to, as far as that is still possible. */
	void show(final List<Paragraph> newParagraphs) {
		this.paragraphs = newParagraphs;
		this.arrange();
	}

	void place(final int width, final int height, final int y) {
		this.updateSizeAndPosition(width, height, y);
		this.arrange();
	}

	/** Breaks what is too long into lines. */
	private void arrange() {
		double scroll = this.scrollAmount();
		Font font = Minecraft.getInstance().font;
		this.clearEntries();
		for (Paragraph paragraph : this.paragraphs) {
			if (paragraph.text.getString().isEmpty()) {
				this.addEntry(new Line(FormattedCharSequence.EMPTY, paragraph));
			}

			font.split(paragraph.text, Math.max(this.getRowWidth() - paragraph.indent - 8, 1)).forEach(line -> this.addEntry(new Line(line, paragraph)));
		}

		this.setScrollAmount(scroll);
	}

	@Override
	public int getRowWidth() {
		return Math.min(MAX_WIDTH, this.width - 2 * MARGIN);
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		// There is nothing more to say
	}

	private static final class Line extends DrawnList.Row {
		private final FormattedCharSequence text;
		private final Paragraph paragraph;

		private Line(final FormattedCharSequence text, final Paragraph paragraph) {
			this.text = text;
			this.paragraph = paragraph;
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			graphics.text(Minecraft.getInstance().font, this.text, this.getContentX() + this.paragraph.indent, this.getContentY(), this.paragraph.color);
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
}
