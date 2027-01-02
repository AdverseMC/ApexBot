package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.world.Kind;
import dev.apexbot.world.WorldFiles;
import dev.apexbot.world.WorldFiles.Amount;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** {@code /apexbot world}: puts kits, moves, builds and settings into the world, for maps that others download, and takes them out again. */
final class WorldCommand {
	private interface Work {
		Done carryOut(CommandSourceStack source, String what) throws CommandSyntaxException;
	}

	private WorldCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		// What replaces one's own settings has to be typed
		List<String> withoutSettings = Stream.of(Kind.values()).filter(kind -> kind != Kind.SETTINGS).map(Kind::id).toList();
		return Commands.literal("world")
			.executes(WorldCommand::list)
			.then(part("export", WorldActions.kinds(), WorldActions.kinds(), WorldActions::exportToWorld))
			.then(part("import", WorldActions.kinds(), withoutSettings, WorldActions::importFromWorld))
			.then(part("delete", WorldActions.whatToDelete(), WorldActions.kinds(), WorldActions::delete));
	}

	/** @param all if nothing else is said */
	private static LiteralArgumentBuilder<CommandSourceStack> part(final String name, final List<String> options, final List<String> all, final Work work) {
		return Commands.literal(name)
			.executes(once(context -> report(context, work.carryOut(context.getSource(), String.join(" ", all)))))
			.then(words("what", server -> options).executes(once(context -> report(context, work.carryOut(context.getSource(), text(context, "what"))))));
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		WorldFiles files = mod(context).worldFiles();
		List<Kind> there = Stream.of(Kind.values()).filter(kind -> files.ofWorld(kind).count() > 0).toList();
		show(context.getSource(), there.isEmpty()
			? "This world has no kits, moves, builds or settings of its own. Copy yours into it with " + command("/apexbot world export")
			: title("This world has: ") + String.join(", ", there.stream().map(kind -> {
				Amount amount = files.ofWorld(kind);
				return kind.describe(amount.count()) + " (" + WorldActions.size(amount.bytes()) + ")";
			}).toList()));
		return there.size();
	}
}
