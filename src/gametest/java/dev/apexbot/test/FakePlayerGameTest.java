package dev.apexbot.test;

import dev.apexbot.FakePlayersMod;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBodies;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PotentSulfurBlock;
import net.minecraft.world.level.block.entity.PotentSulfurBlockEntity;
import net.minecraft.world.level.block.state.properties.PotentSulfurState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Checks that the rest of the game treats a bot as a player, and that bots leave nothing behind. */
public final class FakePlayerGameTest {
	private static final Component DONE = Component.literal("Test finished");
	private static final Input FORWARD = new Input(true, false, false, false, false, false, false);
	private static final Input FORWARD_SPRINT = new Input(true, false, false, false, false, false, true);
	private static final Input FORWARD_SNEAK = new Input(true, false, false, false, false, true, false);
	private static final Input JUMP = new Input(false, false, false, false, true, false, false);

	private static BotBodies bodies(final GameTestHelper helper) {
		return FakePlayersMod.bodies(helper.getLevel().getServer());
	}

	private static BotBody spawn(final ServerLevel level, final String name, final Vec3 position) {
		try {
			return FakePlayersMod.bodies(level.getServer()).spawn(BotSpawnRequest.of(name, level, position, -90.0F, 0.0F));
		} catch (BotSpawnException e) {
			throw new AssertionError(e);
		}
	}

