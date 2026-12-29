package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The menu of the mod: a bar with categories at the top, and the {@link Page} of one of them below. */
public final class MainScreen extends SlidingScreen {
	static final int FOOTER_HEIGHT = 33;
	/** Narrow, so that a page can have buttons of its own beside it. */
	static final int DONE_WIDTH = 100;

	private final HomePage home = new HomePage(this);
	private final KitsPage kits = new KitsPage(this);
	private final GamerulesPage gamerules = new GamerulesPage(this);
	private final DifficultiesPage difficulties = new DifficultiesPage(this);
	private final TeamsPage teams = new TeamsPage(this);
	private final MovesPage moves = new MovesPage(this);
	private final BuildsPage builds = new BuildsPage(this);
	/** From left to right. The one in the middle is bigger. */
	private final List<Page> pages = List.of(
		this.kits,
		this.gamerules,
		this.difficulties,
		this.home,
		this.teams,
		this.moves,
		this.builds
	);
	private final CategoryBar bar = new CategoryBar(this.pages, newPage -> Edits.leave(this, this.page, () -> this.open(newPage)));
	private final Button doneButton = Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).width(DONE_WIDTH).build();
	private Page page = this.home;
	/** The one before, while it slides out of the way. */
	private @Nullable Page oldPage;
	/** 0 if the page is in its place, and 1 or -1 if it is just out of sight. */
	private final Glide distance = new Glide();

	public MainScreen() {
		super(Component.literal("ApexBot"));
		this.startWith(this.home);
	}

	/** Which page is shown when the menu opens. Call this before it is on the screen. */
	void startWith(final Page firstPage) {
		this.page = firstPage;
		this.bar.startWith(firstPage);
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
	@Nullable Screen parent() {
		return null;
	}

	@Override
	protected void init() {
		this.bar.categories().forEach(this::addRenderableWidget);
		this.addRenderableWidget(this.doneButton);
		this.addPage();
		this.repositionElements();
	}

	/** Its widgets are not added as renderable, because they are drawn while they slide. */
	private void addPage() {
		this.page.visitWidgets(widget -> this.addWidget(widget));
	}

	/** Nothing is selected until somebody uses the keyboard for it. */
	@Override
	protected void setInitialFocus() {
	}

	private void open(final Page newPage) {
		this.bar.show(newPage);
		this.page.visitWidgets(widget -> this.removeWidget(widget));
		this.oldPage = this.page;
		this.page = newPage;
		this.addPage();
		this.page.doLayout(this.area());
		this.distance.start(this.pages.indexOf(newPage) > this.pages.indexOf(this.oldPage) ? 1.0 : -1.0, 0.0);
	}

	/** Also when coming back from a screen that may have changed something. */
	@Override
	public void added() {
		super.added();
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
		this.page.tick();
	}

	private ScreenRectangle area() {
		return new ScreenRectangle(0, CategoryBar.HEIGHT, this.width, this.height - FOOTER_HEIGHT - CategoryBar.HEIGHT);
	}

	@Override
	protected void repositionElements() {
		this.bar.arrange(this.width);
		Page.placeInFooter(this.doneButton, this.area(), -DONE_WIDTH / 2);
		this.page.doLayout(this.area());
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		widgets.run();
		this.bar.drawLines(graphics, this.width);
		double now = this.distance.now();
		this.drawPage(graphics, drawing, this.page, now);
		if (now == 0.0) {
			this.oldPage = null;
		} else if (this.oldPage != null) {
			this.drawPage(graphics, drawing, this.oldPage, now - Math.signum(now));
		}
	}

	private void drawPage(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing, final Page which, final double away) {
		graphics.pose().pushMatrix();
		graphics.pose().translate((float)(away * this.width), 0.0F);
		which.visitWidgets(drawing);
		graphics.pose().popMatrix();
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean isDoubleClick) {
		return this.page.mouseClicked(event.x(), event.y()) || super.mouseClicked(event, isDoubleClick);
	}

	/** The key that opened the menu closes it too, as for the inventory, unless somebody is typing. */
	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (this.page.keyPressed(event)) {
			return true;
		} else if (MainMenu.KEY.matches(event) && !(this.getFocused() instanceof EditBox)) {
			this.onClose();
			return true;
		}

		return this.bar.keyPressed(event) || super.keyPressed(event);
	}

	@Override
	public void onClose() {
		Edits.leave(this, this.page, () -> this.leaveTo(null));
	}

	/** Otherwise a world of your own would stand still, and never answer. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
