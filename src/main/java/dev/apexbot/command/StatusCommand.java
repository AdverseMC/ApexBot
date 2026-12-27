package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.BotReport;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Gamerule;
import dev.apexbot.team.BotTeams;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.Team;

/** {@code /apexbot stats}, what a bot is set to, and {@code /apexbot debug}, what goes on inside it. */
final class StatusCommand {
	private static final int MAX_NAMES = 10;

	private StatusCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> stats() {
		return Commands.literal("stats").then(word("bot", StatusCommand::names).executes(StatusCommand::showStats));
	}

	static LiteralArgumentBuilder<CommandSourceStack> debug() {
		return Commands.literal("debug").executes(StatusCommand::debugAll).then(word("bot", StatusCommand::names).executes(StatusCommand::debugBot));
	}

	private static Collection<String> names(final MinecraftServer server) {
		return ApexBots.of(server).bodies().all().stream().map(BotBody::name).toList();
	}

	private static ApexBot bot(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return CommandArguments.oneBot(context, text(context, "bot"));
	}

	private static int showStats(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ApexBot bot = bot(context);
		ServerPlayer player = bot.body().player();
		Team team = BotTeams.of(player);
		BotReport report = new BotReport(bot.label() + ": " + bot.state().id(), 0L);
		if (bot.hasBrain()) {
			report.topic("Difficulty").add(bot.difficulty());
			report.topic("Combat mode").add(bot.modeLabel());
		} else {
			report.topic("AI").add("none, it only does what /bot tells it");
		}

		report.topic("Team").add(team == null ? "none" : BotTeams.displayName(team) + (team.isAllowFriendlyFire() ? ", friendly fire" : ""));
		report.topic("Health").add(String.format(Locale.ROOT, "%.1f", player.getHealth()));
		report.topic("Position").add(player.blockPosition().toShortString() + " in " + player.level().dimension().identifier().getPath());
		if (bot.hasBrain()) {
			report.topic("Targets").add(describe(player, List.copyOf(bot.targets())));
			report.topic("Gamerules");
			for (Gamerule rule : Gamerule.ofBots()) {
				report.line(name(rule.id()) + " = " + GameruleCommand.describe(bot.rules().get(rule)) + note(origin(mod(context), bot, rule)));
			}
		}

		show(context.getSource(), report.text());
		return 1;
	}

	/** Nothing if it is the same for all bots. */
	private static String origin(final ApexBots mod, final ApexBot bot, final Gamerule rule) {
		String origin = GameruleScope.of(mod, bot).origin(rule);
		return bot.rules().isSet(rule) ? " (this bot)" : origin.startsWith("team ") ? " (" + origin + ")" : "";
	}

	private static String describe(final ServerPlayer player, final List<UUID> targets) {
		if (targets.isEmpty()) {
			return "none";
		}

		String names = targets.stream()
			.limit(MAX_NAMES)
			.map(id -> player.level().getEntityInAnyDimension(id) instanceof Entity entity ? entity.getName().getString() : id.toString())
			.collect(Collectors.joining(", "));
		return targets.size() > MAX_NAMES ? names + " and " + (targets.size() - MAX_NAMES) + " more" : names;
	}

	private static int debugBot(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		show(context.getSource(), bot(context).describe());
		return 1;
	}

	private static int debugAll(final CommandContext<CommandSourceStack> context) {
		show(context.getSource(), bots(context).describe());
		return bots(context).all().size();
	}
}
