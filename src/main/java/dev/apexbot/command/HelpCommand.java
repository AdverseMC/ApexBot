package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * {@code /apexbot help} and {@code /bot help}: every command with a short explanation. With a command after it, everything that command can do.
 *
 * <p>To explain a new command, add it to {@link #BOT} or {@link #APEXBOT}. Keep explanations short, so that they fit on one line of the chat.
 */
public final class HelpCommand {
	/** One way to use a command. */
	public record Line(String usage, String explanation) {
	}

	/** A command, what it is for, and all the ways to use it. */
	public record Topic(String command, String summary, List<Line> lines) {
		/** What to type after "help". */
		public String name() {
			return this.command.substring(this.command.lastIndexOf(' ') + 1).replace("/", "");
		}
	}

	/** Those of {@code /bot}. Without names at the end, they are for all bots. */
	public static final List<Topic> BOT = List.of(
		topic("/bot spawn", "Spawns a bot that only does what you tell it",
			line("/bot spawn <name>", "Spawns it where you stand"),
			line("/bot spawn <name> <x y z>", "Spawns it at a position")),
		topic("/bot remove", "Removes bots",
			line("/bot remove <bots>", "Removes these bots")),
		topic("/bot removeall", "Removes every bot",
			line("/bot removeall", "Removes every bot, also those that fight")),
		topic("/bot list", "Lists all bots",
			line("/bot list", "Lists all bots")),
		topic("/bot build", "Bots copy something you built",
			line("Golden axe", "Left-, right-click corners to select"),
			line("/bot build tool_item set <item>", "Selects with another item"),
			line("/bot build save <name>", "Saves what you selected"),
			line("/bot build start <build> <x y z> <creative|survival> <number_of_bots> [north|east|south|west]", "Builds it, with its north side facing there"),
			line("/bot build mass_remove <number_of_bots> <build>", "Removes some of its builders"),
			line("/bot build stop <build>", "Sends its builders away"),
			line("/bot build list", "Lists saved builds"),
			line("/bot build info <build>", "Shows size and materials"),
			line("/bot build rename <build> <new name>", "Gives it another name"),
			line("/bot build delete <build>", "Deletes a saved build")),
		topic("/bot follow", "Follows a player",
			line("/bot follow <player> [bots]", "Follows a player or bot")),
		topic("/bot go", "Walks to a position",
			line("/bot go <x y z> [bots]", "Finds its way there")),
		topic("/bot stop", "Ends everything bots are doing",
			line("/bot stop [bots]", "Ends all orders, and fighting")),
		pressing("attack", "Left-clicks"),
		pressing("use", "Right-clicks"),
		pressing("jump", "Jumps"),
		pressing("drop", "Drops one of the held item"),
		pressing("dropStack", "Drops all of the held item"),
		pressing("swapHands", "Swaps main hand and offhand"),
		topic("/bot sneak", "Starts sneaking",
			line("/bot sneak [bots]", "Sneaks until you use unsneak")),
		topic("/bot unsneak", "Stops sneaking",
			line("/bot unsneak [bots]", "Stops sneaking")),
		topic("/bot sprint", "Starts sprinting",
			line("/bot sprint [bots]", "Sprints until you use unsprint")),
		topic("/bot unsprint", "Stops sprinting",
			line("/bot unsprint [bots]", "Stops sprinting")),
		topic("/bot move", "Holds a movement key",
			line("/bot move forward [bots]", "Keeps walking forward"),
			line("/bot move backward [bots]", "Keeps walking backward"),
			line("/bot move left [bots]", "Keeps walking left"),
			line("/bot move right [bots]", "Keeps walking right"),
			line("/bot move stop [bots]", "Stands still")),
		topic("/bot look", "Looks somewhere",
			line("/bot look <north|east|south|west> [bots]", "Looks that way"),
			line("/bot look <up|down> [bots]", "Looks up or down"),
			line("/bot look at <x y z> [bots]", "Looks at a position"),
			line("/bot look player <player> [bots]", "Looks at a player"),
			line("/bot look <yaw> <pitch> [bots]", "Looks at an angle")),
		topic("/bot turn", "Turns from where it looks",
			line("/bot turn <left|right|back> [bots]", "Turns that way"),
			line("/bot turn <yaw> <pitch> [bots]", "Turns by an angle")),
		topic("/bot hotbar", "Selects a hotbar slot",
			line("/bot hotbar <1-9> [bots]", "Holds that slot")),
		topic("/bot mount", "Rides something nearby",
			line("/bot mount [bots]", "Rides what is within 3 blocks")),
		topic("/bot dismount", "Gets off again",
			line("/bot dismount [bots]", "Gets off what it rides")),
		topic("/bot keys", "Holds several keys at once",
			line("/bot keys <bot> <keys>", "Holds only these keys"),
			line("/bot keys <bot>", "Lets go of all keys"),
			line("Keys", "forward back left right jump sneak sprint")),
		topic("/bot verify", "Tests a bot's movement",
			line("/bot verify", "A bot copies you for 15 seconds"))
	);

	/** Those of {@code /apexbot}, and the mod's other commands. */
	public static final List<Topic> APEXBOT = List.of(
		topic("/apexbot spawn", "Spawns a bot that fights",
			line("/apexbot spawn <name>", "Spawns it where you look"),
				line("/apexbot spawn <name> <x y z>", "Spawns it at a position")),
		topic("/apexbot mass_spawn", "Spawns many bots",
			line("/apexbot mass_spawn <number_of_bots>", "Spawns up to 1000"),
				line("/apexbot mass_spawn <number_of_bots> <x y z>", "Around a position")),
		topic("/apexbot start", "Starts a fight",
			line("/apexbot start <bot> <targets>", "Fights them"),
			line("/apexbot start Bot1 @a !Steve", "Everyone but Steve")),
		topic("/apexbot stop", "Stops fighting",
			line("/apexbot stop", "Stops all bots"),
			line("/apexbot stop <bots>", "Stops these bots")),
		topic("/apexbot kill", "Removes bots that fight",
			line("/apexbot kill", "Removes them all"),
			line("/apexbot kill <bots>", "Removes these bots")),
		topic("/apexbot difficulty", "How good bots are",
			line("/apexbot difficulty <easy|medium|hard|extreme>", "For all bots, also new ones"),
			line("/apexbot difficulty <easy|medium|hard|extreme> <bots>", "Only for these"),
			line("/apexbot difficulty list", "Shows it for each bot")),
		topic("/apexbot combat_mode", "How bots fight",
			line("/apexbot combat_mode auto <bots>", "Goes by their items"),
			line("/apexbot combat_mode sword <bots>", "Sword only"),
			line("/apexbot combat_mode diamond_smp <bots>", "Sword, axe, shield"),
			line("/apexbot combat_mode mace <bots>", "Mace dives"),
			line("/apexbot combat_mode cpvp <bots>", "End crystals"),
			line("/apexbot combat_mode tnt_minecart <bots>", "TNT minecarts")),
		topic("/apexbot stats", "Shows a bot's settings",
			line("/apexbot stats <bot>", "Health, mode, team, gamerules")),
		topic("/apexbot debug", "Shows what bots are thinking",
			line("/apexbot debug", "What all bots do, and the lag"),
			line("/apexbot debug <bot>", "Everything about one bot")),
		topic("/apexbot config", "Changes the settings",
			line("/apexbot config", "Opens the settings screen"),
			line("/apexbot config show <setting>", "Explains a setting"),
			line("/apexbot config reload", "Reads config.json again")),
		topic("/apexbot team", "Teams of bots and players",
			line("/apexbot team create <team>", "Makes a team"),
			line("/apexbot team delete <team>", "Deletes a team"),
			line("/apexbot team rename <team> <new_name>", "Keeps all its settings"),
			line("/apexbot team color <color|none> <team>", "Color of its names"),
			line("/apexbot team add <team> <who>", "Adds players or bots"),
			line("/apexbot team remove <team> <who>", "Takes them out"),
			line("/apexbot team list", "Lists teams and members"),
			line("/apexbot team mass_spawn <number_of_bots> <team> [x y z]", "Spawns bots in it"),
			line("/apexbot team mass_remove <number_of_bots> <team>", "Removes bots of it"),
			line("/apexbot team kit <kit> <team>", "Gives everyone a kit"),
			line("/apexbot team difficulty <level> [team]", "Sets its difficulty"),
			line("/apexbot team difficulty list [team]", "Shows it"),
			line("/apexbot team stats [team]", "Alive, kills, targets, gamerules"),
			line("/apexbot team start <team> <targets>", "Fights teams or players"),
			line("/apexbot team start reds @a !Steve", "Everyone but Steve"),
			line("/apexbot team stop <team>", "Stops all its bots")),
		topic("/apexbot kit", "Gives a kit, like /kit give",
			line("/apexbot kit <kit> <who>", "Replaces their items")),
		topic("/apexbot gamerule", "What bots may do",
			line("/apexbot gamerule", "Lists all rules"),
			line("/apexbot gamerule <rule>", "Shows one rule"),
			line("/apexbot gamerule <rule> <true|false|auto>", "For all bots"),
			line("/apexbot gamerule <rule> <true|false|auto> <bot>", "For one bot"),
			line("/apexbot gamerule <rule> <true|false|auto> <team>", "For one team"),
			line("/apexbot gamerule all <true|false|auto>", "Sets every rule"),
			line("/apexbot gamerule friendly_fire <true|false|auto> [team]", "Hurting teammates")),
		topic("/apexbot move", "Teaches bots your moves",
			line("/apexbot move record <name>", "Starts recording you"),
			line("/apexbot move record stop", "Saves the recording"),
			line("/apexbot move record cancel", "Throws it away"),
			line("/apexbot move teach <move> <bots>", "Use it in fights"),
			line("/apexbot move forget <move> <bots>", "Stop using it"),
			line("/apexbot move frequency <move> <seconds|auto> <bots>", "How often they use it"),
			line("/apexbot move use <move> <bots>", "Do it once, now"),
			line("/apexbot move give <move> <bots>", "Gives them what it takes"),
			line("/apexbot move list", "Lists all moves"),
			line("/apexbot move info <move>", "Shows its steps and items"),
			line("/apexbot move rename <move> <new_name>", "Bots still know it"),
			line("/apexbot move delete <move>", "Deletes a move")),
		topic("/apexbot practice", "Bots to practice against",
			line("/apexbot practice list", "What you can practice, and the bots"),
			line("/apexbot practice spawn <practice> [x y z]", "Spawns another bot"),
			line("/apexbot practice remove <bot>", "Removes it. A practice: all its bots"),
			line("/apexbot practice show <bot>", "Its settings. A practice: of new bots"),
			line("/apexbot practice set <bot> <setting> <value>", "Changes one"),
			line("/apexbot practice items <bot>", "Opens what it carries"),
			line("/apexbot practice kit <bot> <kit>", "Gives it a kit"),
			line("/apexbot practice reset <bot>", "As it was at first"),
			line("/apexbot practice apply <bot>", "Respawns it with all changes")),
		topic("/apexbot world", "Kits and more for maps you share",
			line("/apexbot world", "What this world has of its own"),
			line("/apexbot world export [what]", "Copies yours into this world"),
			line("/apexbot world import [what]", "Copies those of this world to yours"),
			line("/apexbot world delete [what]", "Takes them out of this world"),
			line("[what]", "Some of: kits moves builds settings"),
			line("/kit give own.sword @s", "Yours, if the world has a sword too")),
		new Topic("/bot", "Orders for bots, such as walking and building", overview(BOT)),
		topic("/kit", "Saves and gives sets of items",
			line("/kit create <kit>", "Saves what you carry"),
			line("/kit give <kit> <who>", "Gives it to players or bots"),
			line("/kit equip <kit>", "Gives it to yourself"),
			line("/kit list", "Lists all kits"),
			line("/kit delete <kit>", "Deletes a kit")),
		topic("/heal", "Fills health and food",
			line("/heal", "Heals yourself"),
			line("/heal <targets>", "Heals players, bots or mobs")),
		topic("/nick", "Changes a name and skin",
			line("/nick <targets> <nickname>", "Name and skin of that account")),
		topic("/unnick", "Undoes /nick and /skin",
			line("/unnick", "Your real name and skin"),
			line("/unnick <targets>", "Theirs")),
		topic("/skin", "Changes only the skin",
			line("/skin <targets> <chosen_player>", "Skin of that account")),
		topic("/healthdisplay", "Health below names",
			line("/healthdisplay", "Says if it is on"),
			line("/healthdisplay <true|false>", "Turns it on or off")),
		// The client answers this one, see NameTags
		topic("/nametag", "Hides names, only for you",
			line("/nametag <on|off>", "Needs the mod in your own game"),
			line("/nametag", "Says if they are on")),
		topic("/invsee", "Opens someone's inventory",
			line("/invsee <target>", "See and change their items"))
	);

	private HelpCommand() {
	}

	private static Topic topic(final String command, final String summary, final Line... lines) {
		return new Topic(command, summary, List.of(lines));
	}

	private static Line line(final String usage, final String explanation) {
		return new Line(usage, explanation);
	}

	/** For the commands made by {@link OrderCommands} that can be repeated. */
	private static Topic pressing(final String name, final String summary) {
		String command = "/bot " + name;
		return topic(command, summary,
			line(command + " [bots]", summary + " once"),
			line(command + " once [bots]", "The same"),
			line(command + " continuous [bots]", "Without a pause"),
			line(command + " interval <ticks> [bots]", "Again and again"));
	}

	private static List<Line> overview(final List<Topic> topics) {
		return topics.stream().map(topic -> line(topic.command(), topic.summary())).toList();
	}

	/** @param command what "help" belongs to, such as {@code /bot} */
	static LiteralArgumentBuilder<CommandSourceStack> create(final String command, final List<Topic> topics) {
		return Commands.literal("help")
			.executes(context -> {
				List<Line> lines = overview(topics);
				show(context.getSource(), format(lines) + "\n" + format(List.of(line(command + " help <command>", "More about one command"))));
				return lines.size();
			})
			.then(word("command", server -> topics.stream().map(Topic::name).toList()).executes(context -> explain(context, command, topics)));
	}

	private static int explain(final CommandContext<CommandSourceStack> context, final String command, final List<Topic> topics) throws CommandSyntaxException {
		String name = text(context, "command");
		Topic topic = topics.stream().filter(one -> one.name().equalsIgnoreCase(name)).findFirst().orElse(null);
		if (topic == null) {
			throw error("There is no command " + name + ". " + command + " help lists them all");
		}

		show(context.getSource(), format(topic.lines()));
		return topic.lines().size();
	}

	private static String format(final List<Line> lines) {
		return lines.stream().map(line -> command(line.usage()) + " " + line.explanation()).collect(Collectors.joining("\n"));
	}
}
