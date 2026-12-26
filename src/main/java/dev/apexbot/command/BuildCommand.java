package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.build.Build;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.Selection;
import dev.apexbot.build.Selections;
import dev.apexbot.build.Supplies;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** {@code /bot build}: saves what somebody has selected, and has bots build it together somewhere else. */
final class BuildCommand {
	private static final double ANY_FALL = 1024.0;
	private static final Component DONE = Component.literal("Finished building");

	private BuildCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create(final CommandBuildContext registries) {
		return Commands.literal("build")
			.then(
				Commands.literal("tool_item")
					.then(Commands.literal("set").then(Commands.argument("item", Arguments.item(registries)).executes(BuildCommand::setTool)))
			)
			.then(Commands.literal("save").then(Commands.argument("name", Arguments.word()).executes(BuildCommand::save)))
			.then(Commands.literal("list").executes(BuildCommand::list))
			.then(Commands.literal("info").then(word("build", BuildCommand::buildNames).executes(BuildCommand::info)))
			.then(Commands.literal("delete").then(word("build", BuildCommand::buildNames).executes(BuildCommand::delete)))
			.then(
				Commands.literal("start")
					.then(
						word("build", BuildCommand::buildNames)
							.then(Commands.argument("position", BlockPosArgument.blockPos()).then(startIn(GameType.CREATIVE)).then(startIn(GameType.SURVIVAL)))
					)
			);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> startIn(final GameType mode) {
		return Commands.literal(mode.getName()).then(MassSpawnCommand.count().executes(context -> start(context, mode)));
	}

	private static List<String> buildNames(final MinecraftServer server) {
		return ApexBots.of(server).builds().names();
	}

	private static Build build(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String name = text(context, "build");
		if (!mod(context).builds().contains(name)) {
			throw error("There is no build named " + name + ". Select something and save it with /bot build save " + name);
		}

		Build build = mod(context).builds().get(name);
		if (build == null) {
			throw error("Build " + name + " cannot be used: " + mod(context).builds().problem(name));
		}

		return build;
	}

	private static String list(final Map<Item, Integer> items) {
		return items.entrySet().stream().map(entry -> entry.getValue() + " " + name(new ItemStack(entry.getKey()).getHoverName().getString())).collect(Collectors.joining(", "));
	}

	// ---- Saving ----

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

	private static int save(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Selection selection = mod(context).selections().of(context.getSource().getPlayerOrException());
		if (selection == null) {
			throw error("Nothing is selected. Hold " + mod(context).selections().toolName() + ", left-click one corner of what you have built, and right-click the opposite one");
		}

		String size = Selections.describe(selection.size());
		if (selection.volume() > Build.MAX_VOLUME) {
			throw error("The selection is too big: " + size + ". At most " + Build.MAX_VOLUME + " blocks, including air");
		}

		if (!selection.level().hasChunksAt(selection.low(), selection.high())) {
			throw error("Part of the selection is too far away. Go closer, so that all of it is loaded");
		}

		Map<String, Integer> leftOut = new TreeMap<>();
		Build build = Build.of(selection, leftOut);
		if (build.blocks().isEmpty()) {
			throw error("There is nothing but air in the selection");
		}

		String name = text(context, "name");
		boolean replaced = mod(context).builds().contains(name);
		if (!mod(context).builds().put(name, build)) {
			throw error("The build could not be saved. The server log says why");
		}

		String missing = leftOut.entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey()).collect(Collectors.joining(", "));
		reply(
			context.getSource(),
			(replaced ? "Replaced build " : "Saved build ") + name(name) + ": " + build.blocks().size() + " blocks, " + size + ", center at " + selection.center().toShortString()
				+ (missing.isEmpty() ? "" : ". " + Paint.warning("Left out, because nobody can place them: " + missing)) + ". Have it built with "
				+ command("/bot build start " + name + " <x y z> <creative|survival> <number_of_bots>")
		);
		return build.blocks().size();
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		List<String> names = mod(context).builds().names();
		show(context.getSource(), names.isEmpty() ? "There are no builds yet. Select something and save it with " + command("/bot build save <name>") : title("Builds: ") + Paint.names(names));
		return names.size();
	}

	private static int info(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Build build = build(context);
		show(
			context.getSource(),
			title("Build " + text(context, "build")) + ": " + build.blocks().size() + " blocks, " + Selections.describe(build.size()) + "\n" + title("Needs: ") + list(build.materials())
		);
		return build.blocks().size();
	}

