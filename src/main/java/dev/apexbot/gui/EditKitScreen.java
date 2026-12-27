package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Entry;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Changes a kit: after a click on the three dots of its box. */
final class EditKitScreen extends MenuScreen {
	private final Entry kit;

	EditKitScreen(final KitsPage page, final Entry kit) {
		super(page, page.screen, "Edit kit " + kit.name());
		this.kit = kit;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BigIcon(this.kit.name(), KitBox.icon(this.kit)));
		buttons.addChild(Button.builder(Component.literal("Set icon"), button -> this.minecraft.gui.setScreen(new IconScreen(this, "Icon of kit " + this.kit.name(), item -> MainMenu.ask(Action.SET_ICON, this.kit.name(), item))))
			.tooltip(Tooltip.create(Component.literal("Choose any item to stand for this kit"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Rename"), button -> this.askName("Rename kit " + this.kit.name(), this.kit.name(), "Rename", Action.RENAME))
			.tooltip(Tooltip.create(Component.literal("Gives this kit another name"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Duplicate"), button -> this.askName("Duplicate kit " + this.kit.name(), this.kit.name() + " copy", "Duplicate", Action.DUPLICATE))
			.tooltip(Tooltip.create(Component.literal("Makes another kit with the same items and icon"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Overwrite"), button -> this.askFirst(
			"Overwrite kit " + this.kit.name() + "?", "This kit will be overridden from the items in your inventory.", CommonComponents.GUI_CONTINUE, () -> MainMenu.ask(Action.OVERWRITE, this.kit.name(), "")
		)).tooltip(Tooltip.create(Component.literal("Replaces what is in this kit with the items in your inventory"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Delete"), button -> this.askFirst(
			"Delete kit " + this.kit.name() + "?", "It will be gone for good.", Component.literal("Delete"), () -> MainMenu.ask(Action.DELETE, this.kit.name(), "")
		)).tooltip(Tooltip.create(Component.literal("Removes this kit for good"))).width(BUTTON_WIDTH).build());
	}

	private void askName(final String title, final String suggestion, final String doneText, final Action action) {
		this.minecraft.gui.setScreen(new AskScreen(this.page, this, title, AskScreen.KIT_NAME, suggestion, doneText, name -> MainMenu.ask(action, this.kit.name(), name)));
	}
}
