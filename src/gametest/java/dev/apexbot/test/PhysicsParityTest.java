package dev.apexbot.test;

import dev.apexbot.FakePlayersMod;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.entity.FakeServerPlayer;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Starts the actual game, presses keys as a real player, has a bot press the same keys on an identical course 16 blocks
 * away, and compares the two tick by tick. This is what "same physics as a real player" is checked against.
 */
public final class PhysicsParityTest implements FabricClientGameTest {
	private static final BlockPos REAL_START = new BlockPos(0, -60, 0);
	private static final BlockPos BOT_START = REAL_START.south(16);
	private static final int SETTLE_TICKS = 20;
	/** The real player's packets may take a tick or two to arrive; that delay is not a physics difference. */
	private static final int MAX_DELAY = 3;
	private static final int TRIES = 3;

	private volatile @Nullable Consumer<MinecraftServer> atNextTick;

	private record Sample(Vec3 position, boolean onGround, boolean sprinting, double height, boolean collided, boolean minor) {
		static Sample of(final Player player, final BlockPos start) {
			return new Sample(player.position().subtract(Vec3.atLowerCornerOf(start)), player.onGround(), player instanceof FakeServerPlayer bot ? bot.isRunning() : player.isSprinting(), player.getBbHeight(), player.horizontalCollision, player.minorHorizontalCollision);
		}
	}

	private record Difference(int delay, double distance, int tick, int stateMismatches) {
	}

	@Override
	public void runTest(final ClientGameTestContext context) {
		String only = System.getenv().getOrDefault("APEXBOT_ONLY", "");
		List<String> report = new ArrayList<>();
		int failures = 0;
		int scenarios = 0;

		ServerTickEvents.START_LEVEL_TICK.register(level -> {
			Consumer<MinecraftServer> action = this.atNextTick;
			if (action != null && level.dimension() == Level.OVERWORLD) {
				this.atNextTick = null;
				action.accept(level.getServer());
			}
		});
		context.runOnClient(client -> {
			client.options.autoJump().set(false);
			client.options.sprintWindow().set(0);
		});
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksDownload();
			// APEXBOT_PART=1/3 runs every third scenario, so that several games can share the work
			String[] part = System.getenv().getOrDefault("APEXBOT_PART", "1/1").split("/");
			int index = 0;
			for (Scenario scenario : Scenarios.all()) {
				if (scenario.name.contains(only) && index++ % Integer.parseInt(part[1]) == Integer.parseInt(part[0]) - 1) {
					scenarios++;
					// The real client sometimes gets something a tick late, usually the first time. A real difference is there every time
					boolean same = false;
					for (int attempt = 1; attempt <= TRIES && !same; attempt++) {
						List<String> lines = new ArrayList<>();
						same = this.run(context, world, scenario, lines);
						if (same || attempt == TRIES) {
							report.addAll(lines);
						} else {
							report.add("RETRY     " + lines.getFirst().substring(10));
						}
					}

					failures += same ? 0 : 1;
				}
			}
		}

		report.forEach(System.out::println);
		String summary = failures + " of " + scenarios + " scenarios differ";
		System.out.println("[parity] " + summary);
		try {
			Files.write(Path.of("parity-report.txt"), report);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}

