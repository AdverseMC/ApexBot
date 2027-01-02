package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.build.Build;
import dev.apexbot.build.BuildLimits;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.Builds;
import dev.apexbot.build.Selection;
import dev.apexbot.build.Selections;
import dev.apexbot.build.Supplies;
import dev.apexbot.config.Shelves;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What can be done with a saved build, for {@link BuildCommand} and for the menu. */
final class BuildActions {
	private static final Component FINISHED = Component.literal("Finished building");
	private static final Component SENT_AWAY = Component.literal("Sent away");

	private BuildActions() {
	}

	private static Builds builds(final CommandSourceStack source) {
		return ApexBots.of(source.getServer()).builds();
	}

	private static void checkExists(final CommandSourceStack source, final String build) throws CommandSyntaxException {
		if (!builds(source).contains(build)) {
			throw error("There is no build named " + build + ". Select something and save it with /bot build save " + build);
		}
	}

	/** Such as "build house of this world". */
	static String which(final CommandSourceStack source, final String name) {
		return KitCommand.which(builds(source).shelves(), "build", name);
	}

	private static void checkValidName(final String build) throws CommandSyntaxException {
		if (!Builds.isWord(Shelves.bare(build))) {
			throw error("A build cannot be called that. Use up to " + Builds.MAX_NAME_LENGTH + " letters, digits, _, -, . and +");
		}
	}

	/** Or an error, if it is no use. */
	static Build get(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		checkExists(source, name);
		Build build = builds(source).get(name);
		if (build == null) {
			throw error("Build " + name + " cannot be used: " + builds(source).problem(name));
		}

		return build;
	}

	// ---- What is saved ----

	/** Saves what the player has selected, under a new name. */
	static Done saveNew(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		String full = builds(source).shelves().newName(name);
		if (builds(source).contains(full)) {
			throw error("There already is a build named " + name);
		}

		return save(source, full);
	}

	static Done saveAgain(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		checkExists(source, name);
		return save(source, name);
	}

