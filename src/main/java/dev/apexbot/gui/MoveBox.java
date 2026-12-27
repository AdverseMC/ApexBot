package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Entry;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One move on the {@link MovesPage}: its icon, name and length. */
final class MoveBox extends IconBox {
	static final int HEIGHT = 62;
	private static final int LENGTH_TOP = 49;

	private final Entry move;

	MoveBox(final Entry move, final Runnable opening, final Runnable editing) {
		super(HEIGHT, move.name(), icon(move), opening, "Edit this move", editing);
		this.move = move;
		if (move.problem().isPresent()) {
			this.warn("This move cannot be used: " + move.problem().get());
		} else {
			this.setTooltip(Tooltip.create(Component.literal(
				(this.isNameWhole() ? "" : move.name() + "\n") + "Needs: " + move.items() + "\nKnown by: " + (move.pupils() == 0 ? "nobody" : move.pupils() == 1 ? "1 bot" : move.pupils() + " bots")
			)));
		}
	}

	static ItemStack icon(final Entry move) {
		return BigIcon.item(move.icon(), move.problem());
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Font font) {
		super.drawContents(graphics, font);
		if (this.move.problem().isEmpty()) {
			graphics.centeredText(font, String.format(Locale.ROOT, "%.1f s", this.move.seconds()), this.getX() + WIDTH / 2, this.getY() + LENGTH_TOP, GRAY);
		}
	}
}