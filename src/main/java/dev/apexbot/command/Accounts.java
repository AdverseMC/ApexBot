package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.network.SkinLookup;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** For commands that do something to players once Mojang has told about an account. */
final class Accounts {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	private static final Predicate<String> POSSIBLE_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}").asMatchPredicate();
	private static final int TIMEOUT_SECONDS = 10;

	private Accounts() {
	}

	/** Does not ask for names that no account can have. Targets who leave in the meantime are left out. */
	static void find(final CommandSourceStack source, final String name, final List<ServerPlayer> targets, final BiConsumer<List<ServerPlayer>, SkinLookup.Answer> action) {
		MinecraftServer server = source.getServer();
		// Not the players themselves: whoever respawns is a new one
		List<UUID> ids = targets.stream().map(Entity::getUUID).toList();
		CompletableFuture<SkinLookup.Answer> answer = POSSIBLE_NAME.test(name)
			? ApexBots.of(server).skins().findAccount(name).completeOnTimeout(SkinLookup.NO_ANSWER, TIMEOUT_SECONDS, TimeUnit.SECONDS)
			: CompletableFuture.completedFuture(SkinLookup.NO_ACCOUNT);
		answer.thenAcceptAsync(found -> {
			List<ServerPlayer> players = ids.stream().map(server.getPlayerList()::getPlayer).filter(player -> player != null).toList();
			if (players.isEmpty()) {
				source.sendFailure(Component.literal("Nobody of those is online any more"));
			} else {
				action.accept(players, found);
			}
		}, server).exceptionally(problem -> {
			LOGGER.error("Could not use the account {}", name, problem);
			return null;
		});
	}
}
