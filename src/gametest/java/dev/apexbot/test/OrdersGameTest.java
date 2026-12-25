package dev.apexbot.test;

import static dev.apexbot.test.ClimbGameTest.cliff;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CrystalGameTest.count;
import static dev.apexbot.test.CrystalGameTest.damage;
import static dev.apexbot.test.CrystalGameTest.ground;

import dev.apexbot.ai.BotState;
import dev.apexbot.ai.ApexBot;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What {@code /bot} tells bots to do. Always with a name: without one, it would be all the bots of the other tests too. */
public final class OrdersGameTest {
	private static final int SIZE = 20;

	private static ServerPlayer player(final ApexBot bot) {
		return bot.body().player();
	}

	private static void order(final GameTestHelper helper, final String command) {
		helper.assertTrue(run(helper, "bot " + command) == 1, "/bot " + command + " did not work");
	}

	private static void put(final GameTestHelper helper, final Vec3 corner, final int x, final int y, final int z, final Block block) {
		helper.getLevel().setBlock(BlockPos.containing(corner).offset(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	private static String at(final Vec3 position) {
		return position.x + " " + position.y + " " + position.z;
	}

	private static boolean isNear(final ApexBot bot, final Vec3 place, final double distance) {
		return player(bot).position().distanceTo(place) < distance;
	}

	private static Entity ride(final GameTestHelper helper, final EntityType<?> type, final Vec3 position) {
		Entity entity = type.create(helper.getLevel(), EntitySpawnReason.COMMAND);
		entity.setPos(position);
		helper.getLevel().addFreshEntity(entity);
		return entity;
	}

	// ---- Keys and looking ----

	@GameTest(maxTicks = 300)
	public void holdsKeysUntilTold(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120000, SIZE);
		ApexBot bot = dummy(helper, "Keys", corner.add(3.5, 0, 10.5), "");
		ServerPlayer player = player(bot);
		double[] speeds = new double[3];
		double[] x = {0.0};
		helper.startSequence()
			.thenExecuteAfter(5, () -> order(helper, "sneak Keys"))
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(player.isCrouching(), "does not sneak");
				helper.assertTrue(bot.state() == BotState.ORDERED, "is " + bot.state());
				order(helper, "move forward Keys");
				x[0] = player.getX();
			})
			.thenExecuteAfter(20, () -> {
				speeds[0] = player.getX() - x[0];
				order(helper, "unsneak Keys");
				x[0] = player.getX();
			})
			.thenExecuteAfter(20, () -> {
				speeds[1] = player.getX() - x[0];
				order(helper, "sprint Keys");
				x[0] = player.getX();
			})
			.thenExecuteAfter(20, () -> {
				speeds[2] = player.getX() - x[0];
				helper.assertTrue(speeds[0] > 0.8 && speeds[1] > 2.0 * speeds[0] && speeds[2] > 1.15 * speeds[1], "went %.2f %.2f %.2f".formatted(speeds[0], speeds[1], speeds[2]));
				order(helper, "unsprint Keys");
				order(helper, "move backward Keys");
				x[0] = player.getX();
			})
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(player.getX() < x[0] - 2.0, "does not go back");
				order(helper, "move stop Keys");
			})
			.thenExecuteAfter(15, () -> x[0] = player.getX())
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(player.getX() == x[0], "does not stand still");
				order(helper, "jump Keys");
			})
			.thenExecuteAfter(3, () -> helper.assertTrue(!player.onGround(), "does not jump"))
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(player.onGround(), "jumps again");
				helper.assertTrue(bot.state() == BotState.IDLE, "is " + bot.state());
				order(helper, "jump continuous Keys");
			})
			.thenExecuteAfter(16, () -> helper.assertTrue(!player.onGround(), "does not jump twice"))
			.thenExecuteAfter(1, () -> order(helper, "stop Keys"))
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(player.onGround() && bot.state() == BotState.IDLE, "does not stop");
				order(helper, "keys Keys left sneak");
			})
			.thenExecuteAfter(10, () -> {
				helper.assertTrue(player.isCrouching() && player.getZ() < corner.z + 10.3, "keys are not held: " + player.position().subtract(corner));
				order(helper, "keys Keys");
			})
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(!player.isCrouching(), "keys are not released");
				remove(bot);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void looksAndTurns(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120100, SIZE);
		ApexBot bot = dummy(helper, "Looker", corner.add(10.5, 0, 10.5), "sword");
		ApexBot other = dummy(helper, "Looked", corner.add(10.5, 0, 15.5), "sword");
		Object[][] looks = {
			{"look north Looker", 180.0F, 0.0F}, {"look east Looker", -90.0F, 0.0F}, {"look south Looker", 0.0F, 0.0F}, {"look west Looker", 90.0F, 0.0F},
			{"look up Looker", 90.0F, -90.0F}, {"look down Looker", 90.0F, 90.0F}, {"look 30 -20 Looker", 30.0F, -20.0F}, {"turn left Looker", -60.0F, -20.0F},
			{"turn right Looker", 30.0F, -20.0F}, {"turn back Looker", -150.0F, -20.0F}, {"turn 10 5 Looker", -140.0F, -15.0F},
			{"look player Looked Looker", 0.0F, 0.0F}, {"look at " + at(corner.add(5.5, 1.62, 10.5)) + " Looker", 90.0F, 0.0F}
		};
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				for (Object[] look : looks) {
					order(helper, (String)look[0]);
					float yaw = Math.abs(((float)look[1] - player(bot).getYRot()) % 360.0F);
					helper.assertTrue(Math.min(yaw, 360.0F - yaw) < 0.1F && Math.abs((float)look[2] - player(bot).getXRot()) < 0.1F, look[0] + ": " + player(bot).getYRot() + " " + player(bot).getXRot());
				}

				helper.assertValueEqual(run(helper, "bot look north Looker Looked"), 2, "bots looking north");
				helper.assertValueEqual(run(helper, "bot look south Nobody"), 0, "result for an unknown bot");
				helper.assertValueEqual(run(helper, "bot follow Looker Looker"), 0, "bots following themselves");
				remove(bot, other);
			})
			.thenSucceed();
	}

	// ---- Hands ----

	@GameTest(maxTicks = 400)
	public void attacks(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120200, SIZE);
		ApexBot bot = dummy(helper, "Hitter", corner.add(8.5, 0, 10.5), "sword");
		ApexBot victim = ClimbGameTest.target(helper, "HitMe", corner.add(10.5, 0, 10.5));
		int[] hits = {0};
		helper.startSequence()
			.thenExecuteAfter(20, () -> {
				order(helper, "look player HitMe Hitter");
				order(helper, "attack Hitter");
			})
			.thenExecuteAfter(30, () -> {
				helper.assertValueEqual(damage(victim).hits, 1, "hits from one click");
				order(helper, "attack interval 20 Hitter");
			})
			.thenExecuteAfter(70, () -> {
				helper.assertValueEqual(damage(victim).hits, 5, "hits after four more");
				order(helper, "attack continuous Hitter");
				hits[0] = damage(victim).hits;
			})
			.thenExecuteAfter(100, () -> {
				int more = damage(victim).hits - hits[0];
				// A sword is ready every 12.5 ticks
				helper.assertTrue(more >= 6 && more <= 8, "hit " + more + " times while holding the button");
				order(helper, "stop Hitter");
				hits[0] = damage(victim).hits;
			})
			.thenExecuteAfter(30, () -> {
				helper.assertTrue(damage(victim).hits <= hits[0] + 1, "does not stop");
				remove(bot, victim);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void usesItsHands(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120300, SIZE);
		ApexBot bot = dummy(helper, "Hands", corner.add(8.5, 0, 10.5), "");
		ServerPlayer player = player(bot);
		items(bot).setItem(0, new ItemStack(Items.IRON_PICKAXE));
		items(bot).setItem(1, new ItemStack(Items.BREAD, 5));
		items(bot).setItem(2, new ItemStack(Items.COBBLESTONE, 20));
		items(bot).setItem(3, new ItemStack(Items.STONE, 20));
		put(helper, corner, 10, 1, 10, Blocks.GLASS);
		BlockPos wall = BlockPos.containing(corner).offset(10, 1, 10);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				order(helper, "hotbar 1 Hands");
				order(helper, "attack continuous Hands");
			})
			.thenExecuteAfter(40, () -> {
				helper.assertTrue(helper.getLevel().getBlockState(wall).isAir(), "did not break the block: " + bot.body().controls().crosshair().getLocation().subtract(corner) + " " + bot.body().controls().crosshair().getType() + " " + player.position().subtract(corner) + " " + bot.describe().getString());
				order(helper, "stop Hands");
				player.getFoodData().setFoodLevel(10);
				order(helper, "hotbar 2 Hands");
				order(helper, "use continuous Hands");
			})
			.thenExecuteAfter(75, () -> {
				helper.assertTrue(player.getFoodData().getFoodLevel() >= 20 && count(bot, Items.BREAD) == 3, "ate up to " + player.getFoodData().getFoodLevel());
				order(helper, "stop Hands");
				order(helper, "hotbar 3 Hands");
				order(helper, "look down Hands");
				order(helper, "look 90 60 Hands");
				order(helper, "use once Hands");
			})
			.thenExecuteAfter(10, () -> {
				helper.assertValueEqual(count(bot, Items.COBBLESTONE), 19, "blocks left after placing one");
				helper.assertValueEqual(bot.body().controls().selectedSlot(), 2, "slot");
				order(helper, "drop Hands");
			})
			.thenExecuteAfter(3, () -> {
				helper.assertValueEqual(count(bot, Items.COBBLESTONE), 18, "blocks left after dropping one");
				order(helper, "drop interval 5 Hands");
			})
			.thenExecuteAfter(12, () -> {
				helper.assertValueEqual(count(bot, Items.COBBLESTONE), 15, "blocks left after dropping three more");
				order(helper, "drop once Hands");
				order(helper, "dropStack Hands");
			})
			.thenExecuteAfter(3, () -> {
				helper.assertValueEqual(count(bot, Items.COBBLESTONE), 0, "blocks left after dropping the stack");
				order(helper, "hotbar 4 Hands");
				order(helper, "swapHands Hands");
			})
			.thenExecuteAfter(4, () -> {
				helper.assertTrue(player.getOffhandItem().is(Items.STONE) && player.getMainHandItem().isEmpty(), "did not swap hands");
				remove(bot);
				helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(10.0)).forEach(Entity::discard);
			})
			.thenSucceed();
	}

	// ---- Going ----

	@GameTest(maxTicks = 600)
	public void goesAroundAWallAndUpALadder(final GameTestHelper helper) {
		Vec3 corner = cliff(helper, 120400, 4, true);
		for (int z = 1; z < 15; z++) {
			for (int y = 0; y < 3; y++) {
				put(helper, corner, 5, y, z, Blocks.STONE);
			}
		}

		ApexBot bot = dummy(helper, "Goer", corner.add(2.5, 0, 5.5), "sword");
		run(helper, "apexbot gamerule pathfinding true Goer");
		Vec3 up = corner.add(15.5, 4, 4.5);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				order(helper, "go " + at(up) + " Goer");
				helper.assertTrue(bot.state() == BotState.TRAVELLING, "is " + bot.state());
			})
			.thenWaitUntil(() -> helper.assertTrue(isNear(bot, up, 0.5) && !bot.orders().isTravelling(), "is at " + player(bot).position().subtract(corner)))
			.thenExecute(() -> order(helper, "go " + at(corner.add(2.5, 0, 5.5)) + " Goer"))
			.thenWaitUntil(() -> helper.assertTrue(isNear(bot, corner.add(2.5, 0, 5.5), 0.5) && !bot.orders().isTravelling(), "is at " + player(bot).position().subtract(corner)))
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(isNear(bot, corner.add(2.5, 0, 5.5), 0.6), "does not stay there");
				remove(bot);
			})
			.thenSucceed();
	}

	/** Over single blocks, with nothing below, and onto the last one. */
	@GameTest(maxTicks = 500)
	public void jumpsToGetThere(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120500, SIZE);
		BlockPos start = BlockPos.containing(corner);
		BlockPos.betweenClosed(start.offset(1, -7, 1), start.offset(SIZE - 1, 0, SIZE - 1)).forEach(pos -> helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
		for (int x : new int[] {2, 5, 9, 13, 16}) {
			put(helper, corner, x, -1, 10, Blocks.STONE);
		}

		ApexBot bot = dummy(helper, "Jumper", corner.add(2.5, 0, 10.5), "sword");
		run(helper, "apexbot gamerule pathfinding true Jumper");
		Vec3 end = corner.add(16.5, 0, 10.5);
		helper.startSequence()
			.thenExecuteAfter(5, () -> order(helper, "go " + at(end) + " Jumper"))
			.thenWaitUntil(() -> helper.assertTrue(isNear(bot, end, 0.5) && !bot.orders().isTravelling(), "is at " + player(bot).position().subtract(corner)))
			.thenExecuteAfter(20, () -> {
				helper.assertTrue(isNear(bot, end, 0.9) && player(bot).onGround(), "fell down");
				remove(bot);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 900)
	public void givesUpWhereThereIsNoWay(final GameTestHelper helper) {
		Vec3 corner = cliff(helper, 120600, 4, false);
		ApexBot bot = dummy(helper, "NoWay", corner.add(2.5, 0, 5.5), "sword");
		run(helper, "apexbot gamerule pathfinding true NoWay");
		helper.startSequence()
			.thenExecuteAfter(5, () -> order(helper, "go " + at(corner.add(15.5, 4, 5.5)) + " NoWay"))
			.thenExecuteAfter(300, () -> helper.assertTrue(bot.orders().isTravelling(), "gave up too early"))
			.thenWaitUntil(() -> helper.assertTrue(!bot.orders().isTravelling(), "still trying"))
			.thenExecute(() -> remove(bot))
			.thenSucceed();
	}

	// ---- Following ----

	@GameTest(maxTicks = 700)
	public void followsSomeone(final GameTestHelper helper) {
		Vec3 corner = cliff(helper, 120700, 4, true);
		ApexBot leader = dummy(helper, "Leader", corner.add(16.5, 4, 16.5), "sword");
		ApexBot bot = dummy(helper, "Follower", corner.add(2.5, 0, 3.5), "sword");
		run(helper, "apexbot gamerule pathfinding true Follower");
		run(helper, "apexbot gamerule pathfinding true Leader");
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				order(helper, "follow Leader Follower");
				helper.assertTrue(bot.state() == BotState.FOLLOWING, "is " + bot.state());
			})
			.thenWaitUntil(() -> helper.assertTrue(isNear(bot, player(leader).position(), 2.6), "is at " + player(bot).position().subtract(corner)))
			.thenExecute(() -> {
				run(helper, "bot sneak Follower");
				run(helper, "bot go " + at(corner.add(3.5, 0, 3.5)) + " Leader");
			})
			.thenExecuteAfter(40, () -> run(helper, "bot unsneak Follower"))
			.thenWaitUntil(() -> helper.assertTrue(
				!leader.orders().isTravelling() && player(bot).getY() < corner.y + 0.5 && isNear(bot, player(leader).position(), 4.0), "is at " + player(bot).position().subtract(corner)
			))
			.thenExecuteAfter(30, () -> {
				float distance = player(bot).distanceTo(player(leader));
				helper.assertTrue(distance > 1.0F && distance < 4.1F, "is " + distance + " blocks away");
				order(helper, "stop Follower");
				order(helper, "go " + at(corner.add(3.5, 0, 16.5)) + " Leader");
			})
			.thenExecuteAfter(60, () -> {
				helper.assertTrue(player(bot).distanceTo(player(leader)) > 6.0F, "still follows");
				remove(bot, leader);
			})
			.thenSucceed();
	}

	/** Whoever hits a bodyguard is dealt with first. */
	@GameTest(maxTicks = 900)
	public void fightsBeforeItFollows(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120800, SIZE);
		ApexBot leader = dummy(helper, "Boss", corner.add(3.5, 0, 3.5), "sword");
		ApexBot enemy = dummy(helper, "Intruder", corner.add(16.5, 0, 16.5), "");
		ApexBot bot = CombatGameTest.spawn(helper, "Guard", corner.add(5.5, 0, 3.5), "sword", "medium");
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				order(helper, "follow Boss Guard");
				run(helper, "apexbot start Guard Intruder");
				helper.assertTrue(bot.isFighting(), "does not fight");
			})
			.thenWaitUntil(() -> helper.assertTrue(player(enemy).isDeadOrDying(), "enemy has " + player(enemy).getHealth()))
			.thenWaitUntil(() -> helper.assertTrue(bot.state() == BotState.FOLLOWING && isNear(bot, player(leader).position(), 4.0), "is " + bot.state()))
			.thenExecute(() -> remove(bot, leader, enemy))
			.thenSucceed();
	}

	// ---- Riding ----

	@GameTest(maxTicks = 300)
	public void rides(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 120900, SIZE);
		ApexBot sailor = dummy(helper, "Sailor", corner.add(4.5, 0, 3.5), "sword");
		ApexBot rider = dummy(helper, "Rider", corner.add(4.5, 0, 14.5), "sword");
		run(helper, "apexbot gamerule pathfinding true Rider");
		Entity[] mounts = new Entity[2];
		helper.startSequence()
			.thenExecuteAfter(15, () -> {
				helper.assertValueEqual(run(helper, "bot mount Sailor"), 0, "bots riding nothing");
				mounts[0] = ride(helper, EntityTypes.OAK_BOAT, corner.add(6.0, 0, 3.5));
				mounts[1] = ride(helper, EntityTypes.HORSE, corner.add(6.0, 0, 14.5));
				AbstractHorse horse = (AbstractHorse)mounts[1];
				horse.setTamed(true);
				horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			})
			.thenExecuteAfter(2, () -> {
				order(helper, "mount Sailor");
				order(helper, "mount Rider");
				helper.assertTrue(player(sailor).getVehicle() == mounts[0] && player(rider).getVehicle() == mounts[1], "not riding");
				order(helper, "look east Rider");
				order(helper, "move forward Rider");
			})
			.thenExecuteAfter(30, () -> {
				helper.assertTrue(player(sailor).getVehicle() == mounts[0], "fell off the boat");
				helper.assertTrue(mounts[1].getX() > corner.x + 8.0 && player(rider).distanceTo(mounts[1]) < 2.0F, "horse is at " + mounts[1].position().subtract(corner));
				order(helper, "dismount Sailor");
				helper.assertTrue(player(sailor).getVehicle() == null, "still in the boat");
				order(helper, "go " + at(corner.add(4.5, 0, 10.5)) + " Rider");
			})
			.thenWaitUntil(() -> helper.assertTrue(isNear(rider, corner.add(4.5, 0, 10.5), 0.6), "is at " + player(rider).position().subtract(corner)))
			.thenExecute(() -> {
				helper.assertTrue(player(rider).getVehicle() == null, "still on the horse");
				mounts[0].discard();
				mounts[1].discard();
				remove(sailor, rider);
			})
			.thenSucceed();
	}
}
