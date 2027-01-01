package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets;
import dev.apexbot.network.FoodPackets;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;

/** Connects every {@link Extra}, and the drawing of builds, moves and selections, with the part of the game that it belongs to. */
public final class Extras implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		FoodOverlay food = new FoodOverlay();
		GuiParts.drawAround(VanillaHudElements.HEALTH_BAR, graphics -> { }, food::drawOnHealth);
		GuiParts.drawAround(VanillaHudElements.FOOD_BAR, food::drawBehindFood, food::drawOnFood);
		GuiParts.drawAround(VanillaHudElements.MOB_EFFECTS, graphics -> { }, EffectTimers::draw);
		ClientTickEvents.END_CLIENT_TICK.register(client -> food.tick());
		ClientPlayNetworking.registerGlobalReceiver(FoodPackets.Food.TYPE, (now, context) -> food.update(context.player(), now));
		ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> food.forget());
		Zoom.register();
		PictureInPictureRendererRegistry.register(context -> new BuildRenderer());
		PictureInPictureRendererRegistry.register(context -> new MoveRenderer());
		BoxesInWorld boxes = new BoxesInWorld();
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Boxes.TYPE, (now, context) -> boxes.update(now.boxes()));
		ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> client.execute(() -> boxes.update(List.of())));
		LevelExtractionEvents.END_EXTRACTION.register(context -> boxes.draw());
		ItemTooltipCallback.EVENT.register((item, context, flag, lines) -> FoodTooltip.add(item, lines));
	}
}
