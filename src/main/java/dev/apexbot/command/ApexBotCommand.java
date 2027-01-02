package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandArguments.onlyBots;
import static dev.apexbot.command.CommandArguments.onlyFighters;
import static dev.apexbot.command.CommandArguments.position;
import static dev.apexbot.command.CommandArguments.someBots;
import static dev.apexbot.command.CommandArguments.someone;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.CombatMode;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.team.BotTeams;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.LongSummaryStatistics;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** {@code /apexbot}: everything a person can tell the bots. The larger parts have their own classes. */
public final class ApexBotCommand {
	private static final Component REMOVED = Component.literal("Removed by command");
	private static final double SPAWN_LOOK_DISTANCE = 64.0;
	private static final Predicate<CommandSourceStack> ALLOWED = Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));

	private ApexBotCommand() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
			Commands.literal("apexbot")
				.requires(ALLOWED)
				.then(
					Commands.literal("spawn")
						.then(
							Commands.argument("name", Arguments.word())
								.executes(once(context -> spawn(context, findSpot(context.getSource()))))
								.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> spawn(context, position(context)))))
						)
				)
				.then(
					Commands.literal("mass_spawn")
						.then(
							MassSpawnCommand.count()
								.executes(once(context -> MassSpawnCommand.spawn(context, context.getSource().getPosition(), null)))
								.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> MassSpawnCommand.spawn(context, position(context), null))))
						)
				)
				.then(Commands.literal("start").then(words("bot_and_targets", CommandArguments::anyone).executes(ApexBotCommand::start)))
				.then(
					Commands.literal("stop")
						.executes(context -> stop(context, allFighters(context)))
						.then(words("bots", CommandArguments::fighterNames).executes(context -> stop(context, onlyFighters(someBots(context)))))
				)
				.then(
					Commands.literal("kill")
						.executes(ApexBotCommand::killAll)
						.then(words("bots", CommandArguments::fighterNames).executes(context -> kill(context, onlyFighters(someBots(context)))))
				)
				.then(
					Commands.literal("difficulty")
						.then(Commands.literal("list").executes(ApexBotCommand::listDifficulties))
						.then(
							word("level", server -> ApexBots.of(server).manager().profiles().difficulties())
								.executes(ApexBotCommand::setDifficultyForAll)
								.then(words("who", CommandArguments::anyone).executes(ApexBotCommand::setDifficulty))
						)
				)
				.then(
					Commands.literal("combat_mode")
						.then(word("mode", server -> CombatMode.choices()).then(words("who", CommandArguments::anyone).executes(ApexBotCommand::setMode)))
				)
				.then(StatusCommand.stats())
				.then(StatusCommand.debug())
				.then(ConfigCommand.create())
				.then(TeamCommand.create())
				.then(KitCommand.giving("kit"))
				.then(GameruleCommand.create())
				.then(MoveCommand.create())
				.then(PracticeCommand.create())
				.then(WorldCommand.create())
				.then(HelpCommand.create("/apexbot", HelpCommand.APEXBOT))
		);
	}

	/** Whether they can use this command at all. */
	static boolean isAllowedTo(final ServerPlayer player) {
		return ALLOWED.test(player.createCommandSourceStack());
	}

	/**
	 * Why the menu cannot do something for a player, or null if it can.
	 *
	 * @param what such as "use kits"
	 */
	static @Nullable String refusal(final ServerPlayer player, final String what) {
		if (!isAllowedTo(player)) {
			return "Only operators can " + what + ". In a world of your own, allow commands first";
		}

		return ApexBots.ifRunning() == null ? "ApexBot is turned off. Turn it on in its settings to " + what : null;
	}

	private static int spawn(final CommandContext<CommandSourceStack> context, final Vec3 spot) throws CommandSyntaxException {
		CommandSourceStack source = CommandBlocks.listening(context.getSource());
		String name = text(context, "name");
		BotBody existing = mod(context).bodies().get(name);
		if (existing != null) {
			existing.despawn(REMOVED);
		}

		// Facing whoever has spawned it
		float yaw = source.getRotation().y + (source.getEntity() instanceof LivingEntity ? 180.0F : 0.0F);
		BotSpawnRequest request = BotSpawnRequest.of(name, source.getLevel(), spot, yaw, 0.0F);
		return CommandText.reportSpawn(source, mod(context).bodies().spawnWithSkin(request).thenApply(body -> {
			bots(context).spawned(body, true);
			return body;
		}), "Spawned %s. Give it a kit, then use " + command("/apexbot start"));
	}

	/** On the block the player is looking at, or a few steps in front of them if they look at nothing. */
	static Vec3 findSpot(final CommandSourceStack source) {
		return source.getEntity() instanceof LivingEntity viewer ? findSpot(source.getLevel(), viewer) : CommandBlocks.place(source);
	}

	static Vec3 findSpot(final ServerLevel level, final LivingEntity viewer) {
		if (viewer.pick(SPAWN_LOOK_DISTANCE, 1.0F, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = hit.getBlockPos();
			BlockPos top = isOpen(level, pos) ? pos : pos.above();
			if (isOpen(level, top) && isOpen(level, top.above())) {
				return Vec3.atBottomCenterOf(top);
			}

			// Looking at the side of a wall: the ground in front of it
			BlockPos front = pos.relative(hit.getDirection());
			for (int i = 0; i < 10 && isOpen(level, front.below()); i++) {
				front = front.relative(Direction.DOWN);
			}

			if (isOpen(level, front) && isOpen(level, front.above())) {
				return Vec3.atBottomCenterOf(front);
			}
		}

		return viewer.position().add(Vec3.directionFromRotation(0.0F, viewer.getYRot()).scale(4.0));
	}

	static boolean isOpen(final ServerLevel level, final BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** {@code start <bot> <targets>}. The first word may also be a selector, which only whole-line arguments accept. */
	private static int start(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		List<String> words = PlayerList.split(text(context, "bot_and_targets"));
		if (words.size() < 2) {
			throw error("Say which bot and whom to fight, for example: /apexbot start Bot1 @a");
		}

		CommandSourceStack source = context.getSource();
		List<ApexBot> bots = onlyFighters(someBots(context, words.subList(0, 1)));
		List<LivingEntity> targets = PlayerList.resolve(source, words.subList(1, words.size()), source.getServer().getPlayerList().getPlayers())
			.stream()
			.filter(LivingEntity.class::isInstance)
			.map(LivingEntity.class::cast)
			.toList();
		List<UUID> ids = targets.stream().map(Entity::getUUID).toList();
		List<ApexBot> started = new ArrayList<>();
		// How many each of them really fights
		LongSummaryStatistics counts = new LongSummaryStatistics();
		for (ApexBot bot : bots) {
			long enemies = targets.stream().filter(target -> target != bot.body().player() && !BotTeams.areAllies(bot.body().player(), target)).count();
			if (enemies > 0) {
				bot.startFighting(ids);
				started.add(bot);
				counts.accept(enemies);
			}
		}

		if (started.isEmpty()) {
			throw error("That leaves nobody to fight");
		}

		String enemies = (counts.getMin() == counts.getMax() ? "" : counts.getMin() + " to ") + counts.getMax() + (counts.getMax() == 1 ? " target" : " targets");
		reply(source, started.size() == 1 ? name(started.getFirst().label()) + " is fighting " + enemies : started.size() + " bots are fighting " + enemies + " each");
		return started.size();
	}

	/** Without those from {@code /bot spawn}, which have {@code /bot stop} and {@code /bot remove}. */
	private static List<ApexBot> allFighters(final CommandContext<CommandSourceStack> context) {
		return Difficulties.bots(mod(context), null);
	}

	private static int stop(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) {
		bots.forEach(ApexBot::stopFighting);
		reply(context.getSource(), bots.isEmpty() ? note("There are no bots") : "Stopped " + names(bots));
		return bots.size();
	}

	private static int killAll(final CommandContext<CommandSourceStack> context) {
		mod(context).massSpawner().cancelAll();
		return kill(context, allFighters(context));
	}

	static void remove(final ApexBots mod, final ApexBot bot) {
		// Leaving comes first, because temporary bots are taken out of their team then
		bot.body().despawn(REMOVED);
		mod.manager().forgetSettings(bot.name());
	}

	private static int kill(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) {
		// Leaving ends the nickname
		String names = names(bots);
		for (ApexBot bot : bots) {
			remove(mod(context), bot);
		}

		reply(context.getSource(), bots.isEmpty() ? note("There are no bots") : "Removed " + names);
		return bots.size();
	}

	private static int listDifficulties(final CommandContext<CommandSourceStack> context) {
		List<ApexBot> bots = allFighters(context);
		show(
			context.getSource(),
			bots.isEmpty()
				? "There are no bots"
				: bots.stream().map(bot -> name(bot.label()) + " is on " + value(bot.difficulty()) + ", " + value(bot.modeLabel())).collect(Collectors.joining("\n"))
		);
		return bots.size();
	}

	/** The argument "level". */
	static String difficulty(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String level = text(context, "level").toLowerCase(Locale.ROOT);
		List<String> known = bots(context).profiles().difficulties();
		if (!known.contains(level)) {
			throw error("Unknown difficulty " + level + ". Use one of: " + String.join(", ", known));
		}

		return level;
	}

	private static int setDifficulty(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String level = difficulty(context);
		List<ApexBot> bots = onlyFighters(onlyBots(context.getSource(), someone(context, "who")));
		reply(context.getSource(), Difficulties.set(mod(context), bots, level));
		return bots.size();
	}

	private static int setDifficultyForAll(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		reply(context.getSource(), Difficulties.setForAll(mod(context), difficulty(context)));
		return Math.max(1, allFighters(context).size());
	}

	private static int setMode(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CombatMode mode = CombatMode.byId(text(context, "mode"));
		if (mode == null && !text(context, "mode").equalsIgnoreCase(CombatMode.AUTO)) {
			throw error("Unknown combat mode " + text(context, "mode") + ". Use one of: " + String.join(", ", CombatMode.choices()));
		}

		List<ApexBot> bots = onlyFighters(onlyBots(context.getSource(), someone(context, "who")));
		bots.forEach(bot -> bots(context).setMode(bot, mode));
		reply(context.getSource(), "Combat mode is now " + value(mode == null ? CombatMode.AUTO : mode.id()) + " for " + names(bots));
		return bots.size();
	}
}
