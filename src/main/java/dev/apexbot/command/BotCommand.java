package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandArguments.position;
import static dev.apexbot.command.CommandArguments.someBots;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.text.Paint;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.phys.Vec3;

/** {@code /bot}: bots as plain fake players, without a brain of their own. What to do is in {@link OrderCommands}, and everything about fighting in {@link ApexBotCommand}. */
public final class BotCommand {
	private static final Component REMOVED = Component.literal("Removed by command");

	private BotCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher, final CommandBuildContext registries) {
		LiteralArgumentBuilder<CommandSourceStack> command = Commands.literal("bot")
			.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
			.then(
				Commands.literal("spawn")
					.then(
						Commands.argument("name", Arguments.word())
							.executes(once(context -> spawn(context, CommandBlocks.place(context.getSource()))))
							.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> spawn(context, position(context)))))
					)
			)
			.then(Commands.literal("remove").then(words("bots", CommandArguments::botNames).executes(BotCommand::remove)))
			.then(Commands.literal("removeall").executes(BotCommand::removeAll))
			.then(Commands.literal("list").executes(BotCommand::list))
			.then(BuildCommand.create(registries))
			.then(HelpCommand.create("/bot", HelpCommand.BOT))
			.then(Commands.literal("verify").executes(once(context -> MirrorCheck.start(context.getSource()))));
		OrderCommands.addTo(command);
		dispatcher.register(command);
	}

	private static int spawn(final CommandContext<CommandSourceStack> context, final Vec3 position) throws CommandSyntaxException {
		CommandSourceStack source = CommandBlocks.listening(context.getSource());
		BotSpawnRequest request = BotSpawnRequest.of(text(context, "name"), source.getLevel(), position, source.getRotation().y, 0.0F);
		return CommandText.reportSpawn(source, mod(context).bodies().spawnWithSkin(request).thenApply(body -> {
			bots(context).spawned(body, false);
			return body;
		}), "Spawned %s");
	}

	private static int remove(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		List<ApexBot> bots = someBots(context);
		// Leaving ends the nickname
		String names = names(bots);
		bots.forEach(bot -> bot.body().despawn(REMOVED));
		reply(context.getSource(), "Removed " + names);
		return bots.size();
	}

	private static int removeAll(final CommandContext<CommandSourceStack> context) {
		mod(context).massSpawner().cancelAll();
		int count = mod(context).bodies().despawnAll(REMOVED);
		reply(context.getSource(), "Removed " + count + " bots");
		return count;
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		Collection<BotBody> bots = mod(context).bodies().all();
		CommandText.show(context.getSource(), title(bots.size() + " bots: ") + Paint.names(bots.stream().map(BotBody::label).toList()));
		return bots.size();
	}
}
