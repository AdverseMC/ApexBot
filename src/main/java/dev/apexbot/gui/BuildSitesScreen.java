package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Site;
import dev.apexbot.network.BuildPackets.Sites;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

/** Everywhere that a build is being built, how far the bots are, and buttons to send more of them or stop them. */
final class BuildSitesScreen extends MenuScreen {
	private static final int REFRESH_TICKS = 20;

	private final String build;
	private final SiteList list = new SiteList();
	private int ticks;

	BuildSitesScreen(final BuildScreen lastScreen, final String build) {
		super(lastScreen.page, lastScreen, "Building " + build);
		this.build = build;
	}

	@Override
	void fill() {
		this.addFrame();
		this.layout.addToContents(this.list);
	}

	@Override
	public void added() {
		super.added();
		this.refresh();
	}

	@Override
	public void tick() {
		super.tick();
		if (++this.ticks % REFRESH_TICKS == 0) {
			this.refresh();
		}
	}

	/** Asks the server, which calls {@link #show}. */
	private void refresh() {
		MainMenu.ask(new Ask(Action.SITES, this.build, ""));
	}

	void show(final Sites sites) {
		if (sites.build().equals(this.build)) {
			this.list.show(sites.sites());
		}
	}

	private void askForMore(final Site site) {
		this.minecraft.gui.setScreen(new AskScreen(this.page, this, "Send more bots to " + site.place(), AskScreen.BOT_COUNT, "10", "Send", bots -> {
			this.minecraft.gui.setScreen(this);
			MainMenu.ask(new Ask(Action.HELP, this.build, site.id() + " " + bots));
		}));
	}

	private void stop(final Site site) {
		this.askFirst(
			"Stop building at " + site.place() + "?", "The bots leave, and what they have built stays. Building it again in the same place carries on.", Component.literal("Stop"),
			() -> MainMenu.ask(new Ask(Action.STOP, this.build, Integer.toString(site.id())))
		);
	}

	@Override
	protected void repositionElements() {
		this.list.place(this.width, this.layout.getContentHeight(), this.layout.getHeaderHeight());
		super.repositionElements();
	}

	private final class SiteList extends DrawnList {
		private static final int ROW_HEIGHT = 74;

		private List<Site> sites = List.of();
		private boolean hasAnswer;

		private SiteList() {
			super(Minecraft.getInstance(), 0, 0, 0, ROW_HEIGHT);
		}

		private void show(final List<Site> now) {
			boolean hasSameRows = !now.isEmpty() && now.stream().map(Site::id).toList().equals(this.sites.stream().map(Site::id).toList());
			this.sites = now;
			this.hasAnswer = true;
			if (hasSameRows) {
				// Keeps the button the player is on
				for (int i = 0; i < now.size(); i++) {
					((SiteRow)this.children().get(i)).show(now.get(i));
				}
			} else {
				this.arrange();
			}
		}

		private void place(final int width, final int height, final int y) {
			this.updateSizeAndPosition(width, height, y);
			this.arrange();
		}

		private void arrange() {
			this.setFocused(null);
			this.clearEntries();
			this.sites.forEach(site -> this.addEntry(new SiteRow(site)));
			if (this.sites.isEmpty() && this.hasAnswer) {
				this.addEntry(new TextRow(Minecraft.getInstance().font, Component.literal("Nobody is building it any more."), this.getRowWidth(), 4));
			}
		}

		@Override
		public int getRowWidth() {
			return ProgressBar.MAX_WIDTH + 44;
		}

		@Override
		void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			// The buttons have their own
		}
	}

	private final class SiteRow extends DrawnList.Row {
		private static final int LINE = 12;
		private static final int GAP = 4;

		private final Font font = Minecraft.getInstance().font;
		private final StringWidget title = new StringWidget(Component.empty(), this.font);
		private final ProgressBar bar;
		private final StringWidget percent = new StringWidget(Component.empty(), this.font);
		private final StringWidget state = new StringWidget(Component.empty(), this.font);
		private final Button moreButton;
		private final Button stopButton;

		private SiteRow(final Site site) {
			this.bar = new ProgressBar(ProgressBar.MAX_WIDTH, site.progress());
			int buttonWidth = (ProgressBar.MAX_WIDTH - GAP) / 2;
			this.moreButton = Button.builder(Component.literal("More bots..."), button -> BuildSitesScreen.this.askForMore(site))
				.tooltip(Tooltip.create(Component.literal("Sends more bots to help, in the same mode"))).width(buttonWidth).build();
			this.stopButton = Button.builder(Component.literal("Stop"), button -> BuildSitesScreen.this.stop(site))
				.tooltip(Tooltip.create(Component.literal("Sends these bots away. What they have built stays"))).width(buttonWidth).build();
			this.show(site);
		}

		private void show(final Site site) {
			this.title.setMessage(Component.literal("At " + site.place() + ", " + BuildBox.bots(site.progress())));
			this.bar.show(site.progress());
			this.percent.setMessage(this.bar.getMessage());
			this.state.setMessage(Component.literal(site.isClearingUp() ? "Taking away scaffolding" : BuildBox.left(site.progress())));
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			int x = this.getContentX();
			int y = this.getContentY();
			this.title.setPosition(x, y);
			this.bar.setPosition(x, y + LINE + 1);
			this.percent.setPosition(this.bar.getRight() + 6, y + LINE - 1);
			this.state.setPosition(x, y + 2 * LINE);
			this.moreButton.setPosition(x, y + 3 * LINE + 1);
			this.stopButton.setPosition(this.moreButton.getRight() + GAP, y + 3 * LINE + 1);
			List.of(this.title, this.bar, this.percent, this.state, this.moreButton, this.stopButton).forEach(widgets);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(this.title, this.bar, this.percent, this.state, this.moreButton, this.stopButton);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(this.title, this.bar, this.percent, this.state, this.moreButton, this.stopButton);
		}
	}
}
