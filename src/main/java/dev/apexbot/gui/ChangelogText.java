package dev.apexbot.gui;

import dev.apexbot.gui.TextList.Paragraph;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Turns the part of Markdown that changelogs use into text for a {@link TextList}: headings, lists, bold text, code, and tables as simple lines. */
final class ChangelogText {
	private static final int INDENT = 8;
	private static final Pattern HEADING = Pattern.compile("#{1,6}\\s+(.*)");
	private static final Pattern POINT = Pattern.compile("(\\s*)[-*+]\\s+(.*)");
	/** Between the heading of a table and its rows. */
	private static final Pattern TABLE_LINE = Pattern.compile("[|\\s:-]*-[|\\s:-]*");
	/** Links and pictures, of which only the text is shown. */
	private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)]\\([^)]*\\)");
	private static final Pattern MARKED = Pattern.compile("\\*\\*(.+?)\\*\\*|`([^`]+)`");

	private ChangelogText() {
	}

	/** @param title goes above it. A first heading that only names the version is left out, because the title does that too */
	static List<Paragraph> read(final String title, final String version, final String markdown) {
		List<Paragraph> paragraphs = new ArrayList<>();
		paragraphs.add(new Paragraph(Component.literal(title).withStyle(ChatFormatting.BOLD, ChatFormatting.UNDERLINE), Box.WHITE, 0));
		for (String line : markdown.lines().toList()) {
			Matcher heading = HEADING.matcher(line);
			Matcher point = POINT.matcher(line);
			if (line.isBlank() || line.startsWith("```") || TABLE_LINE.matcher(line).matches()) {
				continue;
			} else if (heading.matches()) {
				if (paragraphs.size() > 1 || !heading.group(1).endsWith(version)) {
					paragraphs.add(Paragraph.EMPTY);
					paragraphs.add(new Paragraph(marked(heading.group(1)).withStyle(ChatFormatting.BOLD), Box.WHITE, 0));
				}
			} else if (point.matches()) {
				paragraphs.add(new Paragraph(Component.literal("- ").append(marked(point.group(2))), Box.GRAY, INDENT + point.group(1).length() * INDENT / 2));
			} else if (line.startsWith("|")) {
				String cells = Arrays.stream(line.split("\\|")).map(String::strip).filter(cell -> !cell.isEmpty()).collect(Collectors.joining("  |  "));
				paragraphs.add(new Paragraph(marked(cells), Box.GRAY, INDENT));
			} else {
				paragraphs.add(new Paragraph(marked(line.strip()), Box.GRAY, 0));
			}
		}

		return paragraphs;
	}

	/** Bold text and code are white, the rest has the color of the paragraph. */
	private static MutableComponent marked(final String line) {
		String text = LINK.matcher(line).replaceAll("$1");
		MutableComponent result = Component.empty();
		Matcher marked = MARKED.matcher(text);
		int end = 0;
		while (marked.find()) {
			result.append(text.substring(end, marked.start()));
			result.append(Component.literal(marked.group(1) == null ? marked.group(2) : marked.group(1).replace("`", "")).withStyle(ChatFormatting.WHITE));
			end = marked.end();
		}

		return result.append(text.substring(end));
	}
}
