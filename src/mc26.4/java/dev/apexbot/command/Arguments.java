package dev.apexbot.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;

/** Command arguments and suggestions for Minecraft 26.4 and later, which no longer accepts Brigadier's own. */
final class Arguments {
	private Arguments() {
	}

	static ArgumentType<String> word() {
		return StringArgument.word();
	}

	static ArgumentType<String> restOfLine() {
		return StringArgument.greedyString();
	}

	static ArgumentType<Integer> wholeNumber(final int min, final int max) {
		return IntegerArgument.integer(min, max);
	}

	static ArgumentType<Float> number(final float min, final float max) {
		return FloatArgument.floatArg(min, max);
	}

	static SuggestionProvider<CommandSourceStack> suggestions(final BiFunction<MinecraftServer, SuggestionsBuilder, CompletableFuture<Suggestions>> suggestions) {
		return SuggestionProviders.serverOnly((server, context, builder) -> suggestions.apply(server, builder));
	}
}
