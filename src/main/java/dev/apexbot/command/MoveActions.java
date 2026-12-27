package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.BotManager;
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

	static void checkValidName(final String move) throws CommandSyntaxException {
		if (!Recordings.isValidName(move)) {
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
		if (!moves(source).remove(move)) {
			throw error("Move " + move + " could not be deleted. The server log says why");
		}

		// So that bots no longer find it
		manager(source).moveBook().problem(move);
		return new Done(1, "Deleted move " + name(move));
	}

	static Done rename(final CommandSourceStack source, final String move, final String newName) throws CommandSyntaxException {
		checkExists(source, move);
		// Only other capital letters are fine
		if (move.equalsIgnoreCase(newName)) {
			checkValidName(newName);
		} else {
			checkNewName(source, newName);
		}

		if (!moves(source).rename(move, newName)) {
			throw error("Move " + move + " could not be renamed. The server log says why");
		}

		manager(source).moveBook().problem(move);
		manager(source).moveBook().problem(newName);
		manager(source).renameMove(move, newName);
		return new Done(1, "Renamed move " + name(move) + " to " + name(newName));
	}

	static Done setIcon(final CommandSourceStack source, final String move, final String item) throws CommandSyntaxException {
		checkExists(source, move);
		KitCommand.checkItem(item);
		return new Done(1, "Changed the icon of move " + name(move) + (moves(source).setIcon(move, item) ? "" : Paint.warning(KitCommand.NOT_SAVED)));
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
		bots.forEach(bot -> manager(source).teach(bot, move));
		return new Done(bots.size(), "Taught " + name(move) + " to " + names(bots) + ". For it, they need: " + items(source, move));
	}

	static Done forget(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		List<ApexBot> pupils = bots.stream().filter(bot -> manager(source).unteach(bot, move)).toList();
		if (pupils.isEmpty()) {
			throw error("None of those knows " + move);
		}

		return new Done(pupils.size(), "Forgot " + name(move) + ": " + names(pupils));
	}

	/** Not only when they feel like it. */
	static Done use(final CommandSourceStack source, final String move, final List<ApexBot> bots) throws CommandSyntaxException {
		checkUsable(source, move);
		List<ApexBot> fighters = bots.stream().filter(ApexBot::isFighting).toList();
		if (fighters.isEmpty()) {
			throw error("None of those is fighting. Start with /apexbot start <bot> <targets>");
		}

		fighters.forEach(bot -> bot.moves().request(move));
		return new Done(fighters.size(), "Using " + name(move) + " as soon as it fits, within 20 seconds: " + names(fighters));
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

		return new Done(receivers.size(), "Gave the items for " + name(move) + " to " + names(receivers) + (full.isEmpty() ? "" : ". " + Paint.warning(noRoom)));
	}
}