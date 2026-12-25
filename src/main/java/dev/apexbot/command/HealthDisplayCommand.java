package dev.apexbot.command;

import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.CommandDispatcher;
import dev.apexbot.ApexBots;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** {@code /healthdisplay}: turns the health below everyone's name on and off. */
public final class HealthDisplayCommand {
	private HealthDisplayCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("healthdisplay")
				.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
				.executes(context -> {
					show(context.getSource(), "The health display is " + (ApexBots.of(context.getSource().getServer()).healthDisplay().isOn() ? value("on") : value("off")));
					return 1;
				})
				.then(Commands.literal("true").executes(context -> set(context.getSource(), true)))
				.then(Commands.literal("false").executes(context -> set(context.getSource(), false)))
		);
	}

	private static int set(final CommandSourceStack source, final boolean on) {
		ApexBots mod = ApexBots.of(source.getServer());
		mod.healthDisplay().set(on);
		mod.markChanged();
		reply(source, "Turned the health display " + value(on ? "on" : "off"));
		return 1;
	}
}
