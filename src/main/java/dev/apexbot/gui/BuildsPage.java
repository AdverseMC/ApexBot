package dev.apexbot.gui;

import dev.apexbot.gui.SiteRow.Job;
import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.BuildList;
import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Site;
import dev.apexbot.network.BuildPackets.Sites;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** All saved builds, and every place where bots are building one of them. */
final class BuildsPage extends BoxesPage {
	private static final int REFRESH_TICKS = 20;
	private static final String SAVED = "Saved builds";
	private static final String IN_PROGRESS = "In progress";
	private static final int DIVIDER_LEFT = SideList.WIDTH + 4;
	private static final int BUTTON_WIDTH = 62;

	private final SideList side = new SideList(List.of(SAVED, IN_PROGRESS), this::open);
	private final Shape divider = new Shape(Style::divider);
	/** What was done last, or what is selected in the world. */
	private final Shape state = new Shape((graphics, x, y, width, height) -> this.drawState(graphics, x, y + height, width, height));
	private final WidgetGrid grid = new WidgetGrid(BuildBox.WIDTH, BuildBox.HEIGHT, true);
	private final RowList sites = new RowList(SiteRow.HEIGHT + WidgetRow.GAP);
	private final ListStack lists = new ListStack(List.of(this.grid, this.sites));
	private final MenuButton editButton = new MenuButton("Edit...", BUTTON_WIDTH, () -> open(new EditBuildScreen(this, this.selected()))).explain("Edit this build");
	/** For the selected build. */
	private final List<MenuButton> buttons = List.of(
		new MenuButton("Build...", BUTTON_WIDTH, () -> open(new StartBuildScreen(this, this.selected().name(), Minecraft.getInstance().player.blockPosition()))).explain("Choose where, and how many bots build it").main(() -> true),
		new MenuButton("Preview", BUTTON_WIDTH, () -> this.ask(Action.PREVIEW)).explain("Shows what it looks like, from all sides"),
		new MenuButton("Materials", BUTTON_WIDTH, () -> this.ask(Action.MATERIALS)).explain("Shows how many of each block it takes in survival mode"),
		this.editButton
	);
	private List<BuildBox> boxes = List.of();
	private List<SiteRow> rows = List.of();
	/** By the names of the builds. */
	private final Map<String, List<Site>> sitesOf = new HashMap<>();
	private String selected = "";
	private String marked = "";
	private String news = "";
	private String tool = "";
	private int ticks;

	BuildsPage(final MainScreen screen) {
		super(screen, "Builds", Items.GOLDEN_AXE, "+ Save a build", "Saves what you have selected, so that bots can build it anywhere", SideList.WIDTH);
		this.layout.addChild(this.divider);
		this.side.addTo(this.layout);
		this.layout.addChild(this.state);
		this.buttons.forEach(this.layout::addChild);
		this.layout.addChild(this.grid);
		this.layout.addChild(this.sites);
		this.sites.show(List.of(), Component.literal("Nobody is building anything now."));
		this.updateButtons();
	}

