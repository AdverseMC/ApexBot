package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.count;
import static dev.apexbot.test.CrystalGameTest.damage;
import static dev.apexbot.test.CrystalGameTest.ground;
import static dev.apexbot.test.CrystalGameTest.keepTotems;
import static dev.apexbot.test.CrystalGameTest.open;
import static dev.apexbot.test.CrystalGameTest.tank;

import dev.apexbot.ai.ApexBot;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** TNT minecart mode, with the script's own kit. */
public final class MinecartGameTest {
	private static final String KIT = "tnt_minecart";

	static void clear(final ApexBot bot, final Item item) {
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (items(bot).getItem(slot).is(item)) {
				items(bot).setItem(slot, ItemStack.EMPTY);
			}
		}
	}

	@GameTest(maxTicks = 100)
	public void keepsItsHotbarInOrder(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 2000, 20);
		ApexBot bot = spawn(helper, "CartKeeper", corner.add(10.5, 0, 10.5), KIT, "medium");
		helper.assertValueEqual(bot.mode().id(), "tnt_minecart", "mode after getting the kit");
		helper.startSequence()
			.thenExecuteAfter(25, () -> {
				List<Item> expected = List.of(
					Items.NETHERITE_SWORD, Items.RAIL, Items.NETHERITE_AXE, Items.GOLDEN_APPLE, Items.TNT_MINECART, Items.ENDER_PEARL, Items.SHIELD,
					Items.FLINT_AND_STEEL, Items.BOW
				);
				for (int slot = 0; slot < 9; slot++) {
					helper.assertTrue(items(bot).getItem(slot).is(expected.get(slot)), "slot " + slot + " holds " + items(bot).getItem(slot));
				}

				helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING), "no totem");
				remove(bot);
			})
			.thenSucceed();
	}

	/** On this difficulty, only the bow is used. */
	@GameTest(maxTicks = 600)
	public void shootsMinecartsWithTheBow(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 2100, 30);
		ApexBot target = tank(helper, "BowTarget", corner.add(20.5, 0, 15.5));
		ApexBot bot = spawn(helper, "BowCarter", corner.add(13.5, 0, 15.5), KIT, "medium");
		run(helper, "apexbot start BowCarter BowTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(damage(target).crystals >= 2, damage(target).crystals + " explosions: " + bot.describe().getString()))
			.thenExecute(() -> {
				helper.assertTrue(damage(target).byCrystals > 10.0F, "only did " + damage(target).byCrystals);
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 1500)
	public void shootsMinecartsWithTheCrossbow(final GameTestHelper helper) {
		Vec3 corner = open(helper, 85000);
		ApexBot target = tank(helper, "XbowTarget", corner.add(20.5, 0, 15.5));
		ApexBot bot = spawn(helper, "XbowCarter", corner.add(13.5, 0, 15.5), KIT, "hard");
		clear(bot, Items.BOW);
		// Settings and world outlast a run of the tests, and this one ends with it off
		run(helper, "apexbot gamerule xbow true XbowCarter");
		run(helper, "apexbot start XbowCarter XbowTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(damage(target).crystals >= 2, damage(target).crystals + " explosions: " + bot.describe().getString()))
			.thenExecute(() -> {
				helper.assertTrue(damage(target).byCrystals > 10.0F, "only did " + damage(target).byCrystals);
				run(helper, "apexbot gamerule xbow false XbowCarter");
			})
			// One may still be on its way, or lie next to a fire and blow up much later
			.thenExecuteAfter(120, () -> {
				helper.getLevel().getEntitiesOfClass(MinecartTNT.class, target.body().player().getBoundingBox().inflate(16.0)).forEach(MinecartTNT::discard);
				damage(target).crystals = 0;
			})
			.thenExecuteAfter(150, () -> {
				helper.assertValueEqual(damage(target).crystals, 0, "explosions without a bow and with the gamerule off");
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 500)
	public void minecartsSpareTeammates(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 2300, 24);
		ApexBot target = tank(helper, "CartFoe", corner.add(14.5, 0, 12.5));
		ApexBot friend = tank(helper, "CartFriend", corner.add(15.5, 0, 12.5));
		ApexBot bot = spawn(helper, "CartSparer", corner.add(9.5, 0, 12.5), KIT, "extreme");
		target.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		run(helper, "apexbot team create Carters");
		helper.assertValueEqual(run(helper, "apexbot team add Carters CartSparer CartFriend"), 2, "team add");
		run(helper, "apexbot start CartSparer CartFoe");
		// Walking into someone pushes them, and away from the target the friend would be safe
		boolean[] together = {true};
		helper.onEachTick(() -> {
			if (together[0] && !friend.body().player().position().closerThan(corner.add(15.5, 0, 12.5), 0.2)) {
				friend.body().player().teleportTo(corner.x + 15.5, corner.y, corner.z + 12.5);
			}

			if (together[0] && !target.body().player().position().closerThan(corner.add(14.5, 0, 12.5), 0.2)) {
				target.body().player().teleportTo(corner.x + 14.5, corner.y, corner.z + 12.5);
			}
		});
		helper.startSequence()
			.thenIdle(150)
			.thenExecute(() -> {
				helper.assertValueEqual(damage(target).crystals, 0, "explosions next to a teammate");
				helper.assertTrue(damage(target).hits > 0, "did not use the sword instead");
				run(helper, "apexbot team delete Carters");
				together[0] = false;
			})
			.thenWaitUntil(() -> helper.assertTrue(damage(target).crystals > 0, "no minecarts without a teammate there"))
			.thenExecute(() -> remove(bot, target, friend))
			.thenSucceed();
	}

	private static void leaveOnlyTheBoxes(final ApexBot bot) {
		clear(bot, Items.TNT_MINECART);
		clear(bot, Items.SPLASH_POTION);
	}

	private static boolean isBoxAround(final GameTestHelper helper, final Vec3 corner, final int size) {
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(corner), BlockPos.containing(corner).offset(size, 5, size))) {
			if (helper.getLevel().getBlockState(pos).is(BlockTags.SHULKER_BOXES)) {
				return true;
			}
		}

		return false;
	}

	@GameTest(maxTicks = 800)
	public void restocksFromAShulkerBox(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 2400, 50);
		ApexBot target = tank(helper, "RestockFoe", corner.add(8.5, 0, 25.5));
		ApexBot bot = spawn(helper, "Restocker", corner.add(20.5, 0, 25.5), KIT, "medium");
		leaveOnlyTheBoxes(bot);
		// An empty box is already in the hand it places boxes with
		items(bot).setItem(7, new ItemStack(Items.SHULKER_BOX));
		// It would throw away the empty one
		run(helper, "apexbot gamerule cleanup false Restocker");
		run(helper, "apexbot start Restocker RestockFoe");
		boolean[] placed = {false};
		helper.onEachTick(() -> placed[0] |= isBoxAround(helper, corner, 50));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(placed[0] && !bot.state().id().equals("restocking"), "box placed: " + placed[0] + ", " + bot.describe().getString()))
			.thenExecute(() -> {
				helper.assertTrue(count(bot, Items.TNT_MINECART) >= 8, "minecarts: " + count(bot, Items.TNT_MINECART));
				helper.assertTrue(count(bot, Items.SPLASH_POTION) >= 3, "potions: " + count(bot, Items.SPLASH_POTION));
				helper.assertValueEqual(count(bot, Items.SHULKER_BOX), 3, "boxes in the inventory");
				helper.assertTrue(!isBoxAround(helper, corner, 50), "left a box behind");
				helper.assertTrue(bot.body().player().containerMenu == bot.body().player().inventoryMenu, "box still open");
				remove(bot, target);
			})
			.thenSucceed();
	}

	/** Stopped in the middle of it, the bot still picks up its box, and with the gamerule off it does not start. */
	@GameTest(maxTicks = 600)
	public void neverLeavesItsBoxBehind(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 2500, 40);
		ApexBot target = tank(helper, "PackFoe", corner.add(8.5, 0, 20.5));
		ApexBot bot = spawn(helper, "Packer", corner.add(31.5, 0, 20.5), KIT, "medium");
		leaveOnlyTheBoxes(bot);
		run(helper, "apexbot gamerule pearling false Packer");
		run(helper, "apexbot gamerule restock false Packer");
		run(helper, "apexbot start Packer PackFoe");
		helper.startSequence()
			.thenIdle(15)
			.thenExecute(() -> {
				helper.assertTrue(!bot.state().id().equals("restocking"), "restocks although it must not");
				bot.body().player().teleportTo(corner.x + 31.5, corner.y, corner.z + 20.5);
				run(helper, "apexbot gamerule restock true Packer");
			})
			.thenWaitUntil(() -> helper.assertTrue(isBoxAround(helper, corner, 40), "no box placed: " + bot.describe().getString()))
			.thenExecute(() -> run(helper, "apexbot stop Packer"))
			.thenWaitUntil(() -> helper.assertTrue(count(bot, Items.SHULKER_BOX) == 2 && !isBoxAround(helper, corner, 40), "box still out: " + bot.describe().getString()))
			.thenExecuteAfter(5, () -> {
				helper.assertValueEqual(bot.state().id(), "idle", "state");
				remove(bot, target);
			})
			.thenSucceed();
	}

	/** Against someone who stands still and never dies. Prints how much each difficulty does to them, and to itself. */
	@GameTest(maxTicks = 700)
	public void everyDifficultyUsesMinecarts(final GameTestHelper helper) {
		List<ApexBot> attackers = new ArrayList<>();
		List<ApexBot> tanks = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = open(helper, 80000 + attackers.size() * 500);
			ApexBot tank = tank(helper, "TmTank_" + difficulty, corner.add(22.5, 0, 20.5));
			ApexBot attacker = spawn(helper, "Tm_" + difficulty, corner.add(14.5, 0, 20.5), KIT, difficulty);
			run(helper, "apexbot start " + attacker.name() + " " + tank.name());
			attackers.add(attacker);
			tanks.add(tank);
		}

		helper.startSequence()
			.thenExecuteFor(600, () -> tanks.forEach(tank -> tank.body().player().setHealth(1024.0F)))
			.thenExecute(() -> {
				for (int i = 0; i < attackers.size(); i++) {
					ApexBot bot = attackers.get(i);
					CrystalGameTest.Damage given = damage(tanks.get(i));
					CrystalGameTest.Damage taken = damage(bot);
					log("minecarts %s, 30 s: %d explosions for %.0f, %d sword hits; to itself %d for %.0f, %d totems left. %s", bot.difficulty(),
						given.crystals, given.byCrystals, given.hits, taken.own, taken.byOwn, count(bot, Items.TOTEM_OF_UNDYING), bot.describe().getString().lines().filter(line -> line.startsWith("Minecarts")).findFirst().orElse(""));
				}

				for (int i = 0; i < attackers.size(); i++) {
					helper.assertTrue(attackers.get(i).body().isSpawned(), attackers.get(i).difficulty() + " killed itself");
					helper.assertTrue(damage(tanks.get(i)).crystals >= 2, attackers.get(i).difficulty() + " hardly blew anything up: " + attackers.get(i).describe().getString());
				}

				remove(attackers.toArray(ApexBot[]::new));
				remove(tanks.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** On easy, they take their time. */
	@GameTest(maxTicks = 12000)
	public void minecartFightsEndWithAWinner(final GameTestHelper helper) {
		List<ApexBot> ones = new ArrayList<>();
		List<ApexBot> twos = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = open(helper, 90000 + ones.size() * 500);
			ones.add(spawn(helper, "TmOne_" + difficulty, corner.add(10.5, 0, 20.5), KIT, difficulty));
			twos.add(spawn(helper, "TmTwo_" + difficulty, corner.add(30.5, 0, 20.5), KIT, difficulty));
			keepTotems(ones.getLast(), 2);
			keepTotems(twos.getLast(), 2);
			run(helper, "apexbot start TmOne_" + difficulty + " TmTwo_" + difficulty);
			run(helper, "apexbot start TmTwo_" + difficulty + " TmOne_" + difficulty);
		}

		long start = helper.getLevel().getGameTime();
		boolean[] over = new boolean[ones.size()];
		helper.onEachTick(() -> {
			for (int i = 0; i < over.length; i++) {
				ApexBot one = ones.get(i);
				ApexBot two = twos.get(i);
				if (!over[i] && (!one.body().player().isAlive() || !two.body().player().isAlive())) {
					over[i] = true;
					CrystalGameTest.Damage first = damage(one);
					CrystalGameTest.Damage second = damage(two);
					log("minecart duel on %s: %d ticks, damage by the other's minecarts %.0f and %.0f, own %.0f and %.0f, sword hits %d and %d", one.difficulty(),
						helper.getLevel().getGameTime() - start, first.byCrystals, second.byCrystals, first.byOwn, second.byOwn, first.hits, second.hits);
				}
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (int i = 0; i < over.length; i++) {
					helper.assertTrue(over[i], "still going on: " + ones.get(i).difficulty() + ", " + ones.get(i).describe().getString() + "\n" + twos.get(i).describe().getString());
				}
			})
			.thenExecuteAfter(30, () -> {
				remove(ones.stream().filter(bot -> bot.body().isSpawned()).toArray(ApexBot[]::new));
				remove(twos.stream().filter(bot -> bot.body().isSpawned()).toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}
}
