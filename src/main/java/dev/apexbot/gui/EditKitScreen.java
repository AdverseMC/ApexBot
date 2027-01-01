package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Entry;

/** Changes a kit. */
final class EditKitScreen extends MenuScreen {
	private final Entry kit;

	EditKitScreen(final KitsPage page, final Entry kit) {
		super(page, page.screen, "Edit kit " + kit.name());
		this.kit = kit;
	}

	@Override
	void fill() {
		this.contents.addChild(new BigIcon(this.kit.name(), KitBox.icon(this.kit)));
		this.addButton("Set icon", "Choose any item to stand for this kit", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of kit " + this.kit.name(), item -> MainMenu.ask(Action.SET_ICON, this.kit.name(), item))
		));
		this.addButton("Rename", "Gives this kit another name", () -> this.askName("Rename kit " + this.kit.name(), this.kit.name(), "Rename", Action.RENAME));
		this.addButton("Duplicate", "Makes another kit with the same items and icon", () -> this.askName("Duplicate kit " + this.kit.name(), this.kit.name() + " copy", "Duplicate", Action.DUPLICATE));
		this.addButton("Overwrite", "Replaces what is in this kit with the items in your inventory", () -> this.askFirst(
			"Overwrite kit " + this.kit.name() + "?", "This kit will be overridden from the items in your inventory.", "Continue", () -> MainMenu.ask(Action.OVERWRITE, this.kit.name(), "")
		));
		this.addButton("Delete", "Removes this kit for good", () -> this.askFirst(
			"Delete kit " + this.kit.name() + "?", "It will be gone for good.", "Delete", () -> MainMenu.ask(Action.DELETE, this.kit.name(), "")
		));
		this.footer.addChild(this.backButton("Back"));
	}

	private void askName(final String title, final String suggestion, final String doneText, final Action action) {
		this.minecraft.gui.setScreen(new AskScreen(this.page, this, title, AskScreen.KIT_NAME, suggestion, doneText, name -> MainMenu.ask(action, this.kit.name(), name)));
	}
}
