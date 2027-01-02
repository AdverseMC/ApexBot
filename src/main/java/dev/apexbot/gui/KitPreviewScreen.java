package dev.apexbot.gui;

import dev.apexbot.config.Shelves;
import dev.apexbot.network.KitPackets.Contents;
import net.minecraft.client.gui.screens.Screen;

/** Shows everything that is in a kit. */
final class KitPreviewScreen extends LayoutScreen {
	private final Contents kit;

	KitPreviewScreen(final Screen lastScreen, final Contents kit) {
		super(lastScreen, "Kit " + Shelves.bare(kit.kit()));
		this.kit = kit;
	}

	@Override
	void fill() {
		this.contents.addChild(new KitItems(this.kit::items));
		this.footer.addChild(this.backButton("Back"));
	}
}