	private static int delete(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String name = text(context, "build");
		if (!mod(context).builds().contains(name)) {
			throw error("There is no build named " + name);
		}

		if (!mod(context).builds().remove(name)) {
			throw error("Build " + name + " could not be deleted. The server log says why");
		}

		reply(context.getSource(), "Deleted build " + name(name));
		return 1;
	}

	// ---- Building ----

	/** Spawns bots that build it, and leave when it is finished. */
	private static int start(final CommandContext<CommandSourceStack> context, final GameType mode) throws CommandSyntaxException {
		Build build = build(context);
		String name = text(context, "build");
		int count = context.getArgument("number_of_bots", Integer.class);
		CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		BlockPos center = BlockPosArgument.getLoadedBlockPos(context, "position");
		String problem = problem(build, level, center);
		if (problem != null) {
			throw error(problem);
		}

		BuildSite running = running(context, name, level, center);
		BuildSite site = running != null ? running : new BuildSite(name, build, level, center, source.getServer().getTickCount(), outcome -> show(source, outcome));
		Map<Item, Integer> materials = mode.isCreative() ? Map.of() : build.materials(level, center);
		ApexBots mod = mod(context);
		mod.massSpawner().spawn(
			count, level, beside(site.bounds(), source, count), source.getRotation().y, MassSpawnCommand.accounts(mod),
			body -> {
				ApexBot bot = mod.manager().spawned(body, false);
				bot.body().player().setGameMode(mode);
				if (!mode.isCreative()) {
					Supplies.giveShare(bot.body().player().getInventory(), materials, count);
					// They jump off what they have built
					bot.body().player().getAttribute(Attributes.SAFE_FALL_DISTANCE).setBaseValue(ANY_FALL);
				}

				bot.orders().build(site, outcome -> show(source, name(bot.label()) + " " + outcome));
				site.whenOver(() -> dismiss(bot, site));
			},
			result -> {
			}
		);
		reply(source, (running != null ? "Helping to build " : "Building ") + name(name) + " at " + center.toShortString() + " with " + MassSpawnCommand.bots(count) + " in " + mode.getName() + " mode");
		return count;
	}

	/** Sends a builder away, unless somebody has told it to do something else. Not in the middle of its own tick. */
	private static void dismiss(final ApexBot bot, final BuildSite site) {
		if (bot.orders().site() == site) {
			MinecraftServer server = site.level().getServer();
			server.schedule(server.wrapRunnable(() -> {
				if (bot.body().isSpawned()) {
					bot.body().despawn(DONE);
				}
			}));
		}
	}

	/** Where the builders come in: next to the build, on the side where whoever has asked for it is. */
	private static Vec3 beside(final AABB bounds, final CommandSourceStack source, final int count) {
		Vec3 middle = bounds.getCenter();
		Vec3 way = source.getPosition().subtract(middle);
		double room = 2.0 + Math.sqrt(count) / 2.0;
		boolean alongX = Math.abs(way.x) > Math.abs(way.z);
		double x = alongX ? Math.signum(way.x) * (bounds.getXsize() / 2.0 + room) : 0.0;
		double z = alongX ? 0.0 : (way.z < 0.0 ? -1.0 : 1.0) * (bounds.getZsize() / 2.0 + room);
		return new Vec3(middle.x + x, bounds.minY, middle.z + z);
	}
	/** The same build that other bots are working on in the same place, or null. More bots can join them. */
	private static BuildSite running(final CommandContext<CommandSourceStack> context, final String name, final ServerLevel level, final BlockPos center) {
		return bots(context).all().stream()
			.map(bot -> bot.orders().site())
			.filter(Objects::nonNull)
			.filter(site -> !site.isOver() && site.name().equalsIgnoreCase(name) && site.level() == level && site.center().equals(center))
			.findFirst()
			.orElse(null);
	}

	/** Why it cannot be built there, or null. */
	private static String problem(final Build build, final ServerLevel level, final BlockPos center) {
		int lowest = build.blocks().keySet().stream().mapToInt(BlockPos::getY).min().orElse(0) + center.getY();
		int highest = build.blocks().keySet().stream().mapToInt(BlockPos::getY).max().orElse(0) + center.getY();
		if (lowest < level.getMinY() || highest > level.getMaxY()) {
			return "There it would not fit into the world: it reaches from " + lowest + " to " + highest + ", and the world from " + level.getMinY() + " to " + level.getMaxY();
		}

		return null;
	}
}
