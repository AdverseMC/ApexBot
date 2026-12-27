package dev.apexbot.gui;

import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The menu of the mod: a bar with categories at the top, and the {@link Page} of one of them below.
 * Made of Minecraft's own widgets, like the {@link ConfigScreen}.
 */
public final class MainScreen extends Screen {
	static final int FOOTER_HEIGHT = 33;
	/** Narrow, so that a page can have buttons of its own beside it. */
	static final int DONE_WIDTH = 100;
	private static final int MAX_TAB_PADDING = 24;

	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, 0, FOOTER_HEIGHT);
	private final TabManager tabs = new TabManager(widget -> this.addRenderableWidget(widget), widget -> this.removeWidget(widget));
	private final HomePage home = new HomePage(this);
	private final KitsPage kits = new KitsPage(this);
	private final GamerulesPage gamerules = new GamerulesPage(this);
	private final DifficultiesPage difficulties = new DifficultiesPage(this);
	private final TeamsPage teams = new TeamsPage(this);
	private final MovesPage moves = new MovesPage(this);
	private final BuildsPage builds = new BuildsPage(this);
	/** From left to right. */
	private final List<Page> pages = List.of(
		this.home,
		this.kits,
		this.gamerules,
		this.difficulties,
		this.teams,
		this.moves,
		this.builds
	);
	/** Shown when the menu opens. */
	private Page firstPage = this.pages.getFirst();
	private @Nullable MenuTabBar bar;

	public MainScreen() {
		super(Component.literal("ApexBot"));
	}

	/** Call this before it is on the screen. */
	void startWith(final Page page) {
		this.firstPage = page;
	}

	KitsPage kits() {
		return this.kits;
	}

	GamerulesPage gamerules() {
		return this.gamerules;
	}

	DifficultiesPage difficulties() {
		return this.difficulties;
	}

	TeamsPage teams() {
		return this.teams;
	}

	MovesPage moves() {
		return this.moves;
	}

	BuildsPage builds() {
		return this.builds;
	}

	@Override
	protected void init() {
		this.bar = this.addRenderableWidget(GuiParts.tabBar(this.tabs, this.width, this.pages));
		this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).width(DONE_WIDTH).build());
		this.layout.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.bar.selectTab(this.pages.indexOf(this.firstPage), false);
		this.repositionElements();
	}

	/** Also when coming back from a screen that may have changed something. */
	@Override
	public void added() {
		super.added();
		MenuSize.begin();
		this.home.refresh();
		this.kits.refresh();
		this.gamerules.refresh();
		this.difficulties.refresh();
		this.teams.refresh();
		this.moves.refresh();
		this.builds.refresh();
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tabs.getCurrentTab() instanceof Page page) {
			page.tick();
		}
	}

	@Override
	protected void repositionElements() {
		if (this.bar != null) {
			this.bar.arrangeElements(this.width);
			this.fitTabs(this.bar.children());
			int top = this.bar.getRectangle().bottom();
			this.layout.setHeaderHeight(top);
			this.layout.arrangeElements();
			this.tabs.setTabArea(new ScreenRectangle(0, top, this.width, this.height - FOOTER_HEIGHT - top));
		}
	}

	/** Minecraft makes all tabs equally wide, which is too narrow for the longer names here. */
	private void fitTabs(final List<? extends GuiEventListener> buttons) {
		int texts = this.pages.stream().mapToInt(page -> this.font.width(page.getTabTitle())).sum();
		int padding = Math.clamp((this.width - texts) / this.pages.size(), 2, MAX_TAB_PADDING);
		int x = (this.width - texts - padding * this.pages.size()) / 2;
		for (int i = 0; i < this.pages.size(); i++) {
			AbstractWidget button = (AbstractWidget)buttons.get(i);
			button.setWidth(this.font.width(this.pages.get(i).getTabTitle()) + padding);
			button.setX(x);
			x += button.getWidth();
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean isDoubleClick) {
		return this.tabs.getCurrentTab() instanceof Page page && page.mouseClicked(event.x(), event.y()) || super.mouseClicked(event, isDoubleClick);
	}

	/** The key that opened the menu closes it too, as for the inventory, unless somebody is typing. */
	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (this.tabs.getCurrentTab() instanceof Page page && page.keyPressed(event)) {
			return true;
		} else if (MainMenu.KEY.matches(event) && !(this.getFocused() instanceof EditBox)) {
			this.onClose();
			return true;
		}

		return this.bar != null && this.bar.keyPressed(event) || super.keyPressed(event);
	}

	@Override
	public void onClose() {
		super.onClose();
		MenuSize.end();
	}

	/** Otherwise a world of your own would stand still, and never answer. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
