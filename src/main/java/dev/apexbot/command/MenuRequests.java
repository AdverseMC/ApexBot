package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.network.Whose;
import dev.apexbot.network.Whose.Kind;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;

/** What the pages of the menu for all bots, a team or a single bot have in common on the server. */
final class MenuRequests {
	private MenuRequests() {
	}

	/** Null if that is not what was asked for, or if it is gone. */
	static @Nullable PlayerTeam team(final ApexBots mod, final Whose whose) {
		return whose.kind() == Kind.TEAM ? mod.teams().get(whose.name()) : null;
	}

	/** Null if that is not what was asked for, if it is gone, or if it cannot fight. */
	static @Nullable ApexBot bot(final ApexBots mod, final Whose whose) {
		return whose.kind() == Kind.BOT && mod.bodies().get(whose.name()) instanceof BotBody body && mod.manager().of(body).hasBrain() ? mod.manager().of(body) : null;
	}

	static boolean isGone(final ApexBots mod, final Whose whose) {
		return whose.kind() != Kind.ALL && team(mod, whose) == null && bot(mod, whose) == null;
	}

	static String goneText(final Whose whose) {
		return (whose.kind() == Kind.TEAM ? "Team " : "Bot ") + whose.name() + " is gone. Now showing all bots";
	}

	static Whose.Choices choices(final ApexBots mod, final Whose chosen) {
		return new Whose.Choices(
			chosen,
			mod.teams().all().stream().map(BotTeams::displayName).sorted(String.CASE_INSENSITIVE_ORDER).toList(),
			Difficulties.bots(mod, null).stream().map(ApexBot::name).sorted(String.CASE_INSENSITIVE_ORDER).toList()
		);
	}

	/** As Minecraft does with commands. But whoever clicked sees it on the page, and would only have their chat flooded. */
	static void tellOthers(final ServerPlayer player, final String done) {
		MinecraftServer server = player.level().getServer();
		GameRules rules = player.level().getGameRules();
		Component message = Component.translatable("chat.type.admin", player.getDisplayName(), Paint.text(done, Paint.PLAIN).getString()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
		if (rules.get(GameRules.SEND_COMMAND_FEEDBACK)) {
			server.getPlayerList().getPlayers().stream().filter(other -> other != player && server.getPlayerList().isOp(other.nameAndId())).forEach(other -> other.sendSystemMessage(message));
		}

		if (rules.get(GameRules.LOG_ADMIN_COMMANDS)) {
			server.sendSystemMessage(message);
		}
	}
}
