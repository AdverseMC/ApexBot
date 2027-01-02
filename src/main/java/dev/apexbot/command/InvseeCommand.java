package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.spawn.PracticeBots.Target;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;

/** {@code /invsee}: opens the inventory of another player or a bot, to look at and to change. */
public final class InvseeCommand {
	private InvseeCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("invsee")
				.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
				.then(words("target", server -> List.of(server.getPlayerNames())).executes(CommandBlocks.once(InvseeCommand::open)))
		);
	}

	private static int open(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer viewer = CommandBlocks.person(context.getSource());
		List<Entity> targets = someone(context, "target");
		if (targets.size() > 1) {
			throw error("Those are " + targets.size() + " players, but only one inventory can be shown");
		}

		if (!(targets.getFirst() instanceof ServerPlayer target)) {
			throw error("Only players and bots have an inventory to show");
		}

		if (target == viewer) {
			throw error("That is you. Your own inventory is a key press away");
		}

		String name = target.getGameProfile().name();
		if (!target.isAlive()) {
			throw error(name + " is dead");
		}

		Target practising = ApexBots.of(context.getSource().getServer()).practiceBots().find(target);
		if (practising != null) {
			// Otherwise it would have its old items back right away
			PracticeItemsMenu.open(viewer, practising, PracticeItemsMenu.From.INVSEE);
			return 1;
		}

		viewer.openMenu(new SimpleMenuProvider((id, inventory, player) -> new InvseeMenu(id, inventory, target), Component.literal(name + "'s inventory")));
		return 1;
	}
}
