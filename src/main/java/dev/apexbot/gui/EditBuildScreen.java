package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Entry;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** Changes a build: after a click on the three dots of its box. */
final class EditBuildScreen extends MenuScreen {
	private final BuildsPage builds;
	private final Entry build;

	EditBuildScreen(final BuildsPage page, final Entry build) {
		super(page, page.screen, "Edit build " + build.name());
		this.builds = page;
		this.build = build;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BuildIcon(this.build));
		this.addButton(buttons, "Set icon", "Choose any item to stand for this build", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of build " + this.build.name(), item -> this.ask(Action.SET_ICON, item))
		));
		if (this.build.isIconChosen()) {
			this.addButton(buttons, "Remove icon", "Shows the build itself again", () -> this.ask(Action.SET_ICON, ""));
		}

		this.addButton(buttons, "Rename", "Gives this build another name", () -> this.minecraft.gui.setScreen(new AskScreen(
			this.page, this, "Rename build " + this.build.name(), AskScreen.BUILD_NAME, this.build.name(), "Rename", name -> this.ask(Action.RENAME, name)
		)));
		this.addButton(buttons, "Save again", "Replaces this build with what you have selected now", this::saveAgain);
		this.addButton(buttons, "Delete", "Removes this build for good, but not what bots have built", () -> this.askFirst(
			"Delete build " + this.build.name() + "?", "It will be gone for good, in all worlds.", Component.literal("Delete"), () -> this.ask(Action.DELETE, "")
		));
	}

	private void saveAgain() {
		if (this.builds.selected().isEmpty()) {
			this.minecraft.gui.setScreen(this.builds.howToSelect(this));
		} else {
			this.askFirst(
				"Replace build " + this.build.name() + "?", "What was saved will be gone for good. Instead, it will be what you have selected now: " + this.builds.selected() + " blocks.", Component.literal("Replace"),
				() -> this.ask(Action.SAVE_AGAIN, "")
			);
		}
	}

	private void ask(final Action action, final String detail) {
		MainMenu.ask(new Ask(action, this.build.name(), detail));
	}
}
