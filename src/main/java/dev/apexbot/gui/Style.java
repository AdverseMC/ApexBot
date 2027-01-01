package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/** The look of the menu: obsidian and gold, like the icon of the mod. Every color and every shape that is used more than once is here. */
final class Style {
	static final int WHITE = 0xFFFFFFFF;
	static final int BLACK = 0xFF000000;
	static final int GOLD = 0xFFFFC933;
	static final int DARK_GOLD = 0xFF8A5A12;
	/** What everything is on. */
	static final int INK = 0xFF14101C;
	/** Less important text. */
	static final int LILAC = 0xFFA99FC0;
	/** Longer text. */
	static final int PALE = 0xFFE6E0F2;
	/** Text on what is off or cannot be used. */
	static final int DULL = 0xFF756C8A;
	static final int ON_GOLD = 0xFF3A2004;
	/** Something good, such as how far a build is. */
	static final int GREEN = 0xFF55DD66;
	private static final int BORDER = 0xFF40355A;
	/** Behind whatever is selected. */
	private static final int SELECTED = 0x29FFC933;

	private static final Identifier OBSIDIAN = Identifier.withDefaultNamespace("textures/block/obsidian.png");
	private static final int OBSIDIAN_SIZE = 16;
	private static final int OBSIDIAN_SHADE = 0x730A0612;
	private static final int CORNER = 6;
	/** Of text. */
	static final int LINE_HEIGHT = 10;
	/** Of the black and the golden line around the window. */
	static final int FRAME = 2;

	static final int TOGGLE_WIDTH = 26;
	static final int TOGGLE_HEIGHT = 12;
	private static final int KNOB_WIDTH = 11;
	private static final int BAR_WIDTH = 4;
	static final int SLOT_SIZE = 18;
	/** Beside the icon. */
	private static final int ENTRY_LEFT = 26;
	static final int PROGRESS_HEIGHT = 7;
	static final int TICK_SIZE = 12;
	/** Minecraft's sliders count from the middle of a handle of this width. */
	private static final int HANDLE_WIDTH = 8;

	private Style() {
	}

	/** @param share how much there is of the second color, from 0 to 1 */
	static int mix(final int one, final int other, final double share) {
		int color = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			color |= (int)Math.round((one >>> shift & 255) * (1.0 - share) + (other >>> shift & 255) * share) << shift;
		}

