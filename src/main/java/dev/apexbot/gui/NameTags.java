package dev.apexbot.gui;

import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.Command;
import dev.apexbot.text.Paint;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/**
 * {@code /nametag on} and {@code off}: whether this player sees names above heads, and the health below them. Drawing them takes time in large fights. The command
 * belongs to the client: the server never hears of it, and nobody else sees a difference.
 */
public final class NameTags implements ClientModInitializer {
	private static final String KEY = "nametags";
	private static final String ON = "on";
	private static final String OFF = "off";

	private static boolean hidden = MenuFile.get(KEY).equals(OFF);

	@Override
	public void onInitializeClient() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registries) -> dispatcher.register(
			ClientCommands.literal("nametag")
				.executes(context -> tell(context.getSource(), "Name tags are "))
				.then(ClientCommands.literal(ON).executes(context -> set(context.getSource(), false)))
				.then(ClientCommands.literal(OFF).executes(context -> set(context.getSource(), true)))
		));
	}

	/** Asked for everything in view, in every frame. */
	public static boolean areHidden() {
		return hidden;
	}

	private static int set(final FabricClientCommandSource source, final boolean hide) {
		hidden = hide;
		MenuFile.set(KEY, hide ? OFF : ON);
		return tell(source, "Name tags are now ");
	}

	private static int tell(final FabricClientCommandSource source, final String start) {
		source.sendFeedback(Paint.text(start + value(hidden ? OFF : ON), Paint.PLAIN));
		return Command.SINGLE_SUCCESS;
	}
}
