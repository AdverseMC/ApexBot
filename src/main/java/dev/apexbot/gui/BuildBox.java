package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Progress;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One build on the {@link BuildsPage}: what it looks like, its name, and how far the bots are. */
final class BuildBox extends Box {
	static final int WIDTH = 83;
	static final int HEIGHT = 74;
	private static final int PICTURE_WIDTH = 65;
	private static final int PICTURE_HEIGHT = 50;
	private static final int PICTURE_TOP = 5;
	private static final int BAR_TOP = 50;
	private static final int BAR_MARGIN = 8;
	private static final int NAME_TOP = 61;

	private Entry build;

	BuildBox(final Entry build, final BooleanSupplier isSelected, final Runnable selecting) {
		super(WIDTH, HEIGHT, build.title(), isSelected, selecting);
		this.build = build;
		this.explain();
	}

	/** Nothing as long as the server is still reading it. */
	static ItemStack icon(final Entry build) {
		return build.icon().isEmpty() && build.problem().isEmpty() ? ItemStack.EMPTY : BigIcon.item(build.icon(), build.problem());
	}

	Entry build() {
		return this.build;
	}

	/** Takes over what has changed about the same build. */
	void show(final Entry now) {
		if (!now.equals(this.build)) {
			this.build = now;
			this.explain();
		}
	}

	private void explain() {
		if (this.build.problem().isPresent()) {
			this.setTooltip(Tooltip.create(SettingText.warning("This build cannot be used: " + this.build.problem().get())));
			return;
		}

		String text = this.build.size().isEmpty() ? "The server is still reading this build" : this.build.size() + ", " + String.format(Locale.ROOT, "%,d", this.build.blocks()) + " blocks";
		this.setTooltip(Tooltip.create(Component.literal(this.build.title() + "\n" + text + this.build.progress().map(progress -> "\n" + describe(progress)).orElse(""))));
	}

	/** Such as "72 %, 20 bots", and below that "115 of 412 blocks left". */
	private static String describe(final Progress progress) {
		return progress.percent() + " %, " + bots(progress) + "\n" + left(progress);
	}

	static String left(final Progress progress) {
		return String.format(Locale.ROOT, "%,d of %,d blocks left", progress.left(), progress.all());
	}

	static String bots(final Progress progress) {
		return progress.bots() == 0 ? "bots are on their way" : progress.bots() == 1 ? "1 bot" : progress.bots() + " bots";
	}

	static void drawProgress(final GuiGraphicsExtractor graphics, final Progress progress, final int x, final int y, final int width) {
		Style.progress(graphics, x, y, width, progress.all() == 0 ? 1.0 : (double)progress.done() / progress.all(), Style.GREEN);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		BuildIcon.draw(graphics, this.build, this.getX() + (this.getWidth() - PICTURE_WIDTH) / 2, this.getY() + PICTURE_TOP, PICTURE_WIDTH, PICTURE_HEIGHT);
		this.build.progress().ifPresent(progress -> drawProgress(graphics, progress, this.getX() + BAR_MARGIN, this.getY() + BAR_TOP, this.getWidth() - 2 * BAR_MARGIN));
		this.drawName(graphics, NAME_TOP);
	}
}
