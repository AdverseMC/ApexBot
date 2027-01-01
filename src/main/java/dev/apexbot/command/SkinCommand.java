package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.players;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.name;

import com.mojang.authlib.properties.Property;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.network.SkinLookup;
import dev.apexbot.network.SkinLookup.Account;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** {@code /skin}: the skin of any Minecraft account, without its name. {@code /unnick} undoes it. */
public final class SkinCommand {
	private SkinCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("skin")
				.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
				.then(
					Commands.argument("targets", EntityArgument.players())
						// Without suggestions: it can be any of millions
						.then(Commands.argument("chosen_player", Arguments.word()).executes(SkinCommand::skin))
				)
		);
	}

	private static int skin(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = CommandBlocks.listening(context.getSource());
		String name = text(context, "chosen_player");
		List<ServerPlayer> targets = players(context, "targets");
		Accounts.find(source, name, targets, (players, answer) -> finish(source, players, name, answer));
		return targets.size();
	}

	private static void finish(final CommandSourceStack source, final List<ServerPlayer> players, final String name, final SkinLookup.Answer answer) {
		if (answer.account() == null) {
			source.sendFailure(Component.literal(answer.exists() ? "Mojang's servers did not answer. Try again in a minute" : "There is no Minecraft account named " + name));
			return;
		}

		String owner = answer.account().name();
		Property skin = answer.account().skin().filter(SkinCommand::hasSkin).orElse(null);
		if (skin == null) {
			// Clients would show the default skin that belongs to the target instead
			source.sendFailure(Component.literal(owner + " has never chosen a skin, so there is none to copy"));
			return;
		}

		ApexBots mod = ApexBots.of(source.getServer());
		if (players.stream().allMatch(player -> mod.nicknames().isShownAs(player, new Account(player.getGameProfile().name(), Optional.of(skin))))) {
			source.sendFailure(Component.literal(players.size() == 1 ? players.getFirst().getGameProfile().name() + " already has that skin" : "All of those already have that skin"));
			return;
		}

		players.forEach(player -> mod.nicknames().setSkin(player, skin));
		mod.markChanged();
		String who = players.size() == 1 ? name(players.getFirst().getGameProfile().name()) + " now has" : players.size() + " players now have";
		reply(source, who + " the skin of " + name(owner));
	}

	/** Mojang also signs that an account has none. */
	private static boolean hasSkin(final Property textures) {
		return new String(Base64.getDecoder().decode(textures.value()), StandardCharsets.UTF_8).contains("\"SKIN\"");
	}
}
