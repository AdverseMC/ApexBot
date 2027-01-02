package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Entry;

/** Changes a kit. */
final class EditKitScreen extends MenuScreen {
	private final Entry kit;

	EditKitScreen(final KitsPage page, final Entry kit) {
		super(page, page.screen, "Edit kit " + kit.title());
		this.kit = kit;
	}

	@Override
	void fill() {
		this.contents.addChild(new BigIcon(this.kit.title(), KitBox.icon(this.kit)));
		this.addButton("Set icon", "Choose any item to stand for this kit", () -> this.minecraft.gui.setScreen(
			new IconScreen(this, "Icon of kit " + this.kit.title(), item -> MainMenu.ask(Action.SET_ICON, this.kit.name(), item))
		));
		this.addButton("Rename", "Gives this kit another name", () -> this.askName("Rename kit " + this.kit.title(), this.kit.title(), "Rename", Action.RENAME));
		this.addButton("Duplicate", "Makes another kit with the same items and icon", () -> this.askName("Duplicate kit " + this.kit.title(), this.kit.title() + " copy", "Duplicate", Action.DUPLICATE));
		this.addButton("Overwrite", "Replaces what is in this kit with the items in your inventory", () -> this.askFirst(
			"Overwrite kit " + this.kit.title() + "?", "This kit will be overridden from the items in your inventory.", "Continue", () -> MainMenu.ask(Action.OVERWRITE, this.kit.name(), "")
		));
		this.addButton("Delete", "Removes this kit for good", () -> this.askFirst(
			"Delete kit " + this.kit.title() + "?", this.kit.isOfWorld() ? "It will be gone for good from this world. Your own stay." : "It will be gone for good.", "Delete", () -> MainMenu.ask(Action.DELETE, this.kit.name(), "")
		));
		this.footer.addChild(this.backButton("Back"));
	}

	private void askName(final String title, final String suggestion, final String doneText, final Action action) {
		this.minecraft.gui.setScreen(new AskScreen(this.page, this, title, AskScreen.KIT_NAME, suggestion, doneText, name -> MainMenu.ask(action, this.kit.name(), name)));
	}
}
