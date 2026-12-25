package dev.apexbot.ai.nav;

import java.util.Arrays;
import net.minecraft.core.BlockPos;

/**
 * A way found by {@link PathFinder}: the cells to go through, as packed {@link BlockPos}.
 *
 * @param start where it begins. Not one of the cells
 * @param jumps for each cell, whether the bot gets there by a jump instead of walking
 * @param complete whether it ends where the target can be hit. If not, it only leads as close as possible
 * @param searchedAll whether there really is no better way. If not, the search ran out of time
 */
public record Path(long start, long[] cells, boolean[] jumps, boolean complete, boolean searchedAll) {
	public int length() {
		return this.cells.length;
	}

	/** Where the bot stands before it goes on to that cell. */
	long before(final int index) {
		return index == 0 ? this.start : this.cells[index - 1];
	}

	long end() {
		return this.before(this.cells.length);
	}

	boolean isJump(final int index) {
		return index < this.cells.length && this.jumps[index];
	}

	/** The cells from there to the next jump, which walking and climbing alone can manage. */
	long[] walkFrom(final int index) {
		int end = index;
		while (end < this.cells.length && !this.jumps[end]) {
			end++;
		}

		return Arrays.copyOfRange(this.cells, index, end);
	}
}
