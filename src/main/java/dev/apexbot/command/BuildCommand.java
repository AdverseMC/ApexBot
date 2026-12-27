package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.build.Build;
import dev.apexbot.build.BuildLimits;
import dev.apexbot.build.Selections;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;

/** {@code /bot build}: saves what somebody has selected, and has bots build it together somewhere else. */
final class BuildCommand {
	private BuildCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create(final CommandBuildContext registries) {
		return Commands.literal("build")
			.then(
				Commands.literal("tool_item")
					.then(Commands.literal("set").then(Commands.argument("item", Arguments.item(registries)).executes(BuildCommand::setTool)))
			)
			.then(
				Commands.literal("save")
					.then(Commands.argument("name", Arguments.word()).executes(context -> report(context, BuildActions.save(context.getSource(), text(context, "name")))))
			)
			.then(Commands.literal("list").executes(BuildCommand::list))
			.then(Commands.literal("info").then(build().executes(BuildCommand::info)))
			.then(
				Commands.literal("rename")
					.then(build().then(
						Commands.argument("new_name", Arguments.word())
							.executes(context -> report(context, BuildActions.rename(context.getSource(), text(context, "build"), text(context, "new_name"))))
					))
			)
			.then(Commands.literal("delete").then(build().executes(context -> report(context, BuildActions.delete(context.getSource(), text(context, "build"))))))
			.then(
				Commands.literal("start")
					.then(build().then(Commands.argument("position", BlockPosArgument.blockPos()).then(startIn(GameType.CREATIVE)).then(startIn(GameType.SURVIVAL))))
			)
			.then(Commands.literal("stop").then(build().executes(
				context -> report(context, BuildActions.stop(context.getSource(), text(context, "build"), mod(context).buildSites().of(text(context, "build"))))
			)));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, String> build() {
		return word("build", server -> ApexBots.of(server).builds().names());
	}

	private static LiteralArgumentBuilder<CommandSourceStack> startIn(final GameType mode) {
		RequiredArgumentBuilder<CommandSourceStack, Integer> count = MassSpawnCommand.count().executes(context -> start(context, mode, Rotation.NONE));
		for (Rotation turn : List.of(Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90)) {
			count.then(Commands.literal(Integer.toString(90 * turn.ordinal())).executes(context -> start(context, mode, turn)));
		}

		return Commands.literal(mode.getName()).then(count);
	}

	private static int start(final CommandContext<CommandSourceStack> context, final GameType mode, final Rotation turn) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		return report(context, BuildActions.start(
			source, text(context, "build"), source.getLevel(), BlockPosArgument.getLoadedBlockPos(context, "position"), turn, mode, context.getArgument("number_of_bots", Integer.class)
		));
	}

	private static int setTool(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Item item = ResourceArgument.getResource(context, "item", Registries.ITEM).value();
		if (item == Items.AIR) {
			throw error("Every click with an empty hand would select something. Choose an item");
		}

		Selections selections = mod(context).selections();
		if (!selections.setTool(item)) {
			throw error("The item could not be saved. The server log says why");
		}

		reply(context.getSource(), "Now select what to save with " + name(new ItemStack(item).getHoverName().getString()));
		return 1;
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		List<String> names = mod(context).builds().names();
		show(context.getSource(), names.isEmpty() ? "There are no builds yet. Select something and save it with " + command("/bot build save <name>") : title("Builds: ") + Paint.names(names));
		return names.size();
	}

	private static int info(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String name = text(context, "build");
		Build build = BuildActions.get(context.getSource(), name);
		show(
			context.getSource(),
			title("Build " + name) + ": " + build.blocks().size() + " blocks, " + Selections.describe(build.size()) + "\n" + title("Needs: ") + describe(build.materials()) + BuildLimits.warning(build)
		);
		return build.blocks().size();
	}

	private static String describe(final Map<Item, Integer> items) {
		return items.entrySet().stream().map(entry -> entry.getValue() + " " + name(new ItemStack(entry.getKey()).getHoverName().getString())).collect(Collectors.joining(", "));
	}
}
