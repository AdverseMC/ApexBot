package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.players;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.network.SkinLookup;
import dev.apexbot.network.SkinLookup.Account;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.util.StringUtil;

/**
 * {@code /nick}: any other name, with the skin of the account that has it, or a default one if there is none.
 * {@code /unnick}: back to the real name and skin, also after {@code /skin}.
 */
public final class NickCommand {
	/** Clients refuse longer ones. */
	private static final int MAX_LENGTH = 16;

	private NickCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		PermissionCheck operators = new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);
		dispatcher.register(
			Commands.literal("nick")
				.requires(Commands.hasPermission(operators))
				.then(
					Commands.argument("targets", EntityArgument.players())
						.then(
							// Without suggestions: it can be anything
							Commands.argument("nickname", Arguments.restOfLine()).executes(NickCommand::nick)
						)
				)
		);
		dispatcher.register(
			Commands.literal("unnick")
				.requires(Commands.hasPermission(operators))
				.executes(context -> unnick(context, List.of(CommandBlocks.person(context.getSource()))))
				.then(Commands.argument("targets", EntityArgument.players()).executes(context -> unnick(context, players(context, "targets"))))
		);
	}

	private static int nick(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = CommandBlocks.listening(context.getSource());
		String name = text(context, "nickname").trim();
		if (name.isEmpty() || name.length() > MAX_LENGTH || !StringUtil.filterText(name).equals(name)) {
			throw error("Nicknames have 1 to " + MAX_LENGTH + " characters");
		}

		List<ServerPlayer> targets = players(context, "targets");
		Accounts.find(source, name, targets, (players, answer) -> finish(source, players, name, answer));
		return targets.size();
	}

	private static void finish(final CommandSourceStack source, final List<ServerPlayer> players, final String name, final SkinLookup.Answer answer) {
		Account account = answer.account() != null ? answer.account() : new Account(name, Optional.empty());
		ApexBots mod = ApexBots.of(source.getServer());
		String problem = mod.nicknames().problem(players, account.name());
		if (problem != null) {
			source.sendFailure(Component.literal(problem));
			return;
		}

		// A repeating command block does this every tick, and everybody would be told about it each time
		if (players.stream().allMatch(player -> mod.nicknames().isShownAs(player, account))) {
			String still = answer.account() == null && answer.exists() ? ". Mojang still does not answer, so the skin stays a default one" : "";
			source.sendFailure(Component.literal((players.size() == 1 ? account.name() + " already has" : "All of those already have") + " that name and skin" + still));
			return;
		}

		String who = describe(players);
		players.forEach(player -> mod.nicknames().set(player, account));
		mod.markChanged();
		String skin = answer.account() != null ? ""
			: answer.exists() ? ", with a default skin because Mojang did not answer. Try again in a minute for the real one"
			: ", with a default skin because there is no such account";
		reply(source, who + " now " + name(account.name()) + note(skin));
	}
	private static int unnick(final CommandContext<CommandSourceStack> context, final List<ServerPlayer> targets) throws CommandSyntaxException {
		ApexBots mod = mod(context);
		List<ServerPlayer> players = targets.stream().filter(mod.nicknames()::hasNickname).toList();
		if (players.isEmpty()) {
			throw error(targets.size() == 1 ? targets.getFirst().getGameProfile().name() + " already has the real name and skin" : "All of those already have their real names and skins");
		}

		String who = describe(players);
		String before = players.getFirst().getGameProfile().name();
		players.forEach(mod.nicknames()::remove);
		mod.markChanged();
		String name = players.getFirst().getGameProfile().name();
		if (players.size() == 1 && name.equals(before)) {
			reply(context.getSource(), name(name) + " has the real skin again");
		} else {
			reply(context.getSource(), who + (players.size() == 1 ? " " + name(name) + " again" : " themselves again"));
		}

		return players.size();
	}

	private static String describe(final List<ServerPlayer> players) {
		return players.size() == 1 ? name(players.getFirst().getGameProfile().name()) + " is" : players.size() + " players are";
	}
}
