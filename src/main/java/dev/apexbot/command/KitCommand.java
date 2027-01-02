package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Shelves;
import dev.apexbot.kit.Kit;
import dev.apexbot.kit.Kits;
import dev.apexbot.text.Paint;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;

/** {@code /kit}, and {@code /apexbot kit <kit> <targets>}, which only gives them out. */
public final class KitCommand {
	static final String NOT_SAVED = ", but it could not be saved. The server log says why";

	private KitCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(create().requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("kit")
			.then(Commands.literal("create").then(Commands.argument("kit", Arguments.word()).executes(KitCommand::createKit)))
			.then(Commands.literal("delete").then(word("kit", KitCommand::kitNames).executes(KitCommand::deleteKit)))
			.then(Commands.literal("list").executes(KitCommand::listKits))
			.then(giving("give"))
			.then(Commands.literal("equip").then(word("kit", KitCommand::kitNames).executes(KitCommand::equipKit)));
	}

	/** The name of the command, then which kit for whom. */
	static LiteralArgumentBuilder<CommandSourceStack> giving(final String command) {
		return Commands.literal(command).then(word("kit", KitCommand::kitNames).then(words("who", CommandArguments::anyone).executes(KitCommand::giveKit)));
	}

	/** As they are typed in commands. */
	static Collection<String> kitNames(final MinecraftServer server) {
		return ApexBots.of(server).kits().names().stream().map(Kits::commandName).toList();
	}

	static Kit kit(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		Kit kit = kits.get(name);
		if (kit == null) {
			String problem = kits.problem(name);
			throw error(problem == null ? "There is no kit named " + name + ". Make one from what you carry with /kit create " + name : "Kit " + name + " cannot be used, " + problem);
		}

		return kit;
	}

	private static int createKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		reply(context.getSource(), create(context.getSource(), text(context, "kit")));
		return 1;
	}

	/** Also replaces one. This and the methods like it return what to tell the player. */
	static String create(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		boolean replaced = kits.contains(name);
		ServerPlayer person = CommandBlocks.person(source);
		boolean saved = kits.put(name, Kit.copyOf(person));
		return (replaced ? "Replaced " : "Created ") + which(kits.shelves(), "kit", name) + " with what " + (person == source.getEntity() ? "you are" : name(person.getGameProfile().name()) + " is") + " carrying" + (saved ? "" : Paint.warning(NOT_SAVED));
	}

	private static int deleteKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		reply(context.getSource(), delete(context.getSource(), text(context, "kit")));
		return 1;
	}

	static String delete(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		checkExists(kits, name);
		String which = which(kits.shelves(), "kit", name);
		boolean saved = kits.remove(name);
		return "Deleted " + which + (saved ? "" : Paint.warning(NOT_SAVED));
	}

	static String rename(final CommandSourceStack source, final String name, final String newName) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		checkExists(kits, name);
		String after = kits.shelves().renamed(name, newName);
		// Only other spaces or capital letters are fine
		if (!Kits.isValidName(Shelves.bare(newName)) || !Kits.isSameName(kits.shelves().listedName(name), after)) {
			checkNewName(kits, after);
		}

		String which = which(kits.shelves(), "kit", name);
		boolean saved = kits.rename(name, after);
		return "Renamed " + which + " to " + name(kits.shelves().title(after)) + (saved ? "" : Paint.warning(NOT_SAVED));
	}

	static String duplicate(final CommandSourceStack source, final String name, final String newName) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		checkExists(kits, name);
		String copy = kits.shelves().newName(newName);
		checkNewName(kits, copy);
		boolean saved = kits.duplicate(name, copy);
		return "Duplicated " + which(kits.shelves(), "kit", name) + " as " + which(kits.shelves(), "kit", copy) + (saved ? "" : Paint.warning(NOT_SAVED));
	}

	/** See {@link Shelves#describe}. Call this before the name is gone. */
	static String which(final Shelves<?> shelves, final String kind, final String name) {
		return shelves.describe(kind, name, name(shelves.title(name)));
	}

	static void checkExists(final Kits kits, final String name) throws CommandSyntaxException {
		if (!kits.contains(name)) {
			throw error("There is no kit named " + name);
		}
	}

	static void checkNewName(final Kits kits, final String name) throws CommandSyntaxException {
		if (!Kits.isValidName(Shelves.bare(name))) {
			throw error("A kit cannot have that name");
		} else if (kits.contains(name)) {
			throw error("There already is a kit named " + kits.shelves().title(name));
		}
	}

	static String setIcon(final CommandSourceStack source, final String name, final String item) throws CommandSyntaxException {
		Kits kits = ApexBots.of(source.getServer()).kits();
		checkExists(kits, name);
		checkItem(item);
		boolean saved = kits.setIcon(name, item);
		return "Changed the icon of " + which(kits.shelves(), "kit", name) + (saved ? "" : Paint.warning(NOT_SAVED));
	}

	/** @param item an id */
	static void checkItem(final String item) throws CommandSyntaxException {
		Identifier id = Identifier.tryParse(item);
		if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
			throw error("The server does not know the item " + item);
		}
	}

	private static int listKits(final CommandContext<CommandSourceStack> context) {
		Collection<String> names = kitNames(context.getSource().getServer());
		show(context.getSource(), names.isEmpty() ? "There are no kits yet. Make one from what you carry with " + command("/kit create <name>") : title("Kits: ") + Paint.names(names));
		return names.size();
	}

	private static int giveKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String kit = text(context, "kit");
		int given = give(context.getSource(), kit, someone(context, "who"));
		reply(context.getSource(), gave(context.getSource(), kit, given));
		return given;
	}

	static String gave(final CommandSourceStack source, final String kit, final int given) {
		return "Gave " + which(ApexBots.of(source.getServer()).kits().shelves(), "kit", kit) + " to " + given + (given == 1 ? " player" : " players");
	}

	/** Bots in combat mode auto choose by the items how to fight. */
	static int give(final CommandSourceStack source, final String name, final Collection<? extends Entity> receivers) throws CommandSyntaxException {
		Kit kit = kit(source, name);
		int given = 0;
		for (Entity entity : receivers) {
			if (entity instanceof ServerPlayer player) {
				kit.giveTo(player);
				ApexBots.of(source.getServer()).practiceBots().onItemsGiven(player, kit);
				given++;
				if (entity instanceof BotBody body) {
					ApexBots.of(source.getServer()).manager().of(body).onItemsChanged();
				}
			}
		}

		if (given == 0) {
			throw error("Only players and bots can have a kit");
		}

		return given;
	}

	private static int equipKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		reply(context.getSource(), equip(context.getSource(), text(context, "kit")));
		return 1;
	}

	static String equip(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		kit(source, name).giveTo(CommandBlocks.person(source));
		return "Equipped " + which(ApexBots.of(source.getServer()).kits().shelves(), "kit", name);
	}
}
