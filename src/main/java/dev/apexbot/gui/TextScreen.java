package dev.apexbot.gui;

import dev.apexbot.gui.TextList.Paragraph;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Text to read, such as what is in a move. */
final class TextScreen extends MenuScreen {
	private static final int INDENT = 8;

	private final TextList text = new TextList();

	/** Some lines under a heading. */
	record Section(String heading, List<String> lines) {
	}

	TextScreen(final MenuScreen lastScreen, final String title, final List<Section> sections) {
		super(lastScreen.page, lastScreen, title);
		List<Paragraph> paragraphs = new ArrayList<>();
		for (Section section : sections) {
			if (!paragraphs.isEmpty()) {
				paragraphs.add(Paragraph.EMPTY);
			}

			paragraphs.add(new Paragraph(Component.literal(section.heading), Box.WHITE, 0));
			section.lines.forEach(line -> paragraphs.add(new Paragraph(Component.literal(line), Box.GRAY, INDENT)));
		}

		this.text.show(paragraphs);
	}

	@Override
	void fill() {
		this.addFrame();
		this.layout.addToContents(this.text);
	}

	@Override
	protected void repositionElements() {
		this.text.place(this.width, this.layout.getContentHeight(), this.layout.getHeaderHeight());
		super.repositionElements();
	}
}
