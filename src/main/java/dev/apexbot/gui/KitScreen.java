package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Entry;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.Component;

/** What can be done with a kit: after a click on its box. */
final class KitScreen extends MenuScreen {
	private final Entry kit;

	KitScreen(final KitsPage page, final Entry kit) {
		super(page, page.screen, "Kit " + kit.name());
		this.kit = kit;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(6));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BigIcon(this.kit.name(), KitBox.icon(this.kit)));
		buttons.addChild(Button.builder(Component.literal("Equip kit"), button -> MainMenu.ask(Action.EQUIP, this.kit.name(), ""))
			.tooltip(Tooltip.create(Component.literal("Replaces everything in your inventory with this kit"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Preview"), button -> MainMenu.ask(Action.PREVIEW, this.kit.name(), ""))
			.tooltip(Tooltip.create(Component.literal("Shows what is in this kit"))).width(BUTTON_WIDTH).build());
		buttons.addChild(Button.builder(Component.literal("Give kit to..."), button -> this.minecraft.gui.setScreen(new ChooseWhoScreen(
			this, "Give kit " + this.kit.name() + " to", "Give", "Replaces everything they have with this kit", () -> ChooseWhoScreen.players(player -> true), who -> MainMenu.ask(Action.GIVE, this.kit.name(), who)
		)))
			.tooltip(Tooltip.create(Component.literal("Gives this kit to players and bots, in place of everything they have"))).width(BUTTON_WIDTH).build());
	}
}
