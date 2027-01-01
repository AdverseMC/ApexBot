package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.suggest;
import static dev.apexbot.command.CommandText.suggestWord;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.BotManager;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.text.Paint;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Names, lists of names and bots: the arguments that all parts of {@code /apexbot} share. */
final class CommandArguments {
	private static final int MAX_NAMES = 20;

	private CommandArguments() {
	}

	static RequiredArgumentBuilder<CommandSourceStack, String> word(final String name, final Function<MinecraftServer, Collection<String>> options) {
		return Commands.argument(name, Arguments.word()).suggests(Arguments.suggestions((server, builder) -> suggest(options.apply(server), builder)));
	}

	static RequiredArgumentBuilder<CommandSourceStack, String> words(final String name, final Function<MinecraftServer, Collection<String>> options) {
		return Commands.argument(name, Arguments.restOfLine())
			.suggests(Arguments.suggestions((server, builder) -> suggestWord(options.apply(server), builder)));
	}

	/** @param options gets the word before the ones being typed too */
	static RequiredArgumentBuilder<CommandSourceStack, String> words(final String name, final BiFunction<MinecraftServer, String, Collection<String>> options) {
		return Commands.argument(name, Arguments.restOfLine()).suggests(Arguments.suggestions((server, builder) -> {
			String before = builder.getInput().substring(0, builder.getStart()).trim();
			return suggestWord(options.apply(server, before.substring(before.lastIndexOf(' ') + 1)), builder);
		}));
	}

	static List<String> botNames(final MinecraftServer server) {
		return Stream.concat(Stream.of("@a"), ApexBots.of(server).bodies().all().stream().flatMap(bot -> Stream.of(bot.name(), bot.player().getGameProfile().name()))).distinct().toList();
	}

	/** Only bots that can fight. */
	static List<String> fighterNames(final MinecraftServer server) {
		return Stream.concat(
			Stream.of("@a"),
			ApexBots.of(server).manager().all().stream().filter(ApexBot::hasBrain).flatMap(bot -> Stream.of(bot.name(), bot.body().player().getGameProfile().name()))
		).distinct().toList();
	}

	static List<String> anyone(final MinecraftServer server) {
		return Stream.concat(Stream.of("@a", "@p", "@s"), Stream.of(server.getPlayerNames())).distinct().toList();
	}

	static String text(final CommandContext<CommandSourceStack> context, final String argument) {
		return StringArgumentType.getString(context, argument);
	}

	/** The argument "position". */
	static Vec3 position(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Vec3 position = Vec3Argument.getVec3(context, "position");
		if (!Level.isInSpawnableBounds(BlockPos.containing(position))) {
			throw error("That position is outside of the world");
		}

		return position;
	}

	static ApexBots mod(final CommandContext<CommandSourceStack> context) {
		return ApexBots.of(context.getSource().getServer());
	}

	static BotManager bots(final CommandContext<CommandSourceStack> context) {
		return mod(context).manager();
	}

	/** By its own name or by its nickname. */
	static @Nullable BotBody bot(final MinecraftServer server, final String name) {
		ApexBots mod = ApexBots.of(server);
		BotBody bot = mod.bodies().get(name);
		return bot != null ? bot : mod.nicknames().named(name).stream().filter(BotBody.class::isInstance).map(BotBody.class::cast).findFirst().orElse(null);
	}

	static ApexBot oneBot(final CommandContext<CommandSourceStack> context, final String name) throws CommandSyntaxException {
		BotBody bot = bot(context.getSource().getServer(), name);
		if (bot == null) {
			throw error("There is no bot named " + name);
		}

		return bots(context).of(bot);
	}

	static List<Entity> someone(final CommandContext<CommandSourceStack> context, final String argument) throws CommandSyntaxException {
		return someone(context.getSource(), text(context, argument));
	}

	static List<Entity> someone(final CommandSourceStack source, final String who) throws CommandSyntaxException {
		return PlayerList.resolve(source, PlayerList.split(who), source.getServer().getPlayerList().getPlayers());
	}

	/**
	 * Reads an {@code EntityArgument.players()}. That brings vanilla's completions, but only knows current names and one
	 * player for each. Nicknames can be shared, and the real names still work too.
	 */
	static List<ServerPlayer> players(final CommandContext<CommandSourceStack> context, final String argument) throws CommandSyntaxException {
		String typed = context.getNodes().stream().filter(node -> node.getNode().getName().equals(argument)).findFirst().orElseThrow().getRange().get(context.getInput());
		String target = typed.startsWith("@") ? typed : new StringReader(typed).readString();
		return PlayerList.resolve(context.getSource(), List.of(target), List.of()).stream().map(ServerPlayer.class::cast).toList();
	}

	static List<ApexBot> someBots(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return someBots(context, PlayerList.split(text(context, "bots")));
	}

	static List<ApexBot> someBots(final CommandContext<CommandSourceStack> context, final List<String> words) throws CommandSyntaxException {
		List<ServerPlayer> everyBot = bots(context).all().stream().map(bot -> bot.body().player()).toList();
		return onlyBots(context.getSource(), PlayerList.resolve(context.getSource(), words, everyBot));
	}

	static List<ApexBot> onlyBots(final CommandSourceStack source, final List<Entity> entities) throws CommandSyntaxException {
		BotManager manager = ApexBots.of(source.getServer()).manager();
		List<ApexBot> result = entities.stream().filter(BotBody.class::isInstance).map(entity -> manager.of((BotBody)entity)).toList();
		if (result.isEmpty()) {
			throw error("None of those is a bot");
		}

		return result;
	}

	/** Leaves out bots from {@code /bot spawn}, for commands that mean nothing to them. An error if nobody else is left. */
	static List<ApexBot> onlyFighters(final List<ApexBot> bots) throws CommandSyntaxException {
		List<ApexBot> fighters = bots.stream().filter(ApexBot::hasBrain).toList();
		if (fighters.isEmpty() && !bots.isEmpty()) {
			String who = bots.size() == 1 ? bots.getFirst().label() + " was" : "Those bots were";
			throw error(who + " spawned with /bot, and can only do what /bot tells them. For bots that fight, use /apexbot spawn");
		}

		return fighters;
	}

	/** Or just how many, if there are too many to read. */
	static String names(final Collection<ApexBot> bots) {
		return bots.size() > MAX_NAMES ? bots.size() + " bots" : Paint.names(bots.stream().map(ApexBot::label).toList());
	}
}