	/** Asks the server for the builds, which calls {@link #show} with them. */
	@Override
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.grid.show(List.of(), emptyText(Optional.of("Builds are kept on the server, and this one does not have the same version of ApexBot."), ""));
		}
	}

	/** So that one can watch the bots. */
	@Override
	void tick() {
		if (++this.ticks % REFRESH_TICKS == 0 && MainMenu.canAsk()) {
			this.refresh();
		}
	}

	void show(final BuildList list) {
		BuildIcon.keep(list.builds());
		this.marked = list.selected();
		if (this.news.isEmpty() && !this.marked.isEmpty()) {
			this.state.setMessage(Component.literal("Selected: " + this.marked));
		}

		this.tool = list.tool();
		this.createButton.active = list.problem().isEmpty();
		if (!this.boxes.isEmpty() && this.boxes.stream().map(box -> key(box.build())).toList().equals(list.builds().stream().map(BuildsPage::key).toList())) {
			// New boxes would lose what is selected with the keyboard
			for (int i = 0; i < this.boxes.size(); i++) {
				this.boxes.get(i).show(list.builds().get(i));
			}
		} else {
			this.boxes = list.builds().stream().map(build -> new BuildBox(build, () -> build.name().equals(this.selected), () -> this.select(build.name()))).toList();
			this.grid.show(
				"build", this.boxes.stream().filter(box -> box.build().isOfWorld()).toList(), this.boxes.stream().filter(box -> !box.build().isOfWorld()).toList(),
				emptyText(list.problem(), "There are no builds yet. Select what you have built, then save it with the button at the left.")
			);
		}

		if (this.selected() == null) {
			this.selected = this.boxes.isEmpty() ? "" : this.boxes.getFirst().build().name();
		}

		this.updateButtons();
		List<String> running = list.builds().stream().filter(build -> build.progress().isPresent()).map(Entry::name).toList();
		this.sitesOf.keySet().retainAll(running);
		running.forEach(build -> MainMenu.ask(new Ask(Action.SITES, build, "")));
		this.showSites();
	}

	/** Whatever decides where its box is. */
	private static String key(final Entry build) {
		return build.isOfWorld() + build.name();
	}

	/** Every place where one of the builds is being built. */
	void show(final Sites now) {
		this.sitesOf.put(now.build(), now.sites());
		this.showSites();
	}

	private void showSites() {
		List<Job> jobs = this.boxes.stream().map(BuildBox::build).flatMap(build -> this.sitesOf.getOrDefault(build.name(), List.of()).stream().map(site -> new Job(build, site))).toList();
		boolean hasSameRows = !jobs.isEmpty() && jobs.size() == this.rows.size();
		for (int i = 0; hasSameRows && i < jobs.size(); i++) {
			hasSameRows = jobs.get(i).isSame(this.rows.get(i).job());
		}

		if (hasSameRows) {
			// Keeps the button the player is on
			for (int i = 0; i < jobs.size(); i++) {
				this.rows.get(i).show(jobs.get(i));
			}
		} else if (!jobs.isEmpty() || !this.rows.isEmpty()) {
			this.rows = jobs.stream().map(job -> new SiteRow(this, job)).toList();
			this.sites.show(this.rows, Component.literal("Nobody is building anything now."));
		}

		this.side.label(IN_PROGRESS, IN_PROGRESS + (jobs.isEmpty() ? "" : " (" + jobs.size() + ")"));
	}

	private void open(final String part) {
		this.lists.open(part.equals(SAVED) ? this.grid : this.sites);
		this.updateButtons();
	}

	private void select(final String build) {
		this.selected = build;
		this.updateButtons();
	}

	/** Null if there are none. */
	private @Nullable Entry selected() {
		return this.boxes.stream().map(BuildBox::build).filter(build -> build.name().equals(this.selected)).findFirst().orElse(null);
	}

	private void updateButtons() {
		Entry build = this.selected();
		this.buttons.forEach(button -> {
			GuiParts.setVisible(button, this.lists.open() == this.grid && build != null);
			button.active = build != null && (button == this.editButton || build.problem().isEmpty());
		});
	}

	private void ask(final Action action) {
		MainMenu.ask(new Ask(action, this.selected, ""));
	}

	void sendMore(final Job job) {
		this.askForBots("Send more bots to " + job.site().place(), "10", "Send", Action.HELP, job);
	}

	void sendAway(final Job job) {
		this.askForBots("Remove bots from " + job.site().place(), "", "Remove", Action.FEWER, job);
	}

	private void askForBots(final String title, final String suggestion, final String doneText, final Action action, final Job job) {
		open(new AskScreen(this, this.screen, title, AskScreen.BOT_COUNT, suggestion, doneText, bots -> {
			// Back there first, because this is what gets the answer
			open(this.screen);
			MainMenu.ask(new Ask(action, job.build().name(), job.site().id() + " " + bots));
		}));
	}

	void stop(final Job job) {
		QuestionScreen.ask(
			this.screen, "Stop building at " + job.site().place() + "?", "The bots leave, and what they have built stays. Building it again in the same place carries on.", "Stop",
			() -> MainMenu.ask(new Ask(Action.STOP, job.build().name(), Integer.toString(job.site().id())))
		);
	}

	/** There is more room for it at the side than above the boxes. */
	@Override
	void tell(final String text) {
		this.news = text;
		this.state.setMessage(Component.literal(text));
	}

	/** What was done last is more important than what is selected. It grows upwards. */
	private void drawState(final GuiGraphicsExtractor graphics, final int x, final int bottom, final int width, final int height) {
		Component text = !this.news.isEmpty() ? Component.literal(this.news)
			: this.marked.isEmpty() ? Component.empty() : Component.literal("Selected:\n").withColor(Style.LILAC).append(Component.literal(this.marked).withColor(Style.PALE));
		int lines = Math.min(text.getString().isEmpty() ? 0 : Minecraft.getInstance().font.split(text, width).size(), height / Style.LINE_HEIGHT);
		Style.text(graphics, text, x, bottom - lines * Style.LINE_HEIGHT, width, lines, Style.PALE);
	}

	/** What is selected in the world, in words. Empty if nothing is. */
	String marked() {
		return this.marked;
	}

	/** Shown to whoever wants to save, but has not selected anything. */
	Screen howToSelect(final Screen lastScreen) {
		return new QuestionScreen(lastScreen, "Select it first", Component.literal(
			"Hold " + this.tool + ", left-click one corner of what you have built, and right-click the opposite one. A white box shows what is selected. Then come back here."
		).withColor(Style.PALE)).withBack("Back");
	}

	@Override
	Screen createScreen() {
		return this.marked.isEmpty() ? this.howToSelect(this.screen) : new ExplainedAskScreen(
			this, this.screen, "Save a build", Component.literal("You have selected " + this.marked + " blocks."), AskScreen.BUILD_NAME, "", "Save", name -> MainMenu.ask(new Ask(Action.SAVE, name, ""))
		);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		this.visitWidgets(widget -> {
			if (widget != this.grid && widget != this.sites) {
				drawing.accept(widget);
			}
		});
		this.lists.draw(graphics, drawing);
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		this.side.place(area.left(), area.top());
		this.createButton.setPosition(area.left(), area.bottom() - MenuButton.HEIGHT);
		int top = area.top() + 2 * SideList.STEP + GAP;
		this.state.place(area.left() + 2, top, SideList.WIDTH - 2, this.createButton.getY() - 3 - top);
		this.divider.place(area.left() + DIVIDER_LEFT, area.top(), 2, area.height());
		ScreenRectangle rest = new ScreenRectangle(area.left() + SIDE_WIDTH, area.top(), area.width() - SIDE_WIDTH, area.height());
		this.grid.place(rest);
		this.sites.place(rest);
		int width = Math.min((area.width() - MainScreen.DONE_WIDTH) / this.buttons.size() - GAP, BUTTON_WIDTH);
		for (int i = 0; i < this.buttons.size(); i++) {
			this.buttons.get(i).setWidth(width);
			placeInFooter(this.buttons.get(i), area, i * (width + GAP));
		}
	}
}
