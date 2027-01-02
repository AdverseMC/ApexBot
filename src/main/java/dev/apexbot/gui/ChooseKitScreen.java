package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.TeamPackets.Action;
import dev.apexbot.network.TeamPackets.Ask;
import java.util.List;
import net.minecraft.network.chat.Component;

/** Chooses the kit that a team gets. */
final class ChooseKitScreen extends MenuScreen {
	private final String team;
	private final List<Entry> kits;
	private final WidgetGrid grid = new WidgetGrid(IconBox.WIDTH, IconBox.HEIGHT, true);

	ChooseKitScreen(final TeamsPage page, final String team, final List<Entry> kits) {
		super(page, page.screen, "Give team " + team + " a kit");
		this.team = team;
		this.kits = kits;
	}

	@Override
	void fill() {
		this.contents.addChild(this.grid);
		this.footer.addChild(this.backButton("Back"));
		this.fillWith(this.grid::place);
		this.grid.show("kit", this.boxes(true), this.boxes(false), Component.literal("There are no kits yet. Create one on the Kits page."));
	}

	private List<KitBox> boxes(final boolean isOfWorld) {
		return this.kits.stream().filter(kit -> kit.isOfWorld() == isOfWorld).map(kit -> new KitBox(kit, () -> false, () -> MainMenu.ask(new Ask(Action.GIVE_KIT, this.team, kit.name())))).toList();
	}
}
