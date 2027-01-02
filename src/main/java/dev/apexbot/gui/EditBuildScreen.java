package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Entry;

/** Changes a build. */
final class EditBuildScreen extends MenuScreen {
	private final BuildsPage builds;
	private final Entry build;

	EditBuildScreen(final BuildsPage page, final Entry build) {
		super(page, page.screen, "Edit build " + build.title());
		this.builds = page;
		this.build = build;
	}

	@Override
	void fill() {
		this.contents.addChild(new BuildIcon(this.build));
		this.addButton("Set icon", "Choose any item to stand for this build", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of build " + this.build.title(), item -> this.ask(Action.SET_ICON, item))
		));
		if (this.build.isIconChosen()) {
			this.addButton("Remove icon", "Shows the build itself again", () -> this.ask(Action.SET_ICON, ""));
		}

		this.addButton("Rename", "Gives this build another name", () -> this.minecraft.gui.setScreen(new AskScreen(
			this.page, this, "Rename build " + this.build.title(), AskScreen.BUILD_NAME, this.build.title(), "Rename", name -> this.ask(Action.RENAME, name)
		)));
		this.addButton("Save again", "Replaces this build with what you have selected now", this::saveAgain);
		this.addButton("Delete", "Removes this build for good, but not what bots have built", () -> this.askFirst(
			"Delete build " + this.build.title() + "?", this.build.isOfWorld() ? "It will be gone for good from this world. Your own stay." : "It will be gone for good, in all worlds.", "Delete", () -> this.ask(Action.DELETE, "")
		));
		this.footer.addChild(this.backButton("Back"));
	}

	private void saveAgain() {
		if (this.builds.marked().isEmpty()) {
			this.minecraft.gui.setScreen(this.builds.howToSelect(this));
		} else {
			this.askFirst(
				"Replace build " + this.build.title() + "?", "What was saved will be gone for good. Instead, it will be what you have selected now: " + this.builds.marked() + " blocks.", "Replace",
				() -> this.ask(Action.SAVE_AGAIN, "")
			);
		}
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.build.name(), detail));
	}
}
