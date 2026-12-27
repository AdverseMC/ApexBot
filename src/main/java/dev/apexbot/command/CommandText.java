package dev.apexbot.command;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.text.Paint;
import java.util.Collection;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** Small things all commands need. */
final class CommandText {
	private CommandText() {
	}

	static CommandSyntaxException error(final String message) {
		return new SimpleCommandExceptionType(Component.literal(message)).create();
	}

	/** An answer to a question, which is nobody else's business. Unlike {@link #reply}, other operators don't see them. */
	static void show(final CommandSourceStack source, final String message) {
		show(source, Paint.text(message, Paint.PLAIN));
	}

	static void show(final CommandSourceStack source, final Component message) {
		source.sendSuccess(() -> message, false);
	}

	/** Reports something that was done. For the colors of single words, see {@link Paint}. */
	static void reply(final CommandSourceStack source, final String message) {
		source.sendSuccess(() -> Paint.text(message, Paint.DONE), true);
	}

	/** @return what the command returns */
	static int report(final CommandContext<CommandSourceStack> context, final Done done) {
		reply(context.getSource(), done.text());
		return done.count();
	}

	static CompletableFuture<Suggestions> suggest(final Collection<String> options, final SuggestionsBuilder builder) {
		for (String option : options) {
			if (option.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase())) {
				builder.suggest(option);
			}
		}

		return builder.buildFuture();
	}

	/** For arguments with several words: completes the last one. */
	static CompletableFuture<Suggestions> suggestWord(final Collection<String> options, final SuggestionsBuilder builder) {
		return suggest(options, builder.createOffset(Math.max(builder.getStart(), builder.getInput().lastIndexOf(' ') + 1)));
	}

	/** Reports how a spawn went, now or once the skin has been looked up. */
	static void reportSpawn(final CommandSourceStack source, final CompletableFuture<BotBody> spawn, final String success) {
		spawn.whenComplete((bot, problem) -> {
			Throwable cause = problem instanceof CompletionException && problem.getCause() != null ? problem.getCause() : problem;
			if (cause == null) {
				reply(source, success.formatted(Paint.name(bot.name())));
			} else if (cause instanceof BotSpawnException) {
				source.sendFailure(Component.literal(cause.getMessage()));
			} else {
				source.sendFailure(Component.literal("Could not spawn the bot: " + cause));
			}
		});
	}
}
