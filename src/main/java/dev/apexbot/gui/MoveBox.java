package dev.apexbot.gui;

import dev.apexbot.network.MovePackets.Entry;
import java.util.function.BooleanSupplier;
import net.minecraft.world.item.ItemStack;

/** One move on the {@link MovesPage}: its icon and name. */
final class MoveBox extends IconBox {
	MoveBox(final Entry move, final BooleanSupplier isSelected, final Runnable selecting) {
		super(move.title(), icon(move), isSelected, selecting);
		if (move.problem().isPresent()) {
			this.warn("This move cannot be used: " + move.problem().get());
		} else {
			this.explain(move.title() + "\nNeeds: " + move.items() + "\nKnown by: " + pupils(move));
		}
	}

	static ItemStack icon(final Entry move) {
		return BigIcon.item(move.icon(), move.problem());
	}

	/** Such as "3 bots". */
	static String pupils(final Entry move) {
		return move.pupils() == 0 ? "nobody" : move.pupils() == 1 ? "1 bot" : move.pupils() + " bots";
	}
}
