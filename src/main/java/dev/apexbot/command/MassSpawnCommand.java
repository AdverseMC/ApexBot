package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.apexbot.ApexBots;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.team.BotTeams;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/** {@code /apexbot mass_spawn} and {@code /apexbot team mass_spawn}. */
final class MassSpawnCommand {
	private static final int MAX = 1000;

	private MassSpawnCommand() {
	}

	static RequiredArgumentBuilder<CommandSourceStack, Integer> count() {
		return Commands.argument("number_of_bots", Arguments.wholeNumber(1, MAX));
	}

	static int spawn(final CommandContext<CommandSourceStack> context, final @Nullable PlayerTeam team) {
		CommandSourceStack source = context.getSource();
		ApexBots mod = mod(context);
		int count = context.getArgument("number_of_bots", Integer.class);
		String where = team == null ? "" : " in team " + name(BotTeams.displayName(team));
		reply(source, "Spawning " + bots(count) + where);
		mod.massSpawner().spawn(
			count, source.getLevel(), source.getPosition(), source.getRotation().y, accounts(mod),
			bot -> {
				// It may have been deleted since
				if (team != null && mod.teams().get(BotTeams.displayName(team)) == team) {
					TeamCommand.join(mod, team, bot.player());
				}
			},
			result -> {
				String skins = result.plain() == 0 ? ""
					: result.more() ? ". " + result.plain() + " have a default skin for now, because Mojang limits how many it gives out. Theirs follow bit by bit"
					: ". " + result.plain() + " have a default skin, because Mojang did not answer";
				reply(source, "Spawned " + bots(result.spawned()) + where + note(skins));
			}
		);
		return count;
	}

	/** Null if the server should not ask Mojang. */
	static MassSpawner.@Nullable Accounts accounts(final ApexBots mod) {
		return mod.config().server().lookUpSkins ? new MassSpawner.Accounts(mod.skins()::lookUp, mod.knownAccounts()) : null;
	}

	static String bots(final int count) {
		return count + (count == 1 ? " bot" : " bots");
	}
}
