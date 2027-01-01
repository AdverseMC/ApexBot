package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.bots;
import static dev.apexbot.command.CommandArguments.names;
import static dev.apexbot.command.CommandArguments.players;
import static dev.apexbot.command.CommandArguments.someBots;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.words;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ai.Orders;
import dev.apexbot.ai.Orders.Action;
import dev.apexbot.ai.Orders.Key;
import dev.apexbot.ai.Orders.Pace;
import dev.apexbot.ai.ApexBot;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The parts of {@code /bot} that tell bots what to do. All end with an optional list of bots, and mean every bot without it.
 *
 * <p>To add one: write a {@code .then(forBots(...))} below that calls something in {@link Orders} for each bot.
 */
final class OrderCommands {
	private static final List<String> KEYS = Arrays.stream(Key.values()).map(Key::id).toList();
	private static final int LONGEST_INTERVAL = 72000;
	/** With more bots than this, nobody wants to read when each of them arrives. */
	static final int MAX_REPORTS = 5;

	/** What to do with the bots that were named. */
	private interface Order {
		void give(CommandContext<CommandSourceStack> context, List<ApexBot> bots) throws CommandSyntaxException;
	}

	private OrderCommands() {
	}

	static void addTo(final LiteralArgumentBuilder<CommandSourceStack> command) {
		command
			.then(Commands.literal("follow").then(forBots(Commands.argument("target", EntityArgument.player()), OrderCommands::follow)))
			.then(Commands.literal("go").then(forBots(Commands.argument("position", Vec3Argument.vec3()), OrderCommands::go)))
			.then(forBots(Commands.literal("stop"), OrderCommands::stop))
			.then(action("attack", Action.ATTACK, "Attacking"))
			.then(action("use", Action.USE, "Using"))
			.then(action("jump", Action.JUMP, "Jumping"))
			.then(action("drop", Action.DROP, "Dropping items"))
			.then(action("dropStack", Action.DROP_STACK, "Dropping stacks"))
			.then(action("swapHands", Action.SWAP_HANDS, "Swapping hands"))
			.then(forBots(Commands.literal("sneak"), orders("Sneaking", orders -> orders.press(Key.SNEAK))))
			.then(forBots(Commands.literal("unsneak"), orders("No longer sneaking", orders -> orders.release(Key.SNEAK))))
			.then(forBots(Commands.literal("sprint"), orders("Sprinting", orders -> orders.press(Key.SPRINT))))
			.then(forBots(Commands.literal("unsprint"), orders("No longer sprinting", orders -> orders.release(Key.SPRINT))))
			.then(
				Commands.literal("move")
					.then(forBots(Commands.literal("forward"), orders("Moving forward", orders -> orders.press(Key.FORWARD))))
					.then(forBots(Commands.literal("backward"), orders("Moving backward", orders -> orders.press(Key.BACK))))
					.then(forBots(Commands.literal("left"), orders("Moving left", orders -> orders.press(Key.LEFT))))
					.then(forBots(Commands.literal("right"), orders("Moving right", orders -> orders.press(Key.RIGHT))))
					.then(forBots(Commands.literal("stop"), orders("Standing still", Orders::stand)))
			)
			.then(look())
			.then(turn())
			.then(Commands.literal("hotbar").then(forBots(Commands.argument("slot", Arguments.wholeNumber(1, 9)), OrderCommands::hotbar)))
			.then(forBots(Commands.literal("mount"), OrderCommands::mount))
			.then(forBots(Commands.literal("dismount"), (context, bots) -> {
				bots.forEach(bot -> bot.body().controls().dismount());
				reply(context.getSource(), "Dismounted: " + names(bots));
			}))
			.then(
				Commands.literal("keys")
					.then(
						Commands.argument("bot", Arguments.word())
							.suggests(Arguments.suggestions((server, builder) -> CommandText.suggest(CommandArguments.botNames(server).stream().filter(name -> !name.startsWith("@")).toList(), builder)))
							.executes(context -> keys(context, ""))
							.then(
								Commands.argument("keys", Arguments.restOfLine())
									.suggests(Arguments.suggestions((server, builder) -> CommandText.suggestWord(KEYS, builder)))
									.executes(context -> keys(context, text(context, "keys")))
							)
					)
			);
	}

