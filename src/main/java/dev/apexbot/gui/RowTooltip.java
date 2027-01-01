package dev.apexbot.gui;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.joml.Vector2i;
import org.jspecify.annotations.Nullable;

/** A long explanation of a row, which would be in the way if it came at once. So it waits until the mouse stays there, and leaves the row itself free. */
final class RowTooltip {
	static final int WIDTH = 240;
	private static final long WAITING_MILLIS = 500L;
	private static final int GAP = 6;

	private @Nullable Object current;
	private long since;

	/**
	 * Call this in every frame.
	 *
	 * @param row the one the mouse or the keyboard is on, or null
	 * @param place where that is
	 */
	void draw(final GuiGraphicsExtractor graphics, final @Nullable Object row, final ScreenRectangle place, final Supplier<List<FormattedCharSequence>> lines, final int mouseX, final int mouseY) {
		if (row != this.current) {
			this.current = row;
			this.since = Util.getMillis();
		} else if (row != null && Util.getMillis() - this.since > WAITING_MILLIS) {
			graphics.setTooltipForNextFrame(Minecraft.getInstance().font, lines.get(), (screenWidth, screenHeight, x, y, width, height) -> {
				// Below the row if there is room
				int below = place.bottom() + GAP;
				int top = below + height + GAP <= screenHeight ? below : Math.max(place.top() - height - GAP, GAP);
				int left = place.left() + (place.width() - width) / 2;
				return new Vector2i(Math.clamp(left, GAP, Math.max(screenWidth - width - GAP, GAP)), top);
			}, mouseX, mouseY, true);
		}
	}
}
