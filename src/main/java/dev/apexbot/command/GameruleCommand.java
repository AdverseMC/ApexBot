package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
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
import dev.apexbot.config.Gamerules;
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
		Gamerules global = bots(context).globalRules();
		StringBuilder text = new StringBuilder(title("Gamerules for all bots and teams:"));
		for (Gamerule rule : Gamerule.values()) {
			text.append("\n  ").append(name(rule.id())).append(" = ").append(describe(global.get(rule)));
		}

		for (ApexBot bot : bots(context).all()) {
			for (Gamerule rule : Gamerule.ofBots()) {
				if (bot.hasBrain() && bot.rules().isSet(rule)) {
					text.append("\n").append(note(bot.label() + ": ")).append(name(rule.id())).append(" = ").append(describe(bot.rules().get(rule)));
				}
			}
		}

		text.append(ownFriendlyFire(context));
		show(context.getSource(), text.toString());
		return Gamerule.values().length;
	}

	/** One line for each team that has its own setting. */
	private static String ownFriendlyFire(final CommandContext<CommandSourceStack> context) {
		BotTeams teams = mod(context).teams();
		StringBuilder text = new StringBuilder();
		for (PlayerTeam team : teams.all()) {
			Boolean own = teams.ownFriendlyFire(team);
			if (own != null) {
				text.append("\n").append(note("Team " + BotTeams.displayName(team) + ": ")).append(name(Gamerule.FRIENDLY_FIRE.id())).append(" = ").append(describe(own));
			}
		}

		return text.toString();
	}

	private static int showGamerule(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Gamerule rule = rule(context);
		show(context.getSource(), name(rule.id()) + " = " + describe(bots(context).globalRules().get(rule)) + (rule.isForTeams() ? ownFriendlyFire(context) : ""));
		return 1;
	}

	private static int setGamerule(final CommandContext<CommandSourceStack> context, final String scope) throws CommandSyntaxException {
		boolean global = scope.equalsIgnoreCase("global");
		if (!global && !text(context, "rule").equalsIgnoreCase("all") && rule(context).isForTeams()) {
			return setFriendlyFire(context, scope);
		}

		ApexBot bot = global ? null : CommandArguments.onlyFighters(List.of(CommandArguments.oneBot(context, scope))).getFirst();
		Gamerules rules = global ? bots(context).globalRules() : bot.rules();
		String where = global ? "" : " for " + name(bot.label());
		Boolean value = value(context);

		if (text(context, "rule").equalsIgnoreCase("all")) {
			if (value == null) {
				rules.reset();
				reply(context.getSource(), "Reset " + name("all") + " gamerules" + where);
			} else {
				Gamerule.ofBots().forEach(rule -> rules.set(rule, value));
				reply(context.getSource(), "Set " + name("all") + " gamerules to " + describe(value) + where);
			}

			return Gamerule.values().length;
		}

		Gamerule rule = rule(context);
		if (value == null && !rule.canBeAutomatic()) {
			throw error(rule.id() + " can only be true or false");
		}

		rules.set(rule, value);
		reply(context.getSource(), name(rule.id()) + " = " + describe(value) + where);
		return 1;
	}

	private static @Nullable Boolean value(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return switch (text(context, "value").toLowerCase(Locale.ROOT)) {
			case "true", "1", "on", "yes" -> Boolean.TRUE;
			case "false", "0", "off", "no" -> Boolean.FALSE;
			case "auto" -> null;
			default -> throw error("The value must be true, false or auto, not " + text(context, "value"));
		};
	}

	/** For one team. Automatic means: like all teams. */
	private static int setFriendlyFire(final CommandContext<CommandSourceStack> context, final String name) throws CommandSyntaxException {
		BotTeams teams = mod(context).teams();
		PlayerTeam team = teams.get(name);
		if (team == null) {
			throw error("There is no team named " + name + ". " + Gamerule.FRIENDLY_FIRE.id() + " is set for teams, not for bots");
		}

		Boolean value = value(context);
		teams.setFriendlyFire(team, value);
		reply(
			context.getSource(),
			name(Gamerule.FRIENDLY_FIRE.id()) + " = " + describe(team.isAllowFriendlyFire()) + " for team " + name(BotTeams.displayName(team)) + (value == null ? ", like all teams" : "")
		);
		return 1;
	}
}
