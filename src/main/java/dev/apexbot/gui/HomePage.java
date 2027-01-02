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
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** What is new in the mod, whether there is an update, links, settings, and how much there is of everything. Only the numbers need the server. */
final class HomePage extends Page {
	private static final int WIDTH = SideList.WIDTH;
	private static final int DIVIDER_LEFT = WIDTH + 4;
	private static final int TITLE_SHADOW = 0xFF5A3008;
	private static final int TITLE_TOP = 6;
	private static final int LINE_TOP = 27;
	private static final int VERSION_TOP = 34;
	private static final int NEWS_TOP = 46;
	private static final int DOWNLOAD_TOP = 68;
	/** From one button to the next. */
	private static final int BUTTON_STEP = MenuButton.HEIGHT + 2;
	private static final int TILE_HEIGHT = 32;
	/** Instead of a number that is not known. */
	private static final int UNKNOWN = -1;

	/** Kept until the game is closed, so that opening the menu again asks nobody. */
	private static Updates updates = Updates.create();

	private final MainScreen screen;
	private final Shape title = new Shape(HomePage::drawTitle);
	private final StringWidget version;
	private final MultiLineTextWidget news;
	private final MenuButton downloadButton;
	private final MenuButton worldButton;
	private final MenuButton settingsButton;
	private final List<MenuButton> links = new ArrayList<>();
	private final MenuButton bugButton;
	private final Shape divider = new Shape(Style::divider);
	private final List<Shape> tiles;
	private final Shape panel = new Shape(Style::panel);
	private final TextList changelog = new TextList();
	private Updates.@Nullable Result shown;

	HomePage(final MainScreen screen) {
		super("Home", Items.NETHER_STAR);
		this.screen = screen;
		this.layout.addChild(this.title);
		this.version = this.layout.addChild(new StringWidget(Component.literal("Version " + updates.installed()), Minecraft.getInstance().font));
		this.news = this.layout.addChild(new MultiLineTextWidget(CommonComponents.EMPTY, Minecraft.getInstance().font).setMaxWidth(WIDTH).setMaxRows(2).setCentered(true));
		this.downloadButton = this.button("Download", "Opens the page with the new version in your browser", () -> {
			if (updates.result() instanceof Available(Release release)) {
				this.openLink(release.page());
			}
		}).main(() -> true);
		this.worldButton = this.button("World", "Puts your kits, moves, builds and settings into this world, for maps that others download", () -> Minecraft.getInstance().gui.setScreen(new WorldScreen(screen)));
		this.settingsButton = this.button("Settings", "How this menu looks, how bots fight, and whether the mod is on", this::openSettings);
		for (Site site : updates.sites()) {
			this.links.add(this.button(site.name(), "Opens the page of ApexBot on " + site.name(), () -> this.openLink(site.page())));
		}

		this.bugButton = this.button("Report a bug", "Opens the page for bugs and ideas on GitHub", () -> this.openLink(Site.bugReports()));
		this.layout.addChild(this.divider);
		this.tiles = List.of(
			tile(Items.TOTEM_OF_UNDYING, "bot", "s alive", () -> screen.moves().isKnown() ? screen.moves().bots().size() : UNKNOWN),
			tile(Items.NAME_TAG, "team", "s", () -> screen.teams().isKnown() ? screen.teams().names().size() : UNKNOWN),
			tile(Items.NETHERITE_CHESTPLATE, "kit", "s", () -> screen.kits().isKnown() ? screen.kits().kits().size() : UNKNOWN)
		);
		this.tiles.forEach(this.layout::addChild);
		this.layout.addChild(this.panel);
		this.layout.addChild(this.changelog);
		this.update();
	}

	private MenuButton button(final String text, final String explanation, final Runnable action) {
		return this.layout.addChild(new MenuButton(text, WIDTH, action).explain(explanation));
	}

	private static void drawTitle(final GuiGraphicsExtractor graphics, final int x, final int y, final int width, final int height) {
		Font font = Minecraft.getInstance().font;
		String text = "ApexBot";
		graphics.pose().pushMatrix();
		graphics.pose().translate(x + width / 2.0F - font.width(text), y + TITLE_TOP);
		graphics.pose().scale(2.0F, 2.0F);
		graphics.text(font, text, 1, 1, TITLE_SHADOW, false);
		graphics.text(font, text, 0, 0, Style.GOLD, false);
		graphics.pose().popMatrix();
		graphics.fill(x + 8, y + LINE_TOP, x + width - 8, y + LINE_TOP + 1, Style.DARK_GOLD);
	}

