package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** {@code /heal}: full health, food and saturation, for whoever types it or for others. */
public final class HealCommand {
	private static final int FULL = 20;

	private HealCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("heal")
				.requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
				.executes(context -> heal(context.getSource(), List.of(context.getSource().getPlayerOrException())))
				.then(words("targets", CommandArguments::anyone).executes(context -> heal(context.getSource(), someone(context, "targets"))))
		);
	}

	private static int heal(final CommandSourceStack source, final List<? extends Entity> targets) throws CommandSyntaxException {
		// Someone on the death screen has to respawn first
		List<LivingEntity> healed = targets.stream().filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).filter(LivingEntity::isAlive).toList();
		if (healed.isEmpty()) {
			throw error("Nobody there to heal");
		}

		for (LivingEntity entity : healed) {
			entity.setHealth(entity.getMaxHealth());
			if (entity instanceof Player player) {
				player.getFoodData().setFoodLevel(FULL);
				player.getFoodData().setSaturation(FULL);
			}
		}

		reply(source, "Healed " + (healed.size() == 1 ? name(healed.getFirst().getName().getString()) : healed.size() + " targets"));
		return healed.size();
	}
}
