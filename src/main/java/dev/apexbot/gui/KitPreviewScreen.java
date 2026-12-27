package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Contents;

/** Shows what is in a kit. */
final class KitPreviewScreen extends MenuScreen {
	private final Contents kit;

	KitPreviewScreen(final MenuScreen lastScreen, final Contents kit) {
		super(lastScreen.page, lastScreen, "Kit " + kit.kit());
		this.kit = kit;
	}

	@Override
	void fill() {
		this.addFrame();
		this.layout.addToContents(new KitItems(this.kit::items));
	}
}
