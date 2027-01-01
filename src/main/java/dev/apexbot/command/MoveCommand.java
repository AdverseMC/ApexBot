package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.report;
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
		Done give(CommandSourceStack source, String move, List<ApexBot> bots) throws CommandSyntaxException;
	}

	private MoveCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("move")
			.then(RecordCommand.create())
			.then(Commands.literal("list").executes(MoveCommand::list))
			.then(Commands.literal("info").then(word("move", MoveCommand::moveNames).executes(MoveCommand::info)))
			.then(Commands.literal("delete").then(word("move", MoveCommand::moveNames).executes(context -> report(context, MoveActions.delete(context.getSource(), text(context, "move"))))))
			.then(
				Commands.literal("rename")
					.then(word("move", MoveCommand::moveNames).then(Commands.argument("new_name", Arguments.word()).executes(context -> report(context, MoveActions.rename(context.getSource(), text(context, "move"), text(context, "new_name"))))))
			)
			.then(lesson("teach", words("bots", MoveCommand::botsAndTeams), MoveActions::teach))
			.then(lesson("forget", words("bots", MoveCommand::pupilNames), MoveActions::forget))
			.then(
				Commands.literal("frequency").then(
					word("move", MoveCommand::moveNames).then(
						word("seconds", server -> List.of(MoveActions.AUTOMATIC, "5", "10", "20", "30", "60")).then(
							words("bots", MoveCommand::botsAndTeams).executes(context -> report(
								context, MoveActions.setFrequency(context.getSource(), text(context, "move"), text(context, "seconds"), MoveActions.bots(context.getSource(), text(context, "bots")))
							))
						)
					)
				)
			)
			.then(lesson("use", words("bots", MoveCommand::botsAndTeams), MoveActions::use))
			.then(lesson("give", words("bots", MoveCommand::botsAndTeams), MoveActions::give));
	}

	private static ArgumentBuilder<CommandSourceStack, ?> lesson(final String name, final ArgumentBuilder<CommandSourceStack, ?> bots, final Lesson lesson) {
		return Commands.literal(name)
			.then(word("move", MoveCommand::moveNames).then(bots.executes(context -> report(context, lesson.give(context.getSource(), text(context, "move"), MoveActions.bots(context.getSource(), text(context, "bots")))))));
	}

	private static List<String> moveNames(final MinecraftServer server) {
		return ApexBots.of(server).moves().names();
	}

	private static List<String> botsAndTeams(final MinecraftServer server) {
		return Stream.concat(CommandArguments.fighterNames(server).stream(), TeamCommand.teamNames(server).stream()).distinct().toList();
	}

	/** Only those who know the move. */
	private static List<String> pupilNames(final MinecraftServer server, final String move) {
		List<ApexBot> pupils = MoveActions.pupils(server, move);
		Stream<String> names = pupils.stream().flatMap(bot -> Stream.of(bot.name(), bot.body().player().getGameProfile().name()));
		return Stream.concat(pupils.size() > 1 ? Stream.of("@a") : Stream.empty(), names).distinct().toList();
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		List<String> names = mod(context).moves().names();
		show(context.getSource(), names.isEmpty() ? "There are no moves yet. Record one with " + command("/apexbot move record <name>") : title("Moves: ") + Paint.names(names));
		return names.size();
	}

	private static int info(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String move = text(context, "move");
		MoveActions.checkUsable(context.getSource(), move);
		List<ApexBot> pupils = MoveActions.pupils(context.getSource().getServer(), move);
		String success = pupils.size() > 5
			? pupils.size() + " bots"
			: pupils.isEmpty() ? "nobody" : pupils.stream().map(bot -> name(bot.label()) + note(" (" + MoveActions.describe(bot, move) + ")")).collect(Collectors.joining(", "));
		show(
			context.getSource(),
			title("Move " + move + ": ") + String.join(", ", mod(context).manager().moveBook().describe(move)) + title("\nNeeds: ") + MoveActions.items(context.getSource(), move) + title("\nKnown by: ") + success
		);
		return 1;
	}
}