	// ---- Building blocks ----

	/** Ends a command with an optional list of bots. */
	private static <T extends ArgumentBuilder<CommandSourceStack, T>> T forBots(final T command, final Order order) {
		return command.executes(context -> give(context, order, bots(context).all()))
			.then(words("bots", CommandArguments::botNames).executes(context -> give(context, order, someBots(context))));
	}

	private static int give(final CommandContext<CommandSourceStack> context, final Order order, final List<ApexBot> bots) throws CommandSyntaxException {
		if (bots.isEmpty()) {
			throw error("There are no bots");
		}

		order.give(context, bots);
		return bots.size();
	}

	private static Order orders(final String description, final Consumer<Orders> order) {
		return (context, bots) -> {
			bots.forEach(bot -> order.accept(bot.orders()));
			replyOrder(context, description, bots);
		};
	}

	/** Orders have to wait for a fight. */
	private static void replyOrder(final CommandContext<CommandSourceStack> context, final String description, final List<ApexBot> bots) {
		reply(context.getSource(), description + ": " + names(bots) + (bots.stream().anyMatch(ApexBot::isFighting) ? ". Whoever is fighting does so afterwards" : ""));
	}

	/** Something that can be done once, all the time, or every few ticks. */
	private static LiteralArgumentBuilder<CommandSourceStack> action(final String name, final Action action, final String description) {
		return forBots(Commands.literal(name), orders(description + " once", orders -> orders.act(action, Pace.ONCE)))
			.then(forBots(Commands.literal("once"), orders(description + " once", orders -> orders.act(action, Pace.ONCE))))
			.then(forBots(Commands.literal("continuous"), orders(description + " continuously", orders -> orders.act(action, Pace.CONTINUOUS))))
			.then(Commands.literal("interval").then(forBots(Commands.argument("ticks", Arguments.wholeNumber(1, LONGEST_INTERVAL)), (context, bots) -> {
				int ticks = IntegerArgumentType.getInteger(context, "ticks");
				orders(description + " every " + ticks + " ticks", orders -> orders.act(action, new Pace(ticks))).give(context, bots);
			})));
	}

	// ---- Getting somewhere ----

	private static void follow(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) throws CommandSyntaxException {
		ServerPlayer leader = players(context, "target").getFirst();
		// Nobody can follow themselves
		List<ApexBot> followers = bots.stream().filter(bot -> bot.body().player() != leader).toList();
		if (followers.isEmpty()) {
			throw error("That leaves nobody to follow " + leader.getGameProfile().name());
		}

		followers.forEach(bot -> bot.orders().follow(leader.getUUID()));
		replyOrder(context, "Following " + name(leader.getGameProfile().name()), followers);
	}

	private static void go(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) {
		CommandSourceStack source = CommandBlocks.listening(context.getSource());
		Vec3 position = Vec3Argument.getVec3(context, "position");
		for (ApexBot bot : bots) {
			bot.orders().go(position, outcome -> {
				if (bots.size() <= MAX_REPORTS) {
					show(source, name(bot.label()) + " " + outcome);
				}
			});
		}

		replyOrder(context, "Going to " + BlockPos.containing(position).toShortString(), bots);
	}

	/** Fighting too. */
	private static void stop(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) {
		for (ApexBot bot : bots) {
			bot.orders().clear();
			bot.stopFighting();
		}

		reply(context.getSource(), "Stopped " + names(bots));
	}

	private static void mount(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) throws CommandSyntaxException {
		List<ApexBot> riders = bots.stream().filter(bot -> bot.body().controls().mount()).toList();
		if (riders.isEmpty()) {
			throw error("There is nothing to ride within 3 blocks");
		}

		reply(context.getSource(), "Mounted: " + names(riders));
	}

	// ---- Looking ----