	/** A stone floor somewhere far from the test structures. */
	private static Vec3 arena(final GameTestHelper helper, final int x, final int size) {
		BlockPos corner = new BlockPos(x, 100, 2000);
		for (BlockPos pos : BlockPos.betweenClosed(corner, corner.offset(size, 0, size))) {
			helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		return new Vec3(x, 101, 2000);
	}

	private static int run(final MinecraftServer server, final CommandSourceStack source, final String command) {
		int[] outcome = {0};
		server.getCommands().performPrefixedCommand(source.withCallback((success, result) -> outcome[0] = result), command);
		return outcome[0];
	}

	@GameTest(maxTicks = 60)
	public void isAPlayerToTheRestOfTheGame(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		MinecraftServer server = level.getServer();
		Vec3 position = arena(helper, 1000, 6).add(3, 0, 3);
		CommandSourceStack source = server.createCommandSourceStack().withLevel(level).withPosition(position);
		run(server, source, "bot spawn Visible");
		BotBody body = bodies(helper).get("visible");
		ServerPlayer bot = body.player();

		helper.assertValueEqual(bot.position(), position, "spawn position");
		helper.assertTrue(level.players().contains(bot), "missing from the world's player list");
		helper.assertTrue(server.getPlayerList().getPlayers().contains(bot), "missing from /list");
		helper.assertTrue(server.getPlayerList().getPlayerByName("Visible") == bot, "not found by name");
		helper.assertTrue(bot.getType() == EntityTypes.PLAYER, "wrong entity type");

		run(server, source, "team add testteam");
		helper.assertValueEqual(run(server, source, "team join testteam @a[distance=..2]"), 1, "players matched by @a");
		helper.assertTrue(bot.getTeam() != null && bot.getTeam().getName().equals("testteam"), "not in the team");
		run(server, source, "scoreboard objectives add testscore dummy");
		run(server, source, "scoreboard players set @p testscore 5");
		helper.assertValueEqual(run(server, source, "scoreboard players get Visible testscore"), 5, "score set through @p");
		helper.assertValueEqual(run(server, source, "execute if entity @a[team=testteam]"), 1, "players in the team");
		run(server, source, "give Visible diamond_sword");
		helper.assertTrue(!bot.getMainHandItem().isEmpty(), "/give did nothing");

		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(level.getEntitiesOfClass(ServerPlayer.class, new AABB(position, position).inflate(1.0)).contains(bot), "not found by area");
				helper.assertTrue(bot.onGround(), "not standing");
				helper.assertTrue(bot.tickCount > 0, "not ticking");
				float health = bot.getHealth();
				bot.hurtServer(level, level.damageSources().generic(), 4.0F);
				helper.assertValueEqual(bot.getHealth(), health - 4.0F, "health after damage");
				// What /kick does (the command itself is disabled on a test server)
				bot.connection.disconnect(Component.translatable("multiplayer.disconnect.kicked"));
			})
			.thenExecuteAfter(2, () -> {
				helper.assertTrue(!body.isSpawned() && bot.isRemoved(), "still there after a kick");
				helper.assertTrue(bodies(helper).get("Visible") == null, "still tracked by the mod");
				helper.assertTrue(server.getPlayerList().getPlayerByName("Visible") == null, "still in /list");
				helper.assertTrue(!level.players().contains(bot), "still in the world");
				helper.assertTrue(server.getScoreboard().getPlayersTeam("Visible") == null, "still in the team");
				helper.assertTrue(server.getScoreboard().getTrackedPlayers().stream().noneMatch(holder -> holder.getScoreboardName().equals("Visible")), "score left behind");
				helper.assertTrue(server.getConnection().getConnections().stream().noneMatch(connection -> connection.getClass().getName().contains("apexbot") && !connection.isConnected()), "dead connection left behind");
				run(server, source, "team remove testteam");
				run(server, source, "scoreboard objectives remove testscore");
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void deathRemovesTheBotAndTheNameIsFreeAgain(final GameTestHelper helper) {
		Vec3 position = arena(helper, 1100, 6).add(3, 0, 3);
		BotBody bot = spawn(helper.getLevel(), "Mortal", position);
		helper.startSequence()
			.thenExecuteAfter(3, () -> bot.player().kill(helper.getLevel()))
			.thenExecuteAfter(5, () -> helper.assertTrue(bot.player().isDeadOrDying(), "did not die"))
			.thenExecuteAfter(25, () -> {
				helper.assertTrue(!bot.isSpawned(), "still there after dying");
				spawn(helper.getLevel(), "Mortal", position).despawn(DONE);
			})
			.thenSucceed();
	}

	@GameTest
	public void rejectsBadAndDuplicateNames(final GameTestHelper helper) {
		Vec3 position = arena(helper, 1200, 6).add(3, 0, 3);
		BotBody bot = spawn(helper.getLevel(), "Taken", position);
		for (String name : List.of("Taken", "TAKEN", "", "has space", "seventeen_letters")) {
			try {
				bodies(helper).spawn(BotSpawnRequest.of(name, helper.getLevel(), position, 0.0F, 0.0F));
			} catch (BotSpawnException e) {
				continue;
			}

			helper.fail("Accepted the name '" + name + "'");
		}

		bot.despawn(DONE);
		// Gone at once, not a tick later
		helper.assertTrue(!bot.isSpawned() && bot.player().isRemoved() && bodies(helper).get("Taken") == null, "still there after despawning");
		spawn(helper.getLevel(), "Taken", position).despawn(DONE);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void sizeMatchesAPlayer(final GameTestHelper helper) {
		BotBody bot = spawn(helper.getLevel(), "Sized", arena(helper, 1300, 6).add(3, 0, 3));
		helper.startSequence()
			.thenExecuteAfter(3, () -> this.assertSize(helper, bot, 0.6F, 1.8F))
			.thenExecute(() -> bot.controls().setInput(new Input(false, false, false, false, false, true, false)))
			.thenExecuteAfter(4, () -> this.assertSize(helper, bot, 0.6F, 1.5F))
			.thenExecute(() -> bot.controls().releaseAll())
			.thenExecuteAfter(4, () -> this.assertSize(helper, bot, 0.6F, 1.8F))
			.thenExecute(() -> bot.despawn(DONE))
			.thenSucceed();
	}

	private void assertSize(final GameTestHelper helper, final BotBody bot, final float width, final float height) {
		helper.assertValueEqual(bot.player().getBbWidth(), width, "width");
		helper.assertValueEqual(bot.player().getBbHeight(), height, "height");
	}

	/** Against the well-known numbers. The exact comparison with a real client is {@link PhysicsParityTest}. */
	@GameTest(maxTicks = 200)
	public void speedsAndJumpHeight(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1400, 40);
		BotBody walker = spawn(helper.getLevel(), "Walker", corner.add(1, 0, 5));
		BotBody sprinter = spawn(helper.getLevel(), "Sprinter", corner.add(1, 0, 10));
		BotBody sneaker = spawn(helper.getLevel(), "Sneaker", corner.add(1, 0, 15));
		BotBody jumper = spawn(helper.getLevel(), "Jumper", corner.add(1, 0, 20));
		walker.controls().setInput(FORWARD);
		sprinter.controls().setInput(FORWARD_SPRINT);
		sneaker.controls().setInput(FORWARD_SNEAK);
		double[] top = {0.0};
		double[] from = new double[3];
		helper.startSequence()
			.thenExecuteAfter(20, () -> {
				from[0] = walker.player().getX();
				from[1] = sprinter.player().getX();
				from[2] = sneaker.player().getX();
				jumper.controls().setInput(JUMP);
			})
			.thenExecuteFor(20, () -> top[0] = Math.max(top[0], jumper.player().getY() - corner.y))
			.thenExecute(() -> {
				double[] speeds = {walker.player().getX() - from[0], sprinter.player().getX() - from[1], sneaker.player().getX() - from[2]};
				System.out.printf(Locale.ROOT, "[speeds] walk %.3f, sprint %.3f, sneak %.3f blocks/s, jump %.4f blocks%n", speeds[0], speeds[1], speeds[2], top[0]);
				bodies(helper).get("Walker").despawn(DONE);
				sprinter.despawn(DONE);
				sneaker.despawn(DONE);
				jumper.despawn(DONE);
				near(helper, speeds[0], 4.317, 0.01, "walking speed");
				near(helper, speeds[1], 5.612, 0.01, "sprinting speed");
				near(helper, speeds[2], 1.295, 0.01, "sneaking speed");
				near(helper, top[0], 1.2522, 0.0001, "jump height");
			})
			.thenSucceed();
	}

	private static void near(final GameTestHelper helper, final double actual, final double expected, final double tolerance, final String what) {
		helper.assertTrue(Math.abs(actual - expected) <= tolerance, what + " is " + actual + ", expected " + expected);
	}

	@GameTest(maxTicks = 200)
	public void survivesTeleportsAndDimensions(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerLevel nether = level.getServer().getLevel(Level.NETHER);
		BotBody bot = spawn(level, "Traveller", arena(helper, 1500, 6).add(3, 0, 3));
		Vec3 far = arena(helper, 5000, 30).add(3, 0, 3);
		helper.startSequence()
			.thenExecuteAfter(3, () -> bot.player().teleportTo(far.x, far.y, far.z))
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(bot.player().position().distanceTo(far) < 0.01, "did not arrive: " + bot.player().position());
				bot.controls().setInput(FORWARD);
			})
			.thenExecuteAfter(40, () -> {
				helper.assertTrue(bot.player().getX() > far.x + 7.0, "cannot walk after a teleport");
				bot.player().teleportTo(nether, 0.5, 200.0, 0.5, java.util.Set.of(), 0.0F, 0.0F, true);
			})
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(bot.player().level() == nether && nether.players().contains(bot.player()), "not in the Nether");
				helper.assertTrue(bot.player().getY() < 199.0, "not moving in the Nether");
				helper.assertTrue(bot.isSpawned() && bodies(helper).get("Traveller") == bot, "lost while changing dimension");
				bot.despawn(DONE);
			})
			.thenSucceed();
	}

	/** The common kind in sulfur springs: quiet for a while, then it launches whoever stands on it. */
	@GameTest(maxTicks = 300)
	public void geyserLaunchesBots(final GameTestHelper helper) {
		Vec3 corner = CombatGameTest.arena(helper, 6850, 12);
		BlockPos magma = BlockPos.containing(corner.add(6.0, 0.0, 6.0));
		BlockPos sulfur = magma.above();
		CombatGameTest.fill(helper, magma.offset(-3, 0, -3), magma.offset(3, 3, 3), Blocks.STONE);
		CombatGameTest.fill(helper, sulfur.offset(0, 1, 0), sulfur.offset(0, 2, 0), Blocks.WATER);
		helper.getLevel().setBlockAndUpdate(magma, Blocks.MAGMA_BLOCK.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(sulfur, Blocks.POTENT_SULFUR.defaultBlockState());
		// Decides about its state when something changes around it
		helper.getLevel().setBlockAndUpdate(sulfur.above(), Blocks.STONE.defaultBlockState());
		helper.getLevel().setBlockAndUpdate(sulfur.above(), Blocks.WATER.defaultBlockState());
		double surface = corner.y + 4.0;
		ApexBot on = CombatGameTest.spawn(helper, "GeyserBot", corner.add(6.5, 4.0, 6.5), "sword", "easy");
		ApexBot beside = CombatGameTest.spawn(helper, "BesideGeyser", corner.add(8.5, 4.0, 6.5), "sword", "easy");
		double[] highest = {0.0, 0.0};
		helper.onEachTick(() -> {
			highest[0] = Math.max(highest[0], on.body().player().getY() - surface);
			highest[1] = Math.max(highest[1], beside.body().player().getY() - surface);
		});
		helper.startSequence()
			.thenExecuteAfter(40, () -> {
				helper.assertTrue(helper.getLevel().getBlockState(sulfur).getValue(PotentSulfurBlock.STATE) == PotentSulfurState.DORMANT, "state " + helper.getLevel().getBlockState(sulfur));
				helper.assertTrue(highest[0] < 0.1, "launched by a quiet geyser: " + highest[0]);
				PotentSulfurBlockEntity geyser = (PotentSulfurBlockEntity)helper.getLevel().getBlockEntity(sulfur);
				// The bot needs a second push for its own velocity, but whatever is next to it does not
				ItemEntity item = new ItemEntity(helper.getLevel(), corner.x + 6.5, surface - 0.5, corner.z + 6.5, new ItemStack(Items.STICK));
				item.setDeltaMovement(Vec3.ZERO);
				helper.getLevel().addFreshEntity(item);
				PotentSulfurBlockEntity.LAUNCH_ENTITY_TICKER.tick(helper.getLevel(), sulfur, helper.getLevel().getBlockState(sulfur), geyser);
				helper.assertTrue(Math.abs(item.getDeltaMovement().y - 0.2) < 1.0E-6, "the item was pushed by " + item.getDeltaMovement());
				item.discard();
				geyser.waitingCountdown = 1;			})
			.thenExecuteAfter(100, () -> {
				CombatGameTest.log("geyser with two blocks of water: %.1f blocks high, beside it %.1f", highest[0], highest[1]);
				helper.assertTrue(highest[0] > 5.0 && highest[0] < 20.0, "launched " + highest[0] + " blocks high");
				helper.assertTrue(highest[1] < 0.1, "launched beside it: " + highest[1]);
				CombatGameTest.remove(on, beside);
			})
			.thenSucceed();
	}
	/** Not pass/fail on speed, since that depends on the computer: it prints what a tick costs. */
	@GameTest(maxTicks = 1200)
	public void manyBotsFighting(final GameTestHelper helper) {
		int count = Integer.parseInt(System.getenv().getOrDefault("APEXBOT_BOTS", "200"));
		int size = 48;
		Vec3 corner = arena(helper, 8000, size);
		Random random = new Random(1);
		List<BotBody> bots = new ArrayList<>();
		long spawnStart = System.nanoTime();
		for (int i = 0; i < count; i++) {
			bots.add(spawn(helper.getLevel(), "Fighter" + i, corner.add(1 + random.nextDouble() * (size - 2), 0, 1 + random.nextDouble() * (size - 2))));
		}

		double spawnMs = (System.nanoTime() - spawnStart) / 1.0E6;
		Vec3 middle = corner.add(size / 2.0, 0, size / 2.0);
		long[] ticks = {0L, 0L, 0L};
		MinecraftServer server = helper.getLevel().getServer();
		helper.startSequence()
			.thenIdle(100)
			.thenExecuteFor(200, () -> {
				for (int i = 0; i < count; i++) {
					ServerPlayer self = bots.get(i).player();
					ServerPlayer target = bots.get(i ^ 1).player();
					self.setHealth(20.0F);
					boolean outside = self.position().distanceTo(middle) > size / 2.0 - 4;
					bots.get(i).controls().lookAt(outside ? middle : target.getEyePosition());
					bots.get(i).controls().setInput(new Input(true, false, i % 4 == 0, i % 4 == 1, i % 3 == 0, false, true));
					if (self.distanceTo(target) < 3.0 && self.getAttackStrengthScale(0.0F) >= 1.0F) {
						self.attack(target);
						ticks[2]++;
					}
				}

				ticks[0] += server.getTickTimesNanos()[(server.getTickCount() - 1 + 100) % 100];
				ticks[1]++;
			})
			.thenExecute(() -> {
				System.out.printf(
					Locale.ROOT, "[load] %d bots: %.2f ms per tick, %d hits, spawning took %.1f ms%n", count, ticks[0] / 1.0E6 / ticks[1], ticks[2], spawnMs
				);
				long alive = bots.stream().filter(BotBody::isSpawned).count();
				bots.forEach(bot -> bot.despawn(DONE));
				helper.assertValueEqual(alive, (long)count, "bots still there at the end");
			})
			.thenSucceed();
	}
}
