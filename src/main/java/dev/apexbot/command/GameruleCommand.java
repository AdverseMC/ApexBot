package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/** {@code /apexbot gamerule}. */
final class GameruleCommand {
	private static final List<String> VALUES = List.of("true", "false", "auto");

	private GameruleCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("gamerule")
			.executes(GameruleCommand::listGamerules)
			.then(
				word("rule", server -> Stream.concat(Gamerule.ids().stream(), Stream.of("all")).toList())
					.executes(GameruleCommand::showGamerule)
					.then(
						word("value", server -> VALUES)
							.executes(context -> setGamerule(context, "global"))
							.then(
								word("scope", server -> scopes(ApexBots.of(server)))
									.executes(context -> setGamerule(context, text(context, "scope")))
							)
					)
			);
	}

	private static List<String> scopes(final ApexBots mod) {
		return Stream.of(Stream.of("global"), mod.manager().all().stream().filter(ApexBot::hasBrain).map(ApexBot::name), mod.teams().all().stream().map(BotTeams::displayName)).flatMap(names -> names).distinct().toList();
	}

	static String describe(final @Nullable Boolean value) {
		return Paint.value(value == null ? "auto" : value);
	}

	private static Gamerule rule(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Gamerule rule = Gamerule.byId(text(context, "rule"));
		if (rule == null) {
			throw error("Unknown gamerule " + text(context, "rule") + ". Use one of: " + String.join(", ", Gamerule.ids()));
		}

		return rule;
	}

	private static int listGamerules(final CommandContext<CommandSourceStack> context) {
		GameruleScope all = GameruleScope.all(mod(context));
		StringBuilder text = new StringBuilder(title("Gamerules for all bots and teams:"));
		for (Gamerule rule : Gamerule.values()) {
			text.append("\n  ").append(name(rule.id())).append(" = ").append(describe(all.get(rule)));
		}

		text.append(exceptions(all.mod(), List.of(Gamerule.values())));
		show(context.getSource(), text.toString());
		return Gamerule.values().length;
	}

	/** One line for each value that a team or a bot has for itself. */
	private static String exceptions(final ApexBots mod, final List<Gamerule> rules) {
		StringBuilder text = new StringBuilder();
		for (PlayerTeam team : mod.teams().all()) {
			appendOwn(text, "Team " + BotTeams.displayName(team), GameruleScope.of(mod, team), rules);
		}

		for (ApexBot bot : mod.manager().all()) {
			if (bot.hasBrain()) {
				appendOwn(text, bot.label(), GameruleScope.of(mod, bot), rules);
			}
		}

		return text.toString();
	}

	private static void appendOwn(final StringBuilder text, final String who, final GameruleScope scope, final List<Gamerule> rules) {
		for (Gamerule rule : rules) {
			if (scope.isSet(rule)) {
				text.append("\n").append(note(who + ": ")).append(name(rule.id())).append(" = ").append(describe(scope.get(rule)));
			}
		}
	}

	private static int showGamerule(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Gamerule rule = rule(context);
		GameruleScope all = GameruleScope.all(mod(context));
		show(context.getSource(), name(rule.id()) + " = " + describe(all.get(rule)) + exceptions(all.mod(), List.of(rule)));
		return 1;
	}

	private static int setGamerule(final CommandContext<CommandSourceStack> context, final String who) throws CommandSyntaxException {
		if (text(context, "rule").equalsIgnoreCase("all")) {
			GameruleScope scope = scope(context, who, null);
			Boolean value = value(context);
			if (value == null) {
				scope.resetAll();
				reply(context.getSource(), "Reset " + name("all") + " gamerules" + scope.where());
			} else {
				Gamerule.ofBots().forEach(rule -> scope.set(rule, value));
				reply(context.getSource(), "Set " + name("all") + " gamerules to " + describe(value) + scope.where());
			}

			return Gamerule.values().length;
		}

		Gamerule rule = rule(context);
		GameruleScope scope = scope(context, who, rule);
		Boolean value = value(context);
		if (value != null || rule.canBeAutomatic()) {
			reply(context.getSource(), set(scope, rule, value));
		} else if (scope.team() != null) {
			reply(context.getSource(), reset(scope, rule));
		} else {
			throw error(rule.id() + " can only be true or false");
		}

		return 1;
	}

	/** @return what to tell people about it */
	static String set(final GameruleScope scope, final Gamerule rule, final @Nullable Boolean value) {
		scope.set(rule, value);
		return name(rule.id()) + " = " + describe(value) + scope.where();
	}

	/** @return what to tell people about it */
	static String reset(final GameruleScope scope, final Gamerule rule) {
		scope.reset(rule);
		String origin = scope.origin(rule);
		return name(rule.id()) + " = " + describe(scope.get(rule)) + scope.where() + (origin.isEmpty() ? ", the default" : ", like " + origin);
	}

	private static @Nullable Boolean value(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return switch (text(context, "value").toLowerCase(Locale.ROOT)) {
			case "true", "1", "on", "yes" -> Boolean.TRUE;
			case "false", "0", "off", "no" -> Boolean.FALSE;
			case "auto" -> null;
			default -> throw error("The value must be true, false or auto, not " + text(context, "value"));
		};
	}

	/**
	 * If a bot and a team have the same name, the bot is meant, except for the rule only teams can have.
	 *
	 * @param rule null for all of them
	 */
	private static GameruleScope scope(final CommandContext<CommandSourceStack> context, final String who, final @Nullable Gamerule rule) throws CommandSyntaxException {
		ApexBots mod = mod(context);
		if (who.equalsIgnoreCase("global")) {
			return GameruleScope.all(mod);
		}

		boolean onlyTeams = rule != null && rule.isForTeams();
		if (!onlyTeams && CommandArguments.bot(context.getSource().getServer(), who) != null) {
			return GameruleScope.of(mod, CommandArguments.onlyFighters(List.of(CommandArguments.oneBot(context, who))).getFirst());
		}

		PlayerTeam team = mod.teams().get(who);
		if (team == null) {
			throw error(onlyTeams ? "There is no team named " + who + ". " + rule.id() + " is set for teams, not for bots" : "There is no bot or team named " + who);
		}

		return GameruleScope.of(mod, team);
	}
}