	/** An icon, a number and what it counts. @param ending of the word, if it is not one */
	private static Shape tile(final Item item, final String word, final String ending, final IntSupplier number) {
		ItemStack icon = MenuItems.of(item);
		return new Shape((graphics, x, y, width, height) -> {
			Font font = Minecraft.getInstance().font;
			int now = number.getAsInt();
			Style.panel(graphics, x, y, width, height);
			graphics.item(icon, x + 6, y + 8);
			graphics.text(font, now == UNKNOWN ? "-" : Integer.toString(now), x + 27, y + 7, Style.GOLD);
			String text = word + (now == 1 ? ending.substring(1) : ending);
			// "bots alive" can be too long
			graphics.text(font, font.width(text) <= width - 30 ? text : word + (now == 1 ? "" : "s"), x + 27, y + 18, Style.LILAC);
		});
	}

	/** Call this whenever the menu is opened. */
	void refresh() {
		updates.look();
		this.update();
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

		paragraphs.addAll(ChangelogText.read("New in " + updates.installed() + (result instanceof Available ? " (installed)" : ""), updates.installed(), installedChangelog()));
		this.changelog.show(paragraphs);
		GuiParts.setVisible(this.downloadButton, result instanceof Available);
		this.news.setTooltip(result instanceof Failed(String problem) ? Tooltip.create(Component.literal(problem)) : null);
		this.news.setMessage(Component.literal(switch (result) {
			case Looking looking -> "Looking for updates...";
			case Newest newest -> "You have the newest version";
			case Available(Release release) -> "Update available: " + release.version();
			case Failed failed -> "Could not look for updates";
		}).withColor(result instanceof Available ? Style.GOLD : Style.LILAC));
		this.placeNews();
	}

	/** The one inside the mod, so it is there without internet too. */
	private static String installedChangelog() {
		try (InputStream file = HomePage.class.getResourceAsStream("/assets/apexbot/changelog.md")) {
			return file == null ? "" : new String(file.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			return "";
		}
	}

	private void openLink(final URI address) {
		QuestionScreen.askToOpen(this.screen, address);
	}

	/** On somebody else's server, those of the server, for whoever may use the command for them. */
	private void openSettings() {
		LocalPlayer player = Minecraft.getInstance().player;
		boolean isForServer = player != null && SettingsScreen.isOnOtherServer() && MainMenu.canAsk() && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
		Minecraft.getInstance().gui.setScreen(isForServer ? SettingsScreen.ofServer(this.screen) : SettingsScreen.ofThisComputer(this.screen));
	}

	private void placeNews() {
		this.news.setPosition(this.title.getX() + (WIDTH - this.news.getWidth()) / 2, this.title.getY() + NEWS_TOP);
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		int left = area.left();
		this.title.place(left, area.top(), WIDTH, LINE_TOP + 1);
		this.version.setPosition(left + (WIDTH - this.version.getWidth()) / 2, area.top() + VERSION_TOP);
		this.placeNews();
		this.downloadButton.setPosition(left, area.top() + DOWNLOAD_TOP);
		this.worldButton.setPosition(left, area.bottom() - 3 * BUTTON_STEP - MenuButton.HEIGHT);
		this.settingsButton.setPosition(left, area.bottom() - 2 * BUTTON_STEP - MenuButton.HEIGHT);
		int linkWidth = (WIDTH - (this.links.size() - 1) * GAP) / Math.max(this.links.size(), 1);
		for (int i = 0; i < this.links.size(); i++) {
			this.links.get(i).setWidth(linkWidth);
			this.links.get(i).setPosition(left + i * (linkWidth + GAP), area.bottom() - BUTTON_STEP - MenuButton.HEIGHT);
		}

		this.bugButton.setPosition(left, area.bottom() - MenuButton.HEIGHT);
		this.divider.place(left + DIVIDER_LEFT, area.top(), 2, area.height());

		int right = left + SIDE_WIDTH;
		int room = area.right() - right;
		int tileWidth = (room - (this.tiles.size() - 1) * GAP) / this.tiles.size();
		for (int i = 0; i < this.tiles.size(); i++) {
			this.tiles.get(i).place(right + i * (tileWidth + GAP), area.top(), tileWidth, TILE_HEIGHT);
		}

		int top = area.top() + TILE_HEIGHT + GAP;
		TextScreen.place(this.panel, this.changelog, new ScreenRectangle(right, top, room, area.bottom() - top));
	}
}