		if (failures > 0) {
			throw new AssertionError(summary);
		}
	}

	private boolean run(final ClientGameTestContext context, final TestSingleplayerContext world, final Scenario scenario, final List<String> report) {
		ServerPlayer real = world.getServer().computeOnServer(server -> world.getConnection().getServerPlayer());
		BotBody bot = world.getServer().computeOnServer(server -> {
			ServerLevel level = real.level();
			prepare(level, REAL_START, scenario);
			prepare(level, BOT_START, scenario);
			BotBody spawned = spawn(level, "Bot", start(BOT_START, scenario), Scenario.FORWARD);
			spawn(level, "HitsReal", start(REAL_START, scenario).multiply(1, 0, 1).add(-4, REAL_START.getY(), 3), 0.0F);
			spawn(level, "HitsBot", start(BOT_START, scenario).multiply(1, 0, 1).add(-4, BOT_START.getY(), 3), 0.0F);
			for (ServerPlayer player : List.of(real, spawned.player())) {
				reset(player);
				scenario.prepare.accept(player);
			}

			Vec3 start = start(REAL_START, scenario);
			real.connection.teleport(start.x, start.y, start.z, Scenario.FORWARD, 0.0F);
			return spawned;
		});
		this.press(context, world, bot, Input.EMPTY, Scenario.FORWARD, 0.0F);
		context.waitTicks(SETTLE_TICKS / 2);
		// Once more, now that the client knows its elytra is gone and so on
		world.getServer().runOnServer(server -> {
			Vec3 start = start(REAL_START, scenario);
			real.connection.teleport(start.x, start.y, start.z, Scenario.FORWARD, 0.0F);
		});
		context.waitTicks(SETTLE_TICKS / 2);

		List<Sample> realPath = new ArrayList<>();
		List<Sample> botPath = new ArrayList<>();
		for (Scenario.Step step : scenario.steps) {
			if (step.action() != null) {
				// During the next server tick, when both have moved: the point where mobs and explosions act on players
				this.atNextTick = server -> {
					step.action().run(real, FakePlayersMod.bodies(server).get("HitsReal").player());
					step.action().run(bot.player(), FakePlayersMod.bodies(server).get("HitsBot").player());
				};
				continue;
			}

			if (step.attack()) {
				int target = world.getServer().computeOnServer(server -> FakePlayersMod.bodies(server).get("HitsReal").player().getId());
				context.runOnClient(client -> client.gameMode.attack(client.player, client.level.getEntity(target)));
				this.atNextTick = server -> bot.player().attack(FakePlayersMod.bodies(server).get("HitsBot").player());
				continue;
			}

			this.press(context, world, bot, step.input(), step.yaw(), step.pitch());
			for (int i = 0; i < step.ticks(); i++) {
				context.waitTick();
				realPath.add(context.computeOnClient(client -> Sample.of(client.player, REAL_START)));
				botPath.add(world.getServer().computeOnServer(server -> Sample.of(bot.player(), BOT_START)));
			}
		}

		this.press(context, world, bot, Input.EMPTY, Scenario.FORWARD, 0.0F);
		context.waitTicks(MAX_DELAY);
		float[] health = world.getServer().computeOnServer(server -> {
			float[] result = {real.getHealth(), bot.player().getHealth(), exhaustion(real), exhaustion(bot.player())};
			FakePlayersMod.bodies(server).despawnAll(Component.literal("Scenario finished"));
			return result;
		});

		Difference difference = compare(realPath, botPath);
		boolean ok = difference.distance <= scenario.tolerance && difference.stateMismatches <= scenario.stateMismatches && health[0] == health[1] && Math.abs(health[2] - health[3]) < 0.02F;
		Vec3 end = realPath.getLast().position;
		String line = String.format(
			Locale.ROOT, "%-9s %-42s off by %.2e blocks at tick %d, %d state mismatches, delay %d, health %.2f/%.2f, hunger used %.3f/%.3f, real ended at (%.3f %.3f %.3f)",
			ok ? "SAME" : "DIFFERENT", scenario.name, difference.distance, difference.tick, difference.stateMismatches, difference.delay, health[0], health[1], health[2],
			health[3], end.x, end.y, end.z
		);
		report.add(line);
		if (!ok) {
			this.explain(realPath, botPath, difference, scenario.tolerance, report);
		}

		return ok;
	}

	private static float exhaustion(final ServerPlayer player) {
		// 4 exhaustion = 1 saturation, and 1 food once that runs out
		FoodData food = player.getFoodData();
		try {
			return 4.0F * (20.0F - food.getFoodLevel() + 5.0F - food.getSaturationLevel()) + foodField("exhaustionLevel").getFloat(food);
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
	}

	private static Field foodField(final String name) {
		try {
			Field field = FoodData.class.getDeclaredField(name);
			field.setAccessible(true);
			return field;
		} catch (NoSuchFieldException e) {
			throw new AssertionError(e);
		}
	}

	private static Vec3 start(final BlockPos start, final Scenario scenario) {
		return Vec3.atBottomCenterOf(start).add(0.0, scenario.startHeight, 0.0);
	}

	private static void prepare(final ServerLevel level, final BlockPos start, final Scenario scenario) {
		Scenario.Course course = new Scenario.Course(level, start);
		course.reset();
		scenario.build.accept(course);
	}

	private static BotBody spawn(final ServerLevel level, final String name, final Vec3 position, final float yaw) {
		try {
			return FakePlayersMod.bodies(level.getServer()).spawn(BotSpawnRequest.of(name, level, position, yaw, 0.0F));
		} catch (dev.apexbot.api.BotSpawnException e) {
			throw new AssertionError(e);
		}
	}

	private static void reset(final ServerPlayer player) {
		player.setGameMode(GameType.SURVIVAL);
		player.removeAllEffects();
		player.getInventory().clearContent();
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(20);
		player.getFoodData().setSaturation(5.0F);
		try {
			foodField("exhaustionLevel").setFloat(player.getFoodData(), 0.0F);
			foodField("tickTimer").setInt(player.getFoodData(), 0);
		} catch (IllegalAccessException e) {
			throw new AssertionError(e);
		}
		player.setDeltaMovement(Vec3.ZERO);
	}

	private void press(final ClientGameTestContext context, final TestSingleplayerContext world, final BotBody bot, final Input input, final float yaw, final float pitch) {
		key(context, options -> options.keyUp, input.forward());
		key(context, options -> options.keyDown, input.backward());
		key(context, options -> options.keyLeft, input.left());
		key(context, options -> options.keyRight, input.right());
		key(context, options -> options.keyJump, input.jump());
		key(context, options -> options.keyShift, input.shift());
		key(context, options -> options.keySprint, input.sprint());
		context.runOnClient(client -> {
			client.player.setYRot(yaw);
			client.player.setXRot(pitch);
		});
		world.getServer().runOnServer(server -> {
			bot.controls().setInput(input);
			bot.controls().look(yaw, pitch);
		});
	}

	private static void key(final ClientGameTestContext context, final Function<Options, KeyMapping> key, final boolean held) {
		if (held) {
			context.getInput().holdKey(key);
		} else {
			context.getInput().releaseKey(key);
		}
	}

	/** Finds the constant delay (bot versus real player) at which the two match best. */
	private static Difference compare(final List<Sample> real, final List<Sample> bot) {
		Difference best = null;
		for (int delay = -MAX_DELAY; delay <= MAX_DELAY; delay++) {
			double worst = 0.0;
			int worstTick = 0;
			int mismatches = 0;
			for (int tick = Math.max(0, -delay); tick < real.size() - Math.max(0, delay); tick++) {
				Sample a = real.get(tick);
				Sample b = bot.get(tick + delay);
				double distance = a.position.distanceTo(b.position);
				if (distance > worst) {
					worst = distance;
					worstTick = tick;
				}

				if (a.onGround != b.onGround || a.sprinting != b.sprinting || a.height != b.height || a.collided != b.collided) {
					mismatches++;
				}
			}

			if (best == null || worst < best.distance - 1.0E-9 || Math.abs(worst - best.distance) <= 1.0E-9 && mismatches < best.stateMismatches) {
				best = new Difference(delay, worst, worstTick, mismatches);
			}
		}

		return best;
	}

	/** Prints the ticks around the first difference. */
	private void explain(final List<Sample> real, final List<Sample> bot, final Difference difference, final double tolerance, final List<String> report) {
		int shown = 0;
		for (int tick = Math.max(0, -difference.delay); tick < real.size() - Math.max(0, difference.delay) && shown < 6; tick++) {
			Sample a = real.get(tick);
			Sample b = bot.get(tick + difference.delay);
			if (a.position.distanceTo(b.position) > Math.min(tolerance, 1.0E-6) || a.onGround != b.onGround || a.sprinting != b.sprinting || a.height != b.height || a.collided != b.collided) {
				report.add("    tick " + tick + ": real " + a);
				report.add("    " + " ".repeat(("tick " + tick).length()) + "  bot  " + b);
				shown++;
			}
		}
	}
}
