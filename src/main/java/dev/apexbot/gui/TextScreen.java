package dev.apexbot.gui;

import dev.apexbot.gui.TextList.Paragraph;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Text to read, such as what is in a move. */
final class TextScreen extends LayoutScreen {
	private static final int INDENT = 8;
	private static final int PADDING = 8;

	private final TextList text = new TextList();
	private final Shape panel = new Shape(Style::panel);

	/** Some lines under a heading. */
	record Section(String heading, List<String> lines) {
	}

	TextScreen(final Screen lastScreen, final String title, final List<Section> sections) {
		super(lastScreen, title);
		List<Paragraph> paragraphs = new ArrayList<>();
		for (Section section : sections) {
			if (!paragraphs.isEmpty()) {
				paragraphs.add(Paragraph.EMPTY);
			}

			paragraphs.add(new Paragraph(Component.literal(section.heading), Style.GOLD, 0));
			section.lines.forEach(line -> paragraphs.add(new Paragraph(Component.literal(line), Style.PALE, INDENT)));
		}

		this.text.show(paragraphs);
	}

	/** Leaves some room around the text. */
	static void place(final Shape panel, final TextList text, final ScreenRectangle area) {
		panel.place(area.left(), area.top(), area.width(), area.height());
		text.place(new ScreenRectangle(area.left() + PADDING, area.top() + PADDING, area.width() - PADDING - 4, area.height() - PADDING - 4));
	}

	@Override
	void fill() {
		this.contents.addChild(this.panel);
		this.contents.addChild(this.text);
		this.fillWith(area -> place(this.panel, this.text, area));
		this.footer.addChild(this.backButton("Back"));
	}
}
