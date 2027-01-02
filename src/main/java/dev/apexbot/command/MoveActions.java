package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.BotManager;
import dev.apexbot.ai.TaughtMoves;
import dev.apexbot.config.Shelves;
import dev.apexbot.teach.Recordings;
import dev.apexbot.text.Paint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;

/** What can be done with a recorded move, for {@link MoveCommand} and for the menu. */
final class MoveActions {
	static final String AUTOMATIC = "auto";

	private MoveActions() {
	}

	private static Recordings moves(final CommandSourceStack source) {
		return ApexBots.of(source.getServer()).moves();
	}

	private static BotManager manager(final CommandSourceStack source) {
		return ApexBots.of(source.getServer()).manager();
	}

	static void checkExists(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		if (!moves(source).contains(move)) {
			throw error("There is no move named " + move);
		}
	}

	/** Or an error, if it is no use. */
	static void checkUsable(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		if (!moves(source).contains(move)) {
			throw error("There is no move named " + move + ". Record one with /apexbot move record " + move);
		}

		String problem = manager(source).moveBook().problem(move);
		if (problem != null) {
			throw error("Move " + move + " cannot be used: " + problem);
		}
	}

	/** Such as "flick of this world". */
	static String nameOf(final CommandSourceStack source, final String move) {
		return KitCommand.which(moves(source).shelves(), "", move);
	}

	/** Such as "move flick of this world". */
	static String which(final CommandSourceStack source, final String move) {
		return KitCommand.which(moves(source).shelves(), "move", move);
	}

	static void checkValidName(final String move) throws CommandSyntaxException {
		if (!Recordings.isValidName(Shelves.bare(move))) {
			throw error("A move cannot be called that. Use up to " + Recordings.MAX_NAME_LENGTH + " letters, digits, _, -, . and +, but not stop or cancel");
		}
	}

	static void checkNewName(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		checkValidName(move);
		if (moves(source).contains(move)) {
			throw error("There already is a move named " + move);
		}
	}

	/** What bots need for a move that is fine. */
	static String items(final CommandSourceStack source, final String move) {
		return describe(manager(source).moveBook().items(move));
	}

	private static String describe(final Collection<ItemStack> items) {
		return items.isEmpty() ? "nothing" : items.stream().map(item -> item.getHoverName().getString()).distinct().collect(Collectors.joining(", "));
	}

	static List<ApexBot> pupils(final MinecraftServer server, final String move) {
		return Difficulties.bots(ApexBots.of(server), null).stream().filter(bot -> bot.moves().names().stream().anyMatch(move::equalsIgnoreCase)).toList();
	}

	// ---- The move itself ----

	static Done delete(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		checkExists(source, move);
		String which = which(source, move);
		if (!moves(source).remove(move)) {
			throw error("Move " + move + " could not be deleted. The server log says why");
		}

		// So that bots no longer find it
		manager(source).moveBook().problem(move);
		return new Done(1, "Deleted " + which);
	}

	static Done rename(final CommandSourceStack source, final String move, final String newName) throws CommandSyntaxException {
		checkExists(source, move);
		Shelves<?> shelves = moves(source).shelves();
		String before = shelves.listedName(move);
		String after = shelves.renamed(move, newName);
		// Only other capital letters are fine
		if (before.equalsIgnoreCase(after)) {
			checkValidName(after);
		} else {
			checkNewName(source, after);
		}

		String which = which(source, move);
		if (!moves(source).rename(move, after)) {
			throw error("Move " + move + " could not be renamed. The server log says why");
		}

		manager(source).moveBook().problem(before);
		manager(source).moveBook().problem(after);
		manager(source).renameMove(before, after);
		return new Done(1, "Renamed " + which + " to " + name(shelves.title(after)));
	}

	static Done setIcon(final CommandSourceStack source, final String move, final String item) throws CommandSyntaxException {
		checkExists(source, move);
		KitCommand.checkItem(item);
		return new Done(1, "Changed the icon of " + which(source, move) + (moves(source).setIcon(move, item) ? "" : Paint.warning(KitCommand.NOT_SAVED)));
	}

	// ---- Bots ----

	/** @param who names, selectors and teams, see {@link PlayerList} */
	static List<ApexBot> bots(final CommandSourceStack source, final String who) throws CommandSyntaxException {
		List<ServerPlayer> everyBot = manager(source).all().stream().map(bot -> bot.body().player()).toList();
		return CommandArguments.onlyFighters(CommandArguments.onlyBots(source, PlayerList.resolve(PlayerList.split(who), everyBot, word -> botsOrTeam(source, word))));
	}