		return color;
	}

	/** @param strength from 0 to 1 */
	static int fade(final int color, final double strength) {
		return (int)Math.round((color >>> 24) * strength) << 24 | color & 0xFFFFFF;
	}

	private static void box(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final int color) {
		graphics.fill(x, y, x + width, y + height, color);
	}

	/** Makes the game behind the menu darker. @param strength from 0 to 1 */
	static void dim(final GuiGraphicsExtractor graphics, final int width, final int height, final double strength) {
		box(graphics, 0, 0, width, height, fade(0x73080410, Math.clamp(strength, 0.0, 1.0)));
	}

	/** The window of the menu, with obsidian at the top. */
	static void window(final GuiGraphicsExtractor graphics, final ScreenRectangle window, final int headerHeight) {
		int x = window.left();
		int y = window.top();
		box(graphics, x - 2, y - 2, window.width() + 4, window.height() + 4, BLACK);
		box(graphics, x - 1, y - 1, window.width() + 2, window.height() + 2, DARK_GOLD);
		box(graphics, x, y, window.width(), window.height(), INK);
		GuiParts.drawTiles(graphics, OBSIDIAN, OBSIDIAN_SIZE, x, y, window.width(), headerHeight - 2);
		box(graphics, x, y, window.width(), headerHeight - 2, OBSIDIAN_SHADE);
		box(graphics, x, y + headerHeight - 2, window.width(), 1, BLACK);
		box(graphics, x, y + headerHeight - 1, window.width(), 1, DARK_GOLD);
	}

	/** The golden corners. Call this after everything that touches the frame. */
	static void corners(final GuiGraphicsExtractor graphics, final ScreenRectangle window) {
		for (int x : new int[] {window.left() - FRAME, window.right() + FRAME - CORNER}) {
			for (int y : new int[] {window.top() - FRAME, window.bottom() + FRAME - CORNER}) {
				box(graphics, x, y, CORNER, CORNER, BLACK);
				box(graphics, x + 1, y + 1, CORNER - 2, CORNER - 2, GOLD);
				box(graphics, x + 1, y + CORNER - 2, CORNER - 2, 1, DARK_GOLD);
			}
		}
	}

	/** An empty button. @param isMain whether it is the golden one that most players want */
	static void button(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final boolean isActive, final boolean isLit, final boolean isMain) {
		int fill = !isActive ? 0xFF1E182A : isMain ? isLit ? 0xFFFFDC6E : 0xFFF2B01E : isLit ? 0xFF4A3D66 : 0xFF2E2540;
		int top = !isActive ? 0xFF322A44 : isMain ? 0xFFFFE9A3 : isLit ? GOLD : 0xFF57487A;
		int bottom = !isActive ? INK : isMain ? 0xFFA8690F : 0xFF1C1628;
		box(graphics, x, y, width, height, BLACK);
		box(graphics, x + 1, y + 1, width - 2, height - 2, fill);
		box(graphics, x + 1, y + 1, width - 2, 1, top);
		box(graphics, x + 1, y + height - 3, width - 2, 2, bottom);
	}

	/** What rows, cards and text are on. */
	static void panel(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final boolean isLit, final boolean isSelected) {
		box(graphics, x, y, width, height, BLACK);
		box(graphics, x + 1, y + 1, width - 2, height - 2, isLit ? 0xFF3A2F52 : 0xFF251E35);
		graphics.outline(x + 1, y + 1, width - 2, height - 2, isSelected ? GOLD : isLit ? 0xFF7A68A6 : BORDER);
	}

	static void panel(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		panel(graphics, x, y, width, height, false, false);
	}

	/** Two lines from top to bottom, between a list at the side and the rest. */
	static void divider(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		box(graphics, x, y, 1, height, BLACK);
		box(graphics, x + 1, y, width - 1, height, BORDER);
	}

	/** Behind a category, or a line of a list. @param nothing the color if it is neither selected nor lit */
	static void choice(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final boolean isSelected, final boolean isLit, final int nothing) {
		box(graphics, x, y, width, height, isSelected ? SELECTED : isLit ? 0x14FFFFFF : nothing);
	}

	/** Beside or below whatever is selected. */
	static void mark(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		box(graphics, x, y, width, height, GOLD);
	}

	/** @param knob 0 is on the left, off, and 1 on the right */
	static void toggle(final GuiGraphicsExtractor graphics, final int x, final int y, final boolean isOn, final double knob) {
		box(graphics, x, y, TOGGLE_WIDTH, TOGGLE_HEIGHT, BLACK);
		box(graphics, x + 1, y + 1, TOGGLE_WIDTH - 2, TOGGLE_HEIGHT - 2, isOn ? 0xFFB9790F : 0xFF3B3350);
		box(graphics, x + 1, y + 1, TOGGLE_WIDTH - 2, 2, isOn ? 0xFF7D4D08 : 0xFF2A243B);
		graphics.pose().pushMatrix();
		graphics.pose().translate((float)(knob * (TOGGLE_WIDTH - 2 - KNOB_WIDTH)), 0.0F);
		box(graphics, x + 1, y + 1, KNOB_WIDTH, TOGGLE_HEIGHT - 2, isOn ? 0xFFFFD968 : 0xFF8D84A3);
		box(graphics, x + 1, y + 1, KNOB_WIDTH, 1, isOn ? 0xFFFFF3C4 : 0xFFB9B1CB);
		box(graphics, x + 1, y + TOGGLE_HEIGHT - 3, KNOB_WIDTH, 2, isOn ? 0xFFC98A18 : 0xFF655C7C);
		graphics.pose().popMatrix();
	}

	/** Around the chosen value of a {@link ScrollWheel}. */
	static void wheelBox(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		box(graphics, x - 1, y - 1, width + 2, height + 2, BLACK);
		box(graphics, x, y, width, height, 0xFF3A2B14);
		graphics.outline(x, y, width, height, GOLD);
	}

	/** Shows that something opens downwards. */
	static void arrow(final GuiGraphicsExtractor graphics, final int x, final int y) {
		for (int i = 0; i < 4; i++) {
			box(graphics, x + i, y + i, 7 - 2 * i, 1, GOLD);
		}
	}

	/** Behind text that somebody can type. */
	static void field(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final boolean isFocused) {
		box(graphics, x, y, width, height, BLACK);
		graphics.outline(x + 1, y + 1, width - 2, height - 2, isFocused ? GOLD : BORDER);
	}

	/** An empty place for an item. */
	static void slot(final GuiGraphicsExtractor graphics, final int x, final int y, final boolean isLit) {
		box(graphics, x, y, SLOT_SIZE, SLOT_SIZE, isLit ? GOLD : BORDER);
		box(graphics, x, y, SLOT_SIZE - 1, SLOT_SIZE - 1, isLit ? GOLD : BLACK);
		box(graphics, x + 1, y + 1, SLOT_SIZE - 2, SLOT_SIZE - 2, isLit ? 0xFF3A2F52 : 0xFF1A1425);
	}

	/** @param share how much of it is filled, from 0 to 1 */
	static void progress(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final double share, final int color) {
		int filled = (int)Math.round((width - 2) * Math.clamp(share, 0.0, 1.0));
		box(graphics, x, y, width, PROGRESS_HEIGHT, BLACK);
		box(graphics, x + 1, y + 1, filled, PROGRESS_HEIGHT - 2, color);
		box(graphics, x + 1, y + 1, filled, 1, 0x66FFFFFF);
	}

	/** A box that can have a tick in it. */
	static void tick(final GuiGraphicsExtractor graphics, final int x, final int y, final boolean isTicked, final boolean isLit) {
		field(graphics, x, y, TICK_SIZE, TICK_SIZE, isLit);
		for (int i = 0; isTicked && i < 7; i++) {
			box(graphics, x + 3 + i, y + (i < 2 ? 5 + i : 9 - i), 1, 2, GOLD);
		}
	}

	/** @param value where the handle is, from 0 to 1 */
	static void slider(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height, final double value, final boolean isLit) {
		int middle = y + height / 2;
		int handle = x + 1 + (int)(Math.clamp(value, 0.0, 1.0) * (width - HANDLE_WIDTH));
		box(graphics, x, middle - 2, width, 5, BLACK);
		box(graphics, x + 1, middle - 1, width - 2, 3, 0xFF3B3350);
		box(graphics, x + 1, middle - 1, handle - x, 3, 0xFFB9790F);
		box(graphics, handle, middle - 5, 6, 11, isLit ? WHITE : BLACK);
		box(graphics, handle + 1, middle - 4, 4, 9, 0xFFFFD968);
		box(graphics, handle + 1, middle + 3, 4, 2, 0xFFC98A18);
	}

	/** Breaks it into lines. @param maxLines the rest is left out @return how many lines there are */
	static int text(final GuiGraphicsExtractor graphics, final Component text, final int x, final int y, final int width, final int maxLines, final int color) {
		Font font = Minecraft.getInstance().font;
		List<FormattedCharSequence> lines = font.split(text, width);
		int shown = Math.min(lines.size(), Math.max(maxLines, 0));
		for (int i = 0; i < shown; i++) {
			graphics.text(font, lines.get(i), x, y + i * LINE_HEIGHT, color);
		}

		return shown;
	}

	/** What is on a box in a list: an icon, a name, and below it what it is about. @param width without what is at the right */
	static void entry(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final ItemStack icon, final String name, final String text, final boolean isOff) {
		Font font = Minecraft.getInstance().font;
		int room = width - ENTRY_LEFT - 4;
		graphics.item(icon, x + 5, y + 3);
		graphics.text(font, Box.shorten(name, room), x + ENTRY_LEFT, y + 3, isOff ? LILAC : WHITE);
		graphics.text(font, Box.shorten(text, room), x + ENTRY_LEFT, y + 12, isOff ? DULL : LILAC);
	}

	/** @param top where the part that moves starts */
	static void scrollbar(final GuiGraphicsExtractor graphics, final int x, final int y, final int height, final int top, final int length) {
		box(graphics, x, y, BAR_WIDTH, height, BLACK);
		box(graphics, x, top, BAR_WIDTH, length, DARK_GOLD);
		box(graphics, x, top, BAR_WIDTH - 1, length - 1, 0xFFC98A18);
	}
}
