package dev.apexbot.gui;

import dev.apexbot.kit.Kit;
import dev.apexbot.network.KitPackets.Action;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.world.item.ItemStack;

/** Makes a kit from what the player carries: shows the items, and asks for a name. */
final class CreateKitScreen extends AskScreen {
	CreateKitScreen(final KitsPage page) {
		super(page, page.screen, "Create a kit", KIT_NAME, "", "Create", name -> MainMenu.ask(Action.CREATE, name, ""));
	}

	@Override
	void fillTop(final LinearLayout contents) {
		contents.addChild(new StringWidget(SettingText.warning("This imports the items from your inventory"), this.font));
		contents.addChild(new KitItems(this::carried));
	}

	/** The server takes what the player has when it makes the kit, so show just that. */
	private List<ItemStack> carried() {
		return this.minecraft.player == null ? List.of() : IntStream.range(0, Kit.SIZE).mapToObj(this.minecraft.player.getInventory()::getItem).toList();
	}
}