	/** If a team and a bot have the same name, it is the bot. */
	private static Collection<? extends Entity> botsOrTeam(final CommandSourceStack source, final String word) throws CommandSyntaxException {
		PlayerTeam team = ApexBots.of(source.getServer()).teams().get(word);
		return team == null || CommandArguments.bot(source.getServer(), word) != null ? PlayerList.find(source, word) : TeamStats.online(source, team);
	}

	static Done teach(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		checkUsable(source, move);
		// One name for each, whichever way it was typed
		String known = moves(source).shelves().listedName(move);
		bots.forEach(bot -> manager(source).teach(bot, known));
		return new Done(bots.size(), "Taught " + nameOf(source, move) + " to " + names(bots) + ". For it, they need: " + items(source, move));
	}

	static Done forget(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		// Or it may be deleted, and then only known by what was typed
		String known = moves(source).shelves().listedName(move);
		List<ApexBot> pupils = bots.stream().filter(bot -> manager(source).unteach(bot, move) | manager(source).unteach(bot, known)).toList();
		if (pupils.isEmpty()) {
			throw error("None of those knows " + move);
		}

		return new Done(pupils.size(), "Forgot " + nameOf(source, move) + ": " + names(pupils));
	}

	/** @param howOften seconds from one time to the next, or "auto" */
	static Done setFrequency(final CommandSourceStack source, final String move, final String howOften, final List<ApexBot> bots) throws CommandSyntaxException {
		checkExists(source, move);
		int seconds = seconds(howOften);
		String known = moves(source).shelves().listedName(move);
		List<ApexBot> pupils = bots.stream().filter(bot -> manager(source).setFrequency(bot, known, seconds)).toList();
		if (pupils.isEmpty()) {
			throw error("None of those knows " + move + ". Teach it first, with /apexbot move teach " + move + " <bots>");
		}

		String text = seconds == TaughtMoves.AUTOMATIC ? " as often as their difficulty says: " : " about every " + Paint.value(seconds + (seconds == 1 ? " second" : " seconds")) + " in a fight: ";
		return new Done(pupils.size(), "Using " + nameOf(source, move) + text + names(pupils));
	}

	private static int seconds(final String text) throws CommandSyntaxException {
		if (text.equalsIgnoreCase(AUTOMATIC)) {
			return TaughtMoves.AUTOMATIC;
		}

		try {
			int seconds = Integer.parseInt(text);
			if (seconds >= 1 && seconds <= TaughtMoves.MAX_SECONDS) {
				return seconds;
			}
		} catch (NumberFormatException e) {
			// As if it were too large
		}

		throw error("How often has to be a number of seconds from 1 to " + TaughtMoves.MAX_SECONDS + ", or " + AUTOMATIC + ", not " + text);
	}

	/** How well a move works for a bot that knows it, and how often it uses it. */
	static String describe(final ApexBot bot, final String move) {
		int seconds = bot.moves().frequency(move);
		return bot.moves().success(move) + (seconds == TaughtMoves.AUTOMATIC ? "" : ", every " + seconds + " s");
	}

	/** Not only when they feel like it. */
	static Done use(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		checkUsable(source, move);
		List<ApexBot> fighters = bots.stream().filter(ApexBot::isFighting).toList();
		if (fighters.isEmpty()) {
			throw error("None of those is fighting. Start with /apexbot start <bot> <targets>");
		}

		fighters.forEach(bot -> bot.moves().request(move));
		return new Done(fighters.size(), "Using " + nameOf(source, move) + " as soon as it fits, within 20 seconds: " + names(fighters));
	}

	/** Only what they do not have, and only as far as there is room for it. */
	static Done give(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		checkUsable(source, move);
		List<ApexBot> receivers = new ArrayList<>();
		List<ApexBot> full = new ArrayList<>();
		for (ApexBot bot : bots) {
			List<ItemStack> lacking = manager(source).moveBook().lacking(move, bot);
			Inventory inventory = bot.body().player().getInventory();
			long given = lacking.stream().filter(item -> inventory.getFreeSlot() >= 0 && inventory.add(item)).count();
			if (given > 0) {
				receivers.add(bot);
				bot.onItemsChanged();
			}

			if (given < lacking.size()) {
				full.add(bot);
			}
		}

		String noRoom = full.isEmpty() ? "" : "No room for everything: " + names(full);
		if (receivers.isEmpty()) {
			throw error(full.isEmpty() ? "They have everything they need for " + move + " already" : Paint.text(noRoom, Paint.PLAIN).getString());
		}

		return new Done(receivers.size(), "Gave the items for " + nameOf(source, move) + " to " + names(receivers) + (full.isEmpty() ? "" : ". " + Paint.warning(noRoom)));
	}
}
