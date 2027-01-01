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
final class TextList extends PageList {
	private static final int LINE_HEIGHT = 12;
	private static final int DOT_SIZE = 4;
	/** From a dot to its text. */
	private static final int DOT_LEFT = 10;

	private List<Paragraph> paragraphs = List.of();

	/**
	 * @param indent how far it is from the left side
	 * @param isPoint whether it has a golden dot in front of it
	 */
	record Paragraph(Component text, int color, int indent, boolean isPoint) {
		static final Paragraph EMPTY = new Paragraph(CommonComponents.EMPTY, Style.PALE, 0);

		Paragraph(final Component text, final int color, final int indent) {
			this(text, color, indent, false);
		}
	}

	TextList() {
		super(LINE_HEIGHT);
	}

	void show(final List<Paragraph> newParagraphs) {
		this.paragraphs = newParagraphs;
		this.arrange();
	}

	/** Breaks what is too long into lines. */
	@Override
	void fill() {
		Font font = Minecraft.getInstance().font;
		for (Paragraph paragraph : this.paragraphs) {
			if (paragraph.text.getString().isEmpty()) {
				this.addEntry(new Line(FormattedCharSequence.EMPTY, paragraph, false));
			}

			boolean isFirst = true;
			for (FormattedCharSequence line : font.split(paragraph.text, Math.max(this.rowWidth() - paragraph.indent, 1))) {
				this.addEntry(new Line(line, paragraph, isFirst && paragraph.isPoint));
				isFirst = false;
			}
		}
	}

	private static final class Line extends DrawnList.Row {
		private final FormattedCharSequence text;
		private final Paragraph paragraph;
		private final boolean hasDot;

		private Line(final FormattedCharSequence text, final Paragraph paragraph, final boolean hasDot) {
			this.text = text;
			this.paragraph = paragraph;
			this.hasDot = hasDot;
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			int x = this.getContentX() + this.paragraph.indent;
			graphics.text(Minecraft.getInstance().font, this.text, x, this.getContentY(), this.paragraph.color);
			if (this.hasDot) {
				Style.mark(graphics, x - DOT_LEFT, this.getContentY() + 2, DOT_SIZE, DOT_SIZE);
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
}
