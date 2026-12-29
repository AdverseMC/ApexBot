package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Progress;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** One build on the {@link BuildsPage}: its icon and name, and how big it is, or how far the bots are. */
final class BuildBox extends IconBox {
	static final int HEIGHT = 62;
	private static final int ICON_TOP = 3;
	private static final int SIZE_TOP = 49;
	private static final int BAR_MARGIN = 6;

	private Entry build;

	BuildBox(final BuildsPage page, final Entry build) {
		super(HEIGHT, build.name(), icon(build), () -> page.openBuild(build.name()), "Edit this build", () -> page.editBuild(build.name()));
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

	/** Takes over what has changed. @return false if it needs a new box */
	boolean show(final Entry now) {
		if (!now.name().equals(this.build.name()) || !now.icon().equals(this.build.icon()) || !now.problem().equals(this.build.problem())) {
			return false;
		}

		if (!now.equals(this.build)) {
			this.build = now;
			this.explain();
		}

		return true;
	}

	private void explain() {
		if (this.build.problem().isPresent()) {
			this.warn("This build cannot be used: " + this.build.problem().get());
			return;
		}

		String text = this.build.size().isEmpty() ? "The server is still reading this build" : this.build.size() + ", " + String.format(Locale.ROOT, "%,d", this.build.blocks()) + " blocks";
		this.setTooltip(Tooltip.create(Component.literal((this.isNameWhole() ? "" : this.build.name() + "\n") + text + this.build.progress().map(progress -> "\n" + describe(progress)).orElse(""))));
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

	@Override
	void drawIcon(final GuiGraphicsExtractor graphics) {
		BuildIcon.draw(graphics, this.build, this.getX() + (WIDTH - BuildIcon.WIDTH) / 2, this.getY() + ICON_TOP);
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Font font) {
		super.drawContents(graphics, font);
		if (this.build.progress().isPresent()) {
			ProgressBar.draw(graphics, this.getX() + BAR_MARGIN, this.getY() + SIZE_TOP + 1, WIDTH - 2 * BAR_MARGIN, this.build.progress().get());
		} else if (this.build.problem().isEmpty()) {
			graphics.centeredText(font, this.build.size().isEmpty() ? "reading..." : shorten(this.build.size(), WIDTH - 4), this.getX() + WIDTH / 2, this.getY() + SIZE_TOP, GRAY);
		}
	}
}
