package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandArguments.onlyFighters;
import static dev.apexbot.command.CommandArguments.someBots;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.teach.Recording;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;

/** {@code /apexbot move}: recorded moves, and which bots know them. */
final class MoveCommand {
	private interface Lesson {
		int give(CommandContext<CommandSourceStack> context, String move, List<ApexBot> bots) throws CommandSyntaxException;
	}

	private MoveCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("move")
			.then(RecordCommand.create())
			.then(Commands.literal("list").executes(MoveCommand::list))
			.then(Commands.literal("info").then(word("move", MoveCommand::moveNames).executes(MoveCommand::info)))
			.then(Commands.literal("delete").then(word("move", MoveCommand::moveNames).executes(MoveCommand::delete)))
			.then(lesson("teach", words("bots", CommandArguments::fighterNames), MoveCommand::teach))
			.then(lesson("forget", words("bots", MoveCommand::pupilNames), MoveCommand::forget))
			.then(lesson("use", words("bots", CommandArguments::fighterNames), MoveCommand::use));
	}

	private static ArgumentBuilder<CommandSourceStack, ?> lesson(final String name, final ArgumentBuilder<CommandSourceStack, ?> bots, final Lesson lesson) {
		return Commands.literal(name)
			.then(word("move", MoveCommand::moveNames).then(bots.executes(context -> lesson.give(context, text(context, "move"), onlyFighters(someBots(context))))));
	}

	private static List<String> moveNames(final MinecraftServer server) {
		return ApexBots.of(server).moves().names();
	}

	private static List<ApexBot> pupils(final MinecraftServer server, final String move) {
		return ApexBots.of(server).manager().all().stream().filter(bot -> bot.hasBrain() && bot.moves().names().stream().anyMatch(move::equalsIgnoreCase)).toList();
	}

	/** Only those who know the move. */
	private static List<String> pupilNames(final MinecraftServer server, final String move) {
		List<ApexBot> pupils = pupils(server, move);
		Stream<String> names = pupils.stream().flatMap(bot -> Stream.of(bot.name(), bot.body().player().getGameProfile().name()));
		return Stream.concat(pupils.size() > 1 ? Stream.of("@a") : Stream.empty(), names).distinct().toList();
	}

	/** Or an error, if it is no use. */
	private static void check(final CommandContext<CommandSourceStack> context, final String move) throws CommandSyntaxException {
		if (!mod(context).moves().contains(move)) {
			throw error("There is no move named " + move + ". Record one with /apexbot move record " + move);
		}

		String problem = bots(context).moveBook().problem(move);
		if (problem != null) {
			throw error("Move " + move + " cannot be used: " + problem);
		}
	}

	private static String items(final CommandContext<CommandSourceStack> context, final String move) {
		String items = bots(context).moveBook().items(move).stream().map(item -> item.getHoverName().getString()).distinct().collect(Collectors.joining(", "));
		return items.isEmpty() ? "nothing" : items;
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		List<String> names = mod(context).moves().names();
		show(context.getSource(), names.isEmpty() ? "There are no moves yet. Record one with " + command("/apexbot move record <name>") : title("Moves: ") + Paint.names(names));
		return names.size();
	}

	private static int info(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String move = text(context, "move");
		check(context, move);
		List<ApexBot> pupils = pupils(context.getSource().getServer(), move);
		String success = pupils.size() > 5
			? pupils.size() + " bots"
			: pupils.isEmpty() ? "nobody" : pupils.stream().map(bot -> name(bot.label()) + note(" (" + bot.moves().success(move) + ")")).collect(Collectors.joining(", "));
		show(
			context.getSource(),
			title("Move " + move + ": ") + String.join(", ", bots(context).moveBook().describe(move)) + title("\nNeeds: ") + items(context, move) + title("\nKnown by: ") + success
		);
		return 1;
	}

	private static int delete(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String move = text(context, "move");
		if (!mod(context).moves().contains(move)) {
			throw error("There is no move named " + move);
		}

		if (!mod(context).moves().remove(move)) {
			throw error("Move " + move + " could not be deleted. The server log says why");
		}

		bots(context).moveBook().problem(move);
		reply(context.getSource(), "Deleted move " + name(move));
		return 1;
	}

	private static int teach(final CommandContext<CommandSourceStack> context, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		check(context, move);
		bots.forEach(bot -> bots(context).teach(bot, move));
		reply(context.getSource(), "Taught " + name(move) + " to " + names(bots) + ". For it, they need: " + items(context, move));
		return bots.size();
	}

	private static int forget(final CommandContext<CommandSourceStack> context, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		List<ApexBot> pupils = bots.stream().filter(bot -> bots(context).unteach(bot, move)).toList();
		if (pupils.isEmpty()) {
			throw error("None of those knows " + move);
		}

		reply(context.getSource(), "Forgot " + name(move) + ": " + names(pupils));
		return pupils.size();
	}

	/** Not only when they feel like it. */
	private static int use(final CommandContext<CommandSourceStack> context, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		check(context, move);
		List<ApexBot> fighters = bots.stream().filter(ApexBot::isFighting).toList();
		if (fighters.isEmpty()) {
			throw error("None of those is fighting. Start with /apexbot start <bot> <targets>");
		}

		fighters.forEach(bot -> bot.moves().request(move));
		reply(context.getSource(), "Using " + name(move) + " as soon as it fits, within 20 seconds: " + names(fighters));
		return fighters.size();
	}
}
