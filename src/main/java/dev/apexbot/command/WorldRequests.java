package dev.apexbot.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.network.Answer;
import dev.apexbot.network.WorldPackets.Action;
import dev.apexbot.network.WorldPackets.Ask;
import dev.apexbot.network.WorldPackets.Part;
import dev.apexbot.network.WorldPackets.State;
import dev.apexbot.text.Paint;
import dev.apexbot.world.Kind;
import dev.apexbot.world.WorldFiles;
import dev.apexbot.world.WorldFiles.Amount;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Does what players ask for on the World screen. The same as {@code /apexbot world}, for the same people. */
public final class WorldRequests {
	private WorldRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "change what belongs to this world");
		if (refusal != null) {
			return ask.action() == Action.LIST ? new State(Optional.of(refusal), List.of(), 0, 0) : new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		try {
			Done done = switch (ask.action()) {
				case LIST -> null;
				case EXPORT -> WorldActions.exportToWorld(source, ask.what());
				case IMPORT -> WorldActions.importFromWorld(source, ask.what());
				case DELETE -> WorldActions.delete(source, ask.what());
			};
			if (done == null) {
				return state(ApexBots.of(source.getServer()));
			}

			CommandText.reply(source, done.text());
			return new Answer(true, Paint.text(done.text(), Paint.PLAIN).getString());
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	private static State state(final ApexBots mod) {
		WorldFiles files = mod.worldFiles();
		return new State(Optional.empty(), Stream.of(Kind.values()).map(kind -> {
			Amount inWorld = files.ofWorld(kind);
			Amount own = files.own(kind);
			return new Part(kind.id(), inWorld.count(), inWorld.bytes(), own.count(), own.bytes());
		}).toList(), mod.bodies().all().size(), mod.teams().all().size());
	}
}
