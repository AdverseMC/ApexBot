package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.KitPackets.KitList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;

/** All kits. */
final class KitsPage extends BoxesPage {
	private static final int MAX_COLUMNS = 7;

	private List<Entry> kits = List.of();

	KitsPage(final MainScreen screen) {
		super(screen, "Kits", "Create a kit", "Makes a kit from the items in your inventory", KitBox.WIDTH, KitBox.HEIGHT, MAX_COLUMNS);
	}

	/** Asks the server for the kits, which calls {@link #show} with them. */
	void refresh() {
		if (MainMenu.canAsk()) {
			MainMenu.ask(Action.LIST, "", "");
		} else {
			this.showBoxes(Optional.of("Kits are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final KitList list) {
		this.kits = list.kits();
		this.showBoxes(
			list.problem(),
			this.kits.stream().map(kit -> new KitBox(kit, () -> open(new KitScreen(this, kit)), () -> open(new EditKitScreen(this, kit)))).toList(),
			"There are no kits yet. Take the items you want in one, then create it with the button above."
		);
	}

	/** Those the server has told of. */
	List<Entry> kits() {
		return this.kits;
	}

	@Override
	Screen createScreen() {
		return new CreateKitScreen(this);
	}
}