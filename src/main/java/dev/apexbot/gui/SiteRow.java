package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Site;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/** One place on the {@link BuildsPage} where bots are building something: how far they are, and buttons to send more of them, send some away or stop them. */
final class SiteRow extends DrawnList.Row {
	static final int HEIGHT = 74;
	private static final int PICTURE_WIDTH = 58;
	private static final int PICTURE_HEIGHT = 44;
	private static final int LEFT = 8;
	/** Beside the picture. */
	private static final int TEXT_LEFT = 74;
	/** With less room, there is no picture. */
	private static final int WIDE = 240;
	private static final int GAP = 2;

	private final MenuButton moreButton;
	private final MenuButton fewerButton;
	private final MenuButton stopButton;
	private Job job;

	/** @param build what is built there */
	record Job(Entry build, Site site) {
		/** Whether it is the same place, even if the bots have got further. */
		boolean isSame(final Job other) {
			return this.site.id() == other.site.id() && this.build.name().equals(other.build.name());
		}
	}

	SiteRow(final BuildsPage page, final Job job) {
		this.job = job;
		this.moreButton = new MenuButton("More bots...", 64, () -> page.sendMore(this.job)).explain("Sends more bots to help, in the same mode");
		this.fewerButton = new MenuButton("Fewer bots...", 70, () -> page.sendAway(this.job)).explain("Removes some of these bots. The others go on");
		this.stopButton = new MenuButton("Stop", 40, () -> page.stop(this.job)).explain("Sends these bots away. What they have built stays");
	}

	Job job() {
		return this.job;
	}

	void show(final Job now) {
		this.job = now;
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
		Font font = Minecraft.getInstance().font;
		Site site = this.job.site;
		int x = this.getContentX();
		int y = this.getContentY();
		int width = this.getContentRight() - x;
		boolean isWide = width >= WIDE;
		Style.panel(graphics, x, y, width, HEIGHT);
		if (isWide) {
			BuildIcon.draw(graphics, this.job.build, x + LEFT, y + 7, PICTURE_WIDTH, PICTURE_HEIGHT);
		}

		int left = x + (isWide ? TEXT_LEFT : LEFT);
		int room = x + width - LEFT - left;
		// The world has one of the same name
		boolean isOwnOfTwo = !this.job.build.title().equals(this.job.build.name());
		String name = Box.shorten(this.job.build.title() + (isOwnOfTwo ? " (own)" : ""), room);
		graphics.text(font, name, left, y + 7, Style.GOLD);
		int placeLeft = font.width(name) + 6;
		if (room - placeLeft > 30) {
			graphics.text(font, Box.shorten("at " + site.place(), room - placeLeft), left + placeLeft, y + 7, Style.LILAC);
		}

		String percent = site.progress().percent() + " %";
		graphics.text(font, Box.shorten(BuildBox.bots(site.progress()), room - 30), left, y + 19, Style.PALE);
		graphics.text(font, percent, left + room - font.width(percent), y + 19, Style.WHITE);
		BuildBox.drawProgress(graphics, site.progress(), left, y + 31, room);
		graphics.text(font, Box.shorten(site.isClearingUp() ? "Taking away scaffolding" : BuildBox.left(site.progress()), room), left, y + 42, Style.LILAC);

		int buttonWidth = (room + LEFT / 2 - 2 * GAP) / 3;
		this.moreButton.setMessage(Component.literal(isWide ? "More bots..." : "More..."));
		this.fewerButton.setMessage(Component.literal(isWide ? "Fewer bots..." : "Fewer..."));
		this.moreButton.setWidth(isWide ? 64 : buttonWidth);
		this.fewerButton.setWidth(isWide ? 70 : buttonWidth);
		this.moreButton.setPosition(left, y + 53);
		this.fewerButton.setPosition(this.moreButton.getRight() + GAP, y + 53);
		this.stopButton.setPosition(this.fewerButton.getRight() + GAP, y + 53);
		this.stopButton.setWidth(x + width - LEFT / 2 - this.stopButton.getX());
		this.buttons().forEach(widgets);
	}

	private List<MenuButton> buttons() {
		return List.of(this.moreButton, this.fewerButton, this.stopButton);
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return this.buttons();
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return this.buttons();
	}
}
