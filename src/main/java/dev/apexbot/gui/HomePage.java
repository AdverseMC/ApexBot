package dev.apexbot.gui;

import dev.apexbot.gui.TextList.Paragraph;
import dev.apexbot.update.Release;
import dev.apexbot.update.Site;
import dev.apexbot.update.Updates;
import dev.apexbot.update.Updates.Available;
import dev.apexbot.update.Updates.Failed;
import dev.apexbot.update.Updates.Looking;
import dev.apexbot.update.Updates.Newest;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

/** What is new in the mod, whether there is an update, links, and settings. Needs nothing from the server. */
final class HomePage extends Page {
	private static final int MAX_WIDTH = 332;
	private static final int MARGIN = 15;
	private static final int ROW_HEIGHT = 24;
	private static final int TEXT_OFFSET = 6;
	private static final int SETTINGS_WIDTH = 60;
	private static final int SIZE_WIDTH = 118;
	private static final int LINK_WIDTH = 52;
	private static final int BUG_WIDTH = 76;

	/** Kept until the game is closed, so that opening the menu again asks nobody. */
	private static Updates updates = Updates.create();

	private final MainScreen screen;
	private final StringWidget version;
	private final StringWidget news;
	private final Button downloadButton;
	private final Button settingsButton;
	private final Button sizeButton;
	private final Button animationsButton;
	private final List<Button> links = new ArrayList<>();
	private final Button bugButton;
	private final TextList changelog = new TextList();
	private Updates.@Nullable Result shown;

	HomePage(final MainScreen screen) {
		super("Home");
		this.screen = screen;
		this.version = this.layout.addChild(new StringWidget(Component.literal("ApexBot " + updates.installed()), Minecraft.getInstance().font));
		this.news = this.layout.addChild(new StringWidget(CommonComponents.EMPTY, Minecraft.getInstance().font));
		this.settingsButton = this.button("Settings", "How bots fight, and settings for the whole mod", SETTINGS_WIDTH, this::openSettings);
		this.sizeButton = this.button("", "", SIZE_WIDTH, () -> {
			MenuSize.chooseNext();
			this.showSize();
		});
		this.animationsButton = this.button("", "Whether things in this menu move smoothly, or change at once", SIZE_WIDTH, () -> {
			Glide.toggle();
			this.showAnimations();
		});
		this.showAnimations();
		this.downloadButton = this.button("Download", "Opens the page with the new version in your browser", SETTINGS_WIDTH, () -> {
			if (updates.result() instanceof Available(Release release)) {
				this.openLink(release.page());
			}
		});
		this.layout.addChild(this.changelog);
		for (Site site : updates.sites()) {
			this.links.add(this.button(site.name(), "Opens the page of ApexBot on " + site.name(), LINK_WIDTH, () -> this.openLink(site.page())));
		}

		this.bugButton = this.button("Report a bug", "Opens the page for bugs and ideas on GitHub", BUG_WIDTH, () -> this.openLink(Site.bugReports()));
		this.update();
	}

	private Button button(final String text, final String explanation, final int width, final Runnable action) {
		return this.layout.addChild(Button.builder(Component.literal(text), button -> action.run()).tooltip(Tooltip.create(Component.literal(explanation))).width(width).build());
	}

	/** Call this whenever the menu is opened. */
	void refresh() {
		updates.look();
		this.update();
		this.showSize();
	}

	@Override
	void tick() {
		this.update();
	}

	/** Shows what is known about updates, if that has changed. */
	private void update() {
		Updates.Result result = updates.result();
		if (result == this.shown) {
			return;
		}

		this.shown = result;
		List<Paragraph> paragraphs = new ArrayList<>();
		if (result instanceof Available(Release release)) {
			paragraphs.addAll(ChangelogText.read("New in " + release.version(), release.version(), release.changelog()));
			paragraphs.add(Paragraph.EMPTY);
			paragraphs.add(Paragraph.EMPTY);
		}

		paragraphs.addAll(ChangelogText.read("New in " + updates.installed() + " (installed)", updates.installed(), installedChangelog()));
		this.changelog.show(paragraphs);
		GuiParts.setVisible(this.downloadButton, result instanceof Available);
		this.news.setTooltip(result instanceof Failed(String problem) ? Tooltip.create(Component.literal(problem)) : null);
		this.news.setMessage(Component.literal(switch (result) {
			case Looking looking -> "Looking for updates...";
			case Newest newest -> "You have the newest version";
			case Available(Release release) -> "Update available: " + release.version();
			case Failed failed -> "Could not look for updates";
		}));
	}

	/** The one inside the mod, so it is there without internet too. */
	private static String installedChangelog() {
		try (InputStream file = HomePage.class.getResourceAsStream("/assets/apexbot/changelog.md")) {
			return file == null ? "" : new String(file.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "";
		}
	}

	private void showSize() {
		boolean canChange = MenuSize.SMALLER.fits() || MenuSize.BIGGER.fits();
		this.sizeButton.active = canChange;
		this.sizeButton.setMessage(Component.literal("Size: " + MenuSize.chosen().label));
		this.sizeButton.setTooltip(Tooltip.create(Component.literal(
			"How big this menu is, compared with the GUI scale in your video settings. That one stays as it is."
				+ (MenuSize.SMALLER.fits() ? "" : "\n\nThere is no smaller size.") + (MenuSize.BIGGER.fits() ? "" : "\n\nYour window has no room for a bigger one.")
		)));
	}

	private void showAnimations() {
		this.animationsButton.setMessage(Component.literal("Animations: " + (Glide.isOn() ? "On" : "Off")));
	}

	private void openLink(final URI address) {
		ConfirmLinkScreen.confirmLinkNow(this.screen, address);
	}

	/** On somebody else's server, those of the server, for whoever may use the command for them. */
	private void openSettings() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && ConfigScreen.isOnOtherServer() && MainMenu.canAsk() && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			player.connection.sendCommand("apexbot config");
		} else {
			Minecraft.getInstance().gui.setScreen(ConfigScreen.open(this.screen));
		}
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		int width = Math.min(area.width() - 2 * MARGIN, MAX_WIDTH);
		int left = area.left() + (area.width() - width) / 2;
		int right = left + width;
		int first = area.top() + GAP;
		int second = first + ROW_HEIGHT;
		this.version.setPosition(left, first + TEXT_OFFSET);
		this.sizeButton.setPosition(right - SIZE_WIDTH, first);
		this.settingsButton.setPosition(this.sizeButton.getX() - GAP - SETTINGS_WIDTH, first);
		this.news.setPosition(left, second + TEXT_OFFSET);
		this.animationsButton.setPosition(this.sizeButton.getX(), second);
		this.downloadButton.setPosition(this.settingsButton.getX(), second);
		int top = second + ROW_HEIGHT;
		this.changelog.place(area.width(), area.bottom() - top, top);
		// On both sides of the button that closes the menu
		int x = -MainScreen.DONE_WIDTH / 2 - this.links.size() * (LINK_WIDTH + GAP);
		for (Button link : this.links) {
			placeInFooter(link, area, x);
			x += LINK_WIDTH + GAP;
		}

		placeInFooter(this.bugButton, area, MainScreen.DONE_WIDTH / 2 + GAP);
		this.showSize();
	}
}
