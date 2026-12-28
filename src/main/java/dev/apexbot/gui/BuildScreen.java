package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Entry;
import net.minecraft.client.gui.layouts.LinearLayout;

/** What can be done with a build: after a click on its box. */
final class BuildScreen extends MenuScreen {
	private final Entry build;

	BuildScreen(final BuildsPage page, final Entry build) {
		super(page, page.screen, "Build " + build.name());
		this.build = build;
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.defaultCellSetting().alignHorizontallyCenter();
		buttons.addChild(new BigIcon(this.build.name(), BuildBox.icon(this.build)));
		if (this.build.progress().isPresent()) {
			this.addButton(buttons, "In progress...", "Shows how far the bots are. There you can send more, or stop them", () -> this.minecraft.gui.setScreen(new BuildSitesScreen(this, this.build.name())));
		}

		this.addButton(buttons, "Build...", "Choose where, and how many bots build it", () -> this.minecraft.gui.setScreen(
			new StartBuildScreen(this.page, this, this.build.name(), this.minecraft.player.blockPosition())
		));
		this.addButton(buttons, "Preview", "Shows what it looks like, from all sides", () -> MainMenu.ask(new Ask(Action.PREVIEW, this.build.name(), "")));
		this.addButton(buttons, "Materials", "Shows how many of each block it takes in survival mode", () -> MainMenu.ask(new Ask(Action.MATERIALS, this.build.name(), "")));
	}
}