	private static LiteralArgumentBuilder<CommandSourceStack> look() {
		return Commands.literal("look")
			.then(forBots(Commands.literal("north"), look("north", 180.0F)))
			.then(forBots(Commands.literal("east"), look("east", -90.0F)))
			.then(forBots(Commands.literal("south"), look("south", 0.0F)))
			.then(forBots(Commands.literal("west"), look("west", 90.0F)))
			.then(forBots(Commands.literal("up"), turn("Looking up", bot -> bot.body().controls().look(yaw(bot), -90.0F))))
			.then(forBots(Commands.literal("down"), turn("Looking down", bot -> bot.body().controls().look(yaw(bot), 90.0F))))
			.then(Commands.literal("at").then(forBots(Commands.argument("position", Vec3Argument.vec3()), (context, bots) -> {
				Vec3 position = Vec3Argument.getVec3(context, "position");
				turn("Looking at " + BlockPos.containing(position).toShortString(), bot -> bot.body().controls().lookAt(position)).give(context, bots);
			})))
			.then(Commands.literal("player").then(forBots(Commands.argument("target", EntityArgument.player()), (context, bots) -> {
				ServerPlayer player = players(context, "target").getFirst();
				turn("Looking at " + name(player.getGameProfile().name()), bot -> {
					if (bot.body().player() != player) {
						bot.body().controls().lookAt(player.getEyePosition());
					}
				}).give(context, bots);
			})))
			.then(
				Commands.argument("yaw", Arguments.number(-360.0F, 360.0F))
					.then(forBots(Commands.argument("pitch", Arguments.number(-90.0F, 90.0F)), (context, bots) -> {
						float yaw = FloatArgumentType.getFloat(context, "yaw");
						float pitch = FloatArgumentType.getFloat(context, "pitch");
						turn("Looking at yaw " + yaw + ", pitch " + pitch, bot -> bot.body().controls().look(yaw, pitch)).give(context, bots);
					}))
			);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> turn() {
		return Commands.literal("turn")
			.then(forBots(Commands.literal("left"), turnBy("Turned left", -90.0F, 0.0F)))
			.then(forBots(Commands.literal("right"), turnBy("Turned right", 90.0F, 0.0F)))
			.then(forBots(Commands.literal("back"), turnBy("Turned around", 180.0F, 0.0F)))
			.then(
				Commands.argument("yaw", Arguments.number(-360.0F, 360.0F))
					.then(
						forBots(
							Commands.argument("pitch", Arguments.number(-180.0F, 180.0F)),
							(context, bots) -> turnBy("Turned", FloatArgumentType.getFloat(context, "yaw"), FloatArgumentType.getFloat(context, "pitch")).give(context, bots)
						)
					)
			);
	}

	private static Order look(final String direction, final float yaw) {
		return turn("Looking " + direction, bot -> bot.body().controls().look(yaw, 0.0F));
	}

	private static Order turnBy(final String description, final float yaw, final float pitch) {
		return turn(description, bot -> bot.body().controls().look(yaw(bot) + yaw, bot.body().player().getXRot() + pitch));
	}

	private static float yaw(final ApexBot bot) {
		return bot.body().player().getYRot();
	}

	/** Turns the head once. The bot is free to look elsewhere afterwards. */
	private static Order turn(final String description, final Consumer<ApexBot> turn) {
		return (context, bots) -> {
			bots.forEach(turn);
			reply(context.getSource(), description + ": " + names(bots));
		};
	}

	// ---- Keys ----

	private static void hotbar(final CommandContext<CommandSourceStack> context, final List<ApexBot> bots) throws CommandSyntaxException {
		int slot = IntegerArgumentType.getInteger(context, "slot");
		orders("Holding slot " + slot, orders -> orders.hold(slot - 1)).give(context, bots);
	}

	/** Holds exactly these keys. */
	private static int keys(final CommandContext<CommandSourceStack> context, final String text) throws CommandSyntaxException {
		ApexBot bot = CommandArguments.oneBot(context, text(context, "bot"));
		List<String> wanted = Arrays.stream(text.trim().split("\\s+")).filter(key -> !key.isEmpty()).toList();
		for (String key : wanted) {
			if (!KEYS.contains(key)) {
				throw error("Unknown key '" + key + "'. Use any of: " + String.join(" ", KEYS));
			}
		}

		for (Key key : Key.values()) {
			if (!wanted.contains(key.id())) {
				bot.orders().release(key);
			}
		}

		for (Key key : Key.values()) {
			if (wanted.contains(key.id())) {
				bot.orders().press(key);
			}
		}

		replyOrder(context, wanted.isEmpty() ? "Released all keys" : "Holding " + String.join(" ", wanted), List.of(bot));
		return 1;
	}
}
