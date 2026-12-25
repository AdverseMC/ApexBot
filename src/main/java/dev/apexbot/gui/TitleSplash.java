package dev.apexbot.gui;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/** The yellow text next to the logo on the title screen, in place of Minecraft's random ones. Hidden if the player has turned those off. */
public final class TitleSplash implements ClientModInitializer {
	/** The same as Minecraft's own. */
	private static final int YELLOW = -256;
	private static final SplashRenderer SPLASH = new SplashRenderer(Component.literal("ApexBot - Created by AdverseYT").setStyle(Style.EMPTY.withColor(YELLOW)));

	@Override
	public void onInitializeClient() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof TitleScreen title) {
				title.splash = SPLASH;
			}
		});
	}
}
