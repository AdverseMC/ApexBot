package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Chooses the kit that a team gets. */
final class ChooseKitScreen extends MenuScreen {
	private static final int MAX_COLUMNS = 7;

	private final String team;
	private final List<Entry> kits;
	private final WidgetGrid grid = new WidgetGrid(KitBox.WIDTH, KitBox.HEIGHT, MAX_COLUMNS);

	ChooseKitScreen(final TeamScreen lastScreen, final String team, final List<Entry> kits) {
		super(lastScreen.page, lastScreen, "Give team " + team + " a kit");
		this.team = team;
		this.kits = kits;
	}

	@Override
	void fill() {
		this.addFrame();
		this.layout.addToContents(this.grid);
		this.grid.show(
			this.kits.stream().map(kit -> new KitBox(kit, () -> MainMenu.ask(new Ask(Action.GIVE_KIT, this.team, kit.name())), null)).toList(),
			Component.literal("There are no kits yet. Create one on the Kits page.")
		);
	}

	@Override
	protected void repositionElements() {
		this.grid.place(this.width, this.layout.getContentHeight(), this.layout.getHeaderHeight());
		super.repositionElements();
	}
}