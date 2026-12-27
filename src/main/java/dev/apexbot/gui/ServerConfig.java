package dev.apexbot.gui;

import dev.apexbot.config.Config;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Key;
import dev.apexbot.network.ConfigPackets;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The operator's side of {@code /apexbot config}: shows the server's settings on the config screen, and sends back what was changed. */
public final class ServerConfig implements ClientModInitializer {
	/** What was sent to the server, until it answers. */
	private record Sent(ConfigScreen screen, Map<Key, String> values) {
	}

	private @Nullable Sent sent;
	/** What the server had when it last told, or saved. */
	private int revision;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(ConfigPackets.Open.TYPE, (open, context) -> this.open(context.client(), open));
		ClientPlayNetworking.registerGlobalReceiver(ConfigPackets.Answer.TYPE, (answer, context) -> this.answered(context.client(), answer));
	}

	private void open(final Minecraft client, final ConfigPackets.Open open) {
		if (open.fingerprint() != Config.fingerprint()) {
			client.gui.setScreen(new AlertScreen(
				() -> client.gui.setScreen(null),
				Component.literal("Different versions of ApexBot"),
				SettingText.warning("The server has other settings or defaults than your game. Install the same version of ApexBot as on the server.")
			));
			return;
		}

		this.revision = open.revision();
		client.gui.setScreen(ConfigScreen.open(
			client.gui.screen() instanceof MainScreen menu ? menu : null,
			ConfigScreen.isOnOtherServer() ? "ApexBot settings of this server" : "ApexBot settings",
			new ConfigEditor(open.values(), open.problem().orElse(null)),
			screen -> {
				this.sent = new Sent(screen, screen.editor().everythingSet());
				ClientPlayNetworking.send(new ConfigPackets.Save(this.revision, screen.editor().changes()));
				screen.setWaiting(true);
			}
		));
	}

	private void answered(final Minecraft client, final ConfigPackets.Answer answer) {
		Sent answered = this.sent;
		if (answered == null) {
			return;
		}

		this.sent = null;
		ConfigScreen screen = answered.screen();
		if (answer.problem().isPresent()) {
			// Back on the screen, everything that was changed is still there
			client.gui.setScreen(new AlertScreen(
				() -> client.gui.setScreen(screen), Component.literal("The settings were not saved"), SettingText.warning(answer.problem().get())
			));
		} else {
			screen.editor().wasSaved(answered.values());
			this.revision = screen.editor().revision();
		}

		screen.setWaiting(false);
	}
}
