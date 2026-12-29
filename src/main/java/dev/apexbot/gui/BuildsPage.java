package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.BuildList;
import dev.apexbot.network.BuildPackets.Entry;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** All saved builds, and how far bots are with those that they are building. */
final class BuildsPage extends BoxesPage {
	private static final int MAX_COLUMNS = 7;
	private static final int REFRESH_TICKS = 20;

	private List<BuildBox> boxes = List.of();
	private String selected = "";
	private String tool = "";
	private boolean hasNews;
	private int ticks;

	BuildsPage(final MainScreen screen) {
		super(screen, "Builds", "Save a build", "Saves what you have selected, so that bots can build it anywhere", IconBox.WIDTH, BuildBox.HEIGHT, MAX_COLUMNS);
	}

	/** Asks the server for the builds, which calls {@link #show} with them. */
	void refresh() {
		if (!MainMenu.ask(new Ask(Action.LIST, "", ""))) {
			this.showBoxes(Optional.of("Builds are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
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
		this.selected = list.selected();
		this.tool = list.tool();
		if (!this.hasNews && !this.selected.isEmpty()) {
			super.tell("Selected: " + this.selected);
		}

		if (!this.update(list.builds()) || this.boxes.isEmpty()) {
			this.boxes = list.builds().stream().map(build -> new BuildBox(this, build)).toList();
			this.showBoxes(list.problem(), this.boxes, "There are no builds yet. Select what you have built, then save it with the button above.");
		}
	}

	/** New boxes would lose what is selected with the keyboard. @return false if they are needed */
	private boolean update(final List<Entry> builds) {
		boolean fits = builds.size() == this.boxes.size();
		for (int i = 0; fits && i < builds.size(); i++) {
			fits = this.boxes.get(i).show(builds.get(i));
		}

		return fits;
	}

	/** What was done last is more important than what is selected. */
	@Override
	void tell(final String text) {
		this.hasNews = true;
		super.tell(text);
	}

	/** In words. Empty if nothing is. */
	String selected() {
		return this.selected;
	}

	private Entry build(final String name) {
		return this.boxes.stream().map(BuildBox::build).filter(build -> build.name().equals(name)).findFirst().orElseThrow();
	}

	void openBuild(final String name) {
		open(new BuildScreen(this, this.build(name)));
	}

	void editBuild(final String name) {
		open(new EditBuildScreen(this, this.build(name)));
	}

	/** Shown to whoever wants to save, but has not selected anything. */
	Screen howToSelect(final Screen lastScreen) {
		return new AlertScreen(
			() -> open(lastScreen), Component.literal("Select it first"),
			Component.literal("Hold " + this.tool + ", left-click one corner of what you have built, and right-click the opposite one. White dots show what is selected. Then come back here."),
			CommonComponents.GUI_BACK, true
		);
	}

	@Override
	Screen createScreen() {
		return this.selected.isEmpty() ? this.howToSelect(this.screen) : new ExplainedAskScreen(
			this, this.screen, "Save a build", Component.literal("You have selected " + this.selected + " blocks."), AskScreen.BUILD_NAME, "", "Save", name -> MainMenu.ask(new Ask(Action.SAVE, name, ""))
		);
	}
}
