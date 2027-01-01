package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/** Lists in the same place, one for each line of a {@link SideList}. The open one slides in from below or above, as its line is below or above the one before. */
final class ListStack {
	private final List<? extends DrawnList> lists;
	private DrawnList open;
	/** The one before, while it slides out of the way. */
	private @Nullable DrawnList old;
	/** 0 if the open one is in its place, and 1 or -1 if it is just out of sight. */
	private final Glide distance = new Glide();

	ListStack(final List<? extends DrawnList> lists) {
		this.lists = lists;
		this.open = lists.getFirst();
		this.update();
	}

	DrawnList open() {
		return this.open;
	}

	void open(final DrawnList list) {
		if (list != this.open) {
			this.old = this.open;
			this.open = list;
			this.distance.start(this.lists.indexOf(list) > this.lists.indexOf(this.old) ? 1.0 : -1.0, 0.0);
			this.update();
		}
	}

	/** The others must not get clicks. */
	private void update() {
		this.lists.forEach(list -> list.active = list == this.open);
	}

	/** @param drawing draws one of them */
	void draw(final GuiGraphicsExtractor graphics, final Consumer<? super DrawnList> drawing) {
		double now = this.distance.now();
		if (now == 0.0 || this.old == null) {
			this.old = null;
			drawing.accept(this.open);
			return;
		}

		graphics.enableScissor(this.open.getX(), this.open.getY(), this.open.getRight(), this.open.getBottom());
		this.draw(graphics, drawing, this.open, now);
		this.draw(graphics, drawing, this.old, now - Math.signum(now));
		graphics.disableScissor();
	}

	private void draw(final GuiGraphicsExtractor graphics, final Consumer<? super DrawnList> drawing, final DrawnList list, final double away) {
		graphics.pose().pushMatrix();
		graphics.pose().translate(0.0F, (float)(away * this.open.getHeight()));
		drawing.accept(list);
		graphics.pose().popMatrix();
	}
}
