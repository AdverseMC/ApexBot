package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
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
import dev.apexbot.kit.Kit;
import dev.apexbot.text.Paint;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;

/** {@code /kit}, and {@code /apexbot kit <kit> <targets>}, which only gives them out. */
public final class KitCommand {
	private static final String NOT_SAVED = ", but it could not be saved. The server log says why";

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

	static Collection<String> kitNames(final MinecraftServer server) {
		return ApexBots.of(server).kits().names();
	}

	private static Kit kit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Kit kit = mod(context).kits().get(text(context, "kit"));
		if (kit == null) {
			String problem = mod(context).kits().problem(text(context, "kit"));
			throw error(
				problem == null
					? "There is no kit named " + text(context, "kit") + ". Make one from what you carry with /kit create " + text(context, "kit")
					: "Kit " + text(context, "kit") + " cannot be used, " + problem
			);
		}

		return kit;
	}

	private static int createKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String name = text(context, "kit");
		boolean replaced = mod(context).kits().contains(name);
		boolean saved = mod(context).kits().put(name, Kit.copyOf(context.getSource().getPlayerOrException()));
		reply(context.getSource(), (replaced ? "Replaced kit " : "Created kit ") + name(name) + " with what you are carrying" + (saved ? "" : Paint.warning(NOT_SAVED)));
		return 1;
	}

	private static int deleteKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		if (!mod(context).kits().contains(text(context, "kit"))) {
			throw error("There is no kit named " + text(context, "kit"));
		}

		boolean saved = mod(context).kits().remove(text(context, "kit"));
		reply(context.getSource(), "Deleted kit " + name(text(context, "kit")) + (saved ? "" : Paint.warning(NOT_SAVED)));
		return 1;
	}

	private static int listKits(final CommandContext<CommandSourceStack> context) {
		Collection<String> names = mod(context).kits().names();
		show(context.getSource(), names.isEmpty() ? "There are no kits yet. Make one from what you carry with " + command("/kit create <name>") : title("Kits: ") + Paint.names(names));
		return names.size();
	}

	private static int giveKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		int given = give(context, someone(context, "who"));
		reply(context.getSource(), "Gave kit " + name(text(context, "kit")) + " to " + given + (given == 1 ? " player" : " players"));
		return given;
	}

	/** Gives the kit of the argument. Bots in combat mode auto choose by the items how to fight. */
	static int give(final CommandContext<CommandSourceStack> context, final Collection<? extends Entity> receivers) throws CommandSyntaxException {
		Kit kit = kit(context);
		int given = 0;
		for (Entity entity : receivers) {
			if (entity instanceof ServerPlayer player) {
				kit.giveTo(player);
				given++;
				if (entity instanceof BotBody body) {
					bots(context).of(body).onItemsChanged();
				}
			}
		}

		if (given == 0) {
			throw error("Only players and bots can have a kit");
		}

		return given;
	}

	private static int equipKit(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		kit(context).giveTo(context.getSource().getPlayerOrException());
		reply(context.getSource(), "Equipped kit " + name(text(context, "kit")));
		return 1;
	}
}
