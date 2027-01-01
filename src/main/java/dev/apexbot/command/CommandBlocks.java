package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.api.BotBody;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/**
 * What is different when a command block uses a command: nobody has typed it, it may run again every tick, and the block stops
 * listening before slow commands have an answer. Functions of data packs are treated the same.
 */
final class CommandBlocks {
	/** A minecart with a command block runs it every 4 ticks, the others every tick. */
	private static final long LONGEST_GAP = 4;
	/** How far above a command block to look for room. */
	private static final int MAX_UP = 16;
	private static final Map<Key, Run> RUNS = new HashMap<>();

	/** @param who the block or the entity */
	private record Key(Object level, Object who, String command) {
	}

	/** @param started when it did something, in contrast to being refused */
	private record Run(long started, long last) {
	}

	private CommandBlocks() {
	}

	private static boolean isOwner(final CommandSourceStack source) {
		return source.permissions().hasPermission(Permissions.COMMANDS_OWNER);
	}

	/** Not the console, which has nobody next to it. */
	private static boolean isUsedBy(final CommandSourceStack source) {
		return (source.getEntity() == null || source.getEntity() instanceof MinecartCommandBlock) && !isOwner(source);
	}

	/** Whom a command is for that names nobody: whoever uses it. For a command block that is the closest person, like {@code @p} without bots. */
	static ServerPlayer person(final CommandSourceStack source) throws CommandSyntaxException {
		if (!isUsedBy(source)) {
			return source.getPlayerOrException();
		}

		return source.getLevel().players().stream()
			.filter(player -> !(player instanceof BotBody) && player.isAlive())
			.min(Comparator.comparingDouble(player -> player.distanceToSqr(source.getPosition())))
			.orElseThrow(() -> error("There is no player in this dimension whom it could be for"));
	}

	/** Where a bot can stand: not inside the command block, but above it. */
	static Vec3 place(final CommandSourceStack source) {
		ServerLevel level = source.getLevel();
		BlockPos pos = BlockPos.containing(source.getPosition());
		for (int up = 0; isUsedBy(source) && up <= MAX_UP; up++) {
			if (ApexBotCommand.isOpen(level, pos.above(up)) && ApexBotCommand.isOpen(level, pos.above(up + 1))) {
				return up == 0 ? source.getPosition() : Vec3.atBottomCenterOf(pos.above(up));
			}
		}

		return source.getPosition();
	}

	/**
	 * For commands that spawn bots, remove a number of them or open something. A repeating command block runs them once it is turned on, and not again every tick,
	 * which would be 20 crowds per second. If it fails, the next tick tries again.
	 */
	static Command<CommandSourceStack> once(final Command<CommandSourceStack> command) {
		return context -> {
			CommandSourceStack source = context.getSource();
			if (isOwner(source)) {
				return command.run(context);
			}

			long now = source.getLevel().getGameTime();
			// Later than now: that was in another world
			RUNS.values().removeIf(run -> now - run.last > LONGEST_GAP || run.last > now);
			Object who = source.getEntity() == null ? BlockPos.containing(source.getPosition()) : source.getEntity().getUUID();
			Key key = new Key(source.getLevel().dimension(), who, context.getInput());
			Run before = RUNS.get(key);
			// Several times in the same tick is something else, such as /execute for several players
			if (before != null && before.started != now) {
				RUNS.put(key, new Run(before.started, now));
				throw error("This has run already. To run it again, turn the command block off and on");
			}

			int result = command.run(context);
			RUNS.put(key, new Run(now, now));
			return result;
		};
	}

	/**
	 * For commands that have something to say later. By then a command block no longer listens, so it goes to the log, and to operators if the
	 * gamerule {@code command_block_output} is on.
	 */
	static CommandSourceStack listening(final CommandSourceStack source) {
		if (!isUsedBy(source)) {
			return source;
		}

		ServerLevel level = source.getLevel();
		if (level.getBlockEntity(BlockPos.containing(source.getPosition())) instanceof CommandBlockEntity block && !block.getCommandBlock().isTrackOutput()) {
			// Somebody wants it to be silent
			return source;
		}

		int start = level.getServer().getTickCount();
		return source.withSource(new CommandSource() {
			@Override
			public void sendSystemMessage(final Component message) {
				source.sendSystemMessage(message);
				if (level.getServer().getTickCount() != start) {
					level.getServer().sendSystemMessage(message);
				}
			}

			@Override
			public boolean acceptsSuccess() {
				return level.getGameRules().get(GameRules.SEND_COMMAND_FEEDBACK);
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return level.getGameRules().get(GameRules.COMMAND_BLOCK_OUTPUT);
			}
		});
	}
}
