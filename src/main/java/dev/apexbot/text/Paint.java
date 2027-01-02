package dev.apexbot.text;

import java.util.Collection;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * The colors of everything the mod says. Messages are put together as ordinary strings, in which {@link #name}, {@link #value} and so on mark what
 * something is. {@link #text} turns that into a message. To change a color, change it here.
 */
public final class Paint {
	/** Something was done. */
	public static final ChatFormatting DONE = ChatFormatting.GREEN;
	/** The answer to a question. */
	public static final ChatFormatting PLAIN = ChatFormatting.WHITE;
	private static final ChatFormatting TITLE = ChatFormatting.YELLOW;
	private static final ChatFormatting NAME = ChatFormatting.AQUA;
	private static final ChatFormatting VALUE = ChatFormatting.YELLOW;
	private static final ChatFormatting YES = ChatFormatting.GREEN;
	private static final ChatFormatting NO = ChatFormatting.RED;
	private static final ChatFormatting CAUTION = ChatFormatting.YELLOW;
	private static final ChatFormatting NOTE = ChatFormatting.GRAY;
	private static final ChatFormatting COMMAND = ChatFormatting.GOLD;

	private Paint() {
	}

	/** The red heart behind health, above heads and in hit reports. */
	public static MutableComponent heart() {
		return Component.literal("\u2764").withStyle(ChatFormatting.RED);
	}

	/** Marks a heading. */
	public static String title(final String text) {
		return mark(TITLE, text);
	}

	/** Marks the name of a player, bot, team, kit, gamerule... */
	public static String name(final String text) {
		return mark(NAME, text);
	}

	/** Marks several names, with commas in between. */
	public static String names(final Collection<String> names) {
		return names.stream().map(Paint::name).collect(Collectors.joining(", "));
	}

	/** Marks what something is set to: green for true, red for false. */
	public static String value(final Object value) {
		String text = String.valueOf(value);
		return mark(switch (text) {
			case "true", "on" -> YES;
			case "false", "off" -> NO;
			default -> VALUE;
		}, text);
	}

	/** Marks something good. */
	public static String yes(final String text) {
		return mark(YES, text);
	}

	/** Marks something that went wrong. */
	public static String warning(final String text) {
		return mark(NO, text);
	}

	/** Marks something to be careful about. */
	public static String caution(final String text) {
		return mark(CAUTION, text);
	}

	/** Marks something less important. */
	public static String note(final String text) {
		return mark(NOTE, text);
	}

	/** Marks a command to type. */
	public static String command(final String text) {
		return mark(COMMAND, text);
	}

	private static String mark(final ChatFormatting color, final String text) {
		return color + text + ChatFormatting.RESET;
	}

	/** @param base the color of everything that is not marked */
	public static MutableComponent text(final String marked, final ChatFormatting base) {
		MutableComponent result = Component.empty().withStyle(base);
		Style style = Style.EMPTY;
		int from = 0;
		for (int i = 0; i + 1 < marked.length(); i++) {
			ChatFormatting color = marked.charAt(i) == ChatFormatting.PREFIX_CODE ? ChatFormatting.getByCode(marked.charAt(i + 1)) : null;
			if (color != null) {
				append(result, marked.substring(from, i), style);
				style = color == ChatFormatting.RESET ? Style.EMPTY : Style.EMPTY.withColor(color);
				from = i + 2;
				i++;
			}
		}

		append(result, marked.substring(from), style);
		return result;
	}

	private static void append(final MutableComponent result, final String text, final Style style) {
		if (!text.isEmpty()) {
			result.append(Component.literal(text).withStyle(style));
		}
	}
}