	/** In place of one of the same name, if there is one. */
	static Done save(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		checkValidName(name);
		Selections selections = ApexBots.of(source.getServer()).selections();
		Selection selection = selections.of(CommandBlocks.person(source));
		if (selection == null) {
			throw error("Nothing is selected. Hold " + selections.toolName() + ", left-click one corner of what you have built, and right-click the opposite one");
		}

		String size = Selections.describe(selection.size());
		if (selection.volume() > BuildLimits.MAX_VOLUME) {
			throw error("The selection is too big: " + size + ". At most " + BuildLimits.number(BuildLimits.MAX_VOLUME) + " blocks, including air");
		}

		if (!selection.level().hasChunksAt(selection.low(), selection.high())) {
			throw error("Part of the selection is too far away. Go closer, so that all of it is loaded");
		}

		Map<String, Integer> leftOut = new TreeMap<>();
		Build build = Build.of(selection, leftOut);
		if (build == null) {
			throw error("There are too many blocks in the selection. At most " + BuildLimits.number(BuildLimits.MAX_BLOCKS) + ", without air");
		}

		if (build.blocks().isEmpty()) {
			throw error("There is nothing but air in the selection");
		}

		boolean replaced = builds(source).contains(name);
		if (!builds(source).put(name, build)) {
			throw error("The build could not be saved. The server log says why");
		}

		String missing = leftOut.entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey()).collect(Collectors.joining(", "));
		return new Done(
			build.blocks().size(),
			(replaced ? "Replaced " : "Saved ") + which(source, name) + ": " + build.blocks().size() + " blocks, " + size + ", center at " + selection.center().toShortString()
				+ (missing.isEmpty() ? "" : ". " + Paint.warning("Left out, because nobody can place them: " + missing)) + ". Have it built with "
				+ command("/bot build start " + name + " <x y z> <creative|survival> <number_of_bots>") + BuildLimits.warning(build)
		);
	}

	static Done delete(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		checkExists(source, name);
		String which = which(source, name);
		if (!builds(source).remove(name)) {
			throw error("Build " + name + " could not be deleted. The server log says why");
		}

		return new Done(1, "Deleted " + which);
	}

	/** Bots that are building it go on. */
	static Done rename(final CommandSourceStack source, final String name, final String newName) throws CommandSyntaxException {
		checkExists(source, name);
		checkValidName(newName);
		// Only other capital letters are fine
		Shelves<?> shelves = builds(source).shelves();
		String after = shelves.renamed(name, newName);
		if (!shelves.listedName(name).equalsIgnoreCase(after) && builds(source).contains(after)) {
			throw error("There already is a build named " + after);
		}

		String which = which(source, name);
		List<BuildSite> sites = ApexBots.of(source.getServer()).buildSites().of(name);
		if (!builds(source).rename(name, after)) {
			throw error("Build " + name + " could not be renamed. The server log says why");
		}

		sites.forEach(site -> site.rename(after));
		return new Done(1, "Renamed " + which + " to " + name(shelves.title(after)));
	}

	/** @param item empty to have the build itself as its icon */
	static Done setIcon(final CommandSourceStack source, final String name, final String item) throws CommandSyntaxException {
		checkExists(source, name);
		if (!item.isEmpty()) {
			KitCommand.checkItem(item);
		}

		return new Done(1, "Changed the icon of " + which(source, name) + (builds(source).setIcon(name, item.isEmpty() ? null : item) ? "" : Paint.warning(KitCommand.NOT_SAVED)));
	}

	/** The item to select with, for everyone. */
	static Done setTool(final CommandSourceStack source, final Item item) throws CommandSyntaxException {
		if (item == Items.AIR) {
			throw error("Every click with an empty hand would select something. Choose an item");
		} else if (!ApexBots.of(source.getServer()).selections().setTool(item)) {
			throw error("The item could not be saved. The server log says why");
		}

		return new Done(1, "Now select what to save with " + name(new ItemStack(item).getHoverName().getString()));
	}

	// ---- Building ----

	/** Spawns bots that build it, and leave when it is finished. If others are building the same in the same place, they help them. */
	static Done start(final CommandSourceStack source, final String name, final ServerLevel level, final BlockPos center, final Rotation turn, final GameType mode, final int bots) throws CommandSyntaxException {
		checkCount(bots);
		BuildSite running = ApexBots.of(source.getServer()).buildSites().find(name, turn, level, center);
		if (running != null) {
			return help(source, running, mode, bots);
		}

		Build saved = get(source, name);
		checkPlace(saved, level, center);
		BuildSite site = new BuildSite(name, saved.turned(turn), turn, mode, level, center, source.getServer().getTickCount(), outcome -> show(source, outcome));
		ApexBots.of(source.getServer()).buildSites().add(site);
		sendBuilders(source, site, mode, bots);
		return new Done(bots, "Building " + with(source, site, mode, bots) + BuildLimits.warning(saved));
	}

	/** Sends more bots. */
	static Done help(final CommandSourceStack source, final BuildSite site, final GameType mode, final int bots) throws CommandSyntaxException {
		checkCount(bots);
		sendBuilders(source, site, mode, bots);
		return new Done(bots, "Helping to build " + with(source, site, mode, bots));
	}

	/** Sends some of the builders away, the last ones first. Those still on their way count too. If nobody is left, it stops. @param sites of one build */
	static Done sendAway(final CommandSourceStack source, final String name, final List<BuildSite> sites, final int count) throws CommandSyntaxException {
		checkCount(count);
		if (sites.isEmpty()) {
			throw error("Nobody is building " + name);
		}

		ApexBots mod = ApexBots.of(source.getServer());
		int coming = mod.massSpawner().sendFewer(sites::contains, count);
		List<ApexBot> builders = mod.manager().all().stream().filter(bot -> bot.orders().site() instanceof BuildSite site && sites.contains(site)).toList();
		List<ApexBot> leaving = builders.reversed().stream().limit(count - coming).toList();
		leaving.forEach(bot -> bot.body().despawn(SENT_AWAY));
		sites.stream().filter(site -> mod.buildSites().builders(site) == 0 && !site.isExpectingBuilders()).forEach(BuildSite::stop);
		boolean goesOn = sites.stream().anyMatch(site -> !site.isOver());
		int removed = coming + leaving.size();
		return new Done(removed, "Removed " + MassSpawnCommand.bots(removed) + " from " + which(source, name) + (goesOn ? "" : ". Nobody is building it now. Building it again in the same place carries on"));
	}

	/** @param sites of one build. The bots there leave, and what they have built stays */
	static Done stop(final CommandSourceStack source, final String name, final List<BuildSite> sites) throws CommandSyntaxException {
		if (sites.isEmpty()) {
			throw error("Nobody is building " + name);
		}

		int bots = sites.stream().mapToInt(ApexBots.of(source.getServer()).buildSites()::builders).sum();
		sites.forEach(BuildSite::stop);
		String places = sites.stream().map(site -> site.center().toShortString()).collect(Collectors.joining(" and "));
		return new Done(bots, "Stopped building " + name(name) + " at " + places + ". Building it again in the same place carries on");
	}

	/** Which way the north side of a build faces once it is turned, such as "east". */
	static String northSide(final Rotation turn) {
		return turn.rotate(Direction.NORTH).getName();
	}

	private static String with(final CommandSourceStack source, final BuildSite site, final GameType mode, final int bots) {
		String turned = site.turn() == Rotation.NONE ? "" : ", north side facing " + northSide(site.turn()) + ",";
		return KitCommand.which(builds(source).shelves(), "", site.name()) + " at " + site.center().toShortString() + turned + " with " + MassSpawnCommand.bots(bots) + " in " + mode.getName() + " mode";
	}

	private static void checkCount(final int bots) throws CommandSyntaxException {
		if (bots < 1 || bots > MassSpawner.MAX_COUNT) {
			throw error("Choose from 1 to " + MassSpawner.MAX_COUNT + " bots");
		}
	}

	private static void checkPlace(final Build build, final ServerLevel level, final BlockPos center) throws CommandSyntaxException {
		int lowest = build.blocks().keySet().stream().mapToInt(BlockPos::getY).min().orElse(0) + center.getY();
		int highest = build.blocks().keySet().stream().mapToInt(BlockPos::getY).max().orElse(0) + center.getY();
		if (lowest < level.getMinY() || highest > level.getMaxY()) {
			throw error("There it would not fit into the world: it reaches from " + lowest + " to " + highest + ", and the world from " + level.getMinY() + " to " + level.getMaxY());
		}

		if (!level.isInWorldBounds(center) || !level.isLoaded(center)) {
			throw error("That place is too far away. Go closer, so that it is loaded");
		}
	}

	private static void sendBuilders(final CommandSourceStack source, final BuildSite site, final GameType mode, final int count) {
		ApexBots mod = ApexBots.of(source.getServer());
		Map<Item, Integer> materials = mode.isCreative() ? Map.of() : site.build().materials(site.level(), site.center());
		MassSpawner.Arrival arrival = mod.massSpawner().spawn(
			site, count, site.level(), beside(site.bounds(), source, count), source.getRotation().y, MassSpawnCommand.accounts(mod),
			body -> {
				ApexBot bot = mod.manager().spawned(body, false);
				bot.body().player().setGameMode(mode);
				if (!mode.isCreative()) {
					Supplies.giveShare(bot.body().player().getInventory(), materials, count);
				}

				bot.orders().build(site, outcome -> show(source, name(bot.label()) + " " + outcome));
				site.whenOver(() -> dismiss(bot, site));
			},
			result -> {
			}
		);
		site.expect(arrival::isComing);
		// Whoever has not come by then is no longer needed
		site.whenOver(arrival::cancel);
	}

	/** Sends a builder away, unless somebody has told it to do something else. Not in the middle of its own tick. */
	private static void dismiss(final ApexBot bot, final BuildSite site) {
		if (bot.orders().site() == site) {
			MinecraftServer server = site.level().getServer();
			server.schedule(server.wrapRunnable(() -> {
				if (bot.body().isSpawned()) {
					bot.body().despawn(FINISHED);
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
}
