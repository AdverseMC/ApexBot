package dev.apexbot.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;

/** Command arguments and suggestions for Minecraft 26.3. Since 26.4, commands no longer accept Brigadier's own. */
final class Arguments {
	private Arguments() {
	}

	static ArgumentType<String> word() {
		return StringArgumentType.word();
	}

	static ArgumentType<String> restOfLine() {
		return StringArgumentType.greedyString();
	}

	static ArgumentType<Integer> wholeNumber(final int min, final int max) {
		return IntegerArgumentType.integer(min, max);
	}

	static ArgumentType<Float> number(final float min, final float max) {
		return FloatArgumentType.floatArg(min, max);
	}

	/** Any item of the game. Read it with {@link ResourceArgument#getResource}. */
	static ArgumentType<?> item(final CommandBuildContext registries) {
		return ResourceArgument.resource(registries, Registries.ITEM);
	}

	static SuggestionProvider<CommandSourceStack> suggestions(final BiFunction<MinecraftServer, SuggestionsBuilder, CompletableFuture<Suggestions>> suggestions) {
		return (context, builder) -> suggestions.apply(context.getSource().getServer(), builder);
	}
}
