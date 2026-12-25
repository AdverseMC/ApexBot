package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.count;
import static dev.apexbot.test.CrystalGameTest.damage;
import static dev.apexbot.test.CrystalGameTest.ground;
import static dev.apexbot.test.CrystalGameTest.tank;
import static dev.apexbot.test.MinecartGameTest.clear;

import dev.apexbot.ai.ApexBot;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Ladders, pillars, bridges, and what bots throw away. */
public final class ClimbGameTest {
	private static final int SIZE = 20;
	private static final int MIDDLE = 10;
	private static final List<String> KITS = List.of("sword", "diamond_smp", "Mace", "CPVP", "tnt_minecart");

	private static void fill(final GameTestHelper helper, final Vec3 corner, final int x1, final int y1, final int z1, final int x2, final int y2, final int z2, final BlockState state) {
		BlockPos from = BlockPos.containing(corner);
		BlockPos.betweenClosed(from.offset(x1, y1, z1), from.offset(x2, y2, z2)).forEach(pos -> helper.getLevel().setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
	}

	/** The far part of the arena is that much higher, out of something no explosion harms. */
	static Vec3 cliff(final GameTestHelper helper, final int x, final int height, final boolean ladder) {
		Vec3 corner = ground(helper, x, SIZE);
		fill(helper, corner, 0, 6, 0, SIZE, height + 4, SIZE, Blocks.BARRIER.defaultBlockState());
		fill(helper, corner, 1, 0, 1, SIZE - 1, height + 3, SIZE - 1, Blocks.AIR.defaultBlockState());
		fill(helper, corner, MIDDLE, 0, 1, SIZE - 1, height - 1, SIZE - 1, Blocks.BEDROCK.defaultBlockState());
		if (ladder) {
			fill(helper, corner, MIDDLE - 1, 0, MIDDLE, MIDDLE - 1, height - 1, MIDDLE, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
		}

		return corner;
	}

	/** Too deep to jump into, from one wall to the other. */
	private static Vec3 chasm(final GameTestHelper helper, final int x, final int width) {
		Vec3 corner = ground(helper, x, SIZE);
		fill(helper, corner, 7, -6, 1, 6 + width, -1, SIZE - 1, Blocks.AIR.defaultBlockState());
		return corner;
	}

	static ApexBot target(final GameTestHelper helper, final String name, final Vec3 position) {
		ApexBot target = tank(helper, name, position);
		target.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		return target;
	}

	static ApexBot attacker(final GameTestHelper helper, final String name, final Vec3 position, final String kit, final ApexBot target) {
		ApexBot bot = spawn(helper, name, position, kit, "medium");
		CombatGameTest.keepMode(helper, bot);
		run(helper, "apexbot gamerule pearling false " + name);
		run(helper, "apexbot gamerule building true " + name);
		run(helper, "apexbot gamerule cleanup true " + name);
		run(helper, "apexbot start " + name + " " + target.name());
		return bot;
	}

	private static void give(final ApexBot bot, final int slot, final Item item, final int count) {
		items(bot).setItem(slot, new ItemStack(item, count));
	}

	@GameTest(maxTicks = 900)
	public void climbsLaddersInEveryMode(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		boolean[] up = new boolean[2 * KITS.size()];
		for (int i = 0; i < up.length; i++) {
			String kit = KITS.get(i / 2);
			boolean climbsUp = i % 2 == 0;
			Vec3 corner = cliff(helper, 4000 + 30 * i, 10, true);
			Vec3 low = corner.add(3.5, 0, 5.5);
			Vec3 high = corner.add(16.5, 10, 13.5);
			targets.add(target(helper, "LadderT" + i, climbsUp ? high : low));
			bots.add(attacker(helper, "Ladder" + i, climbsUp ? low : high, kit, targets.get(i)));
			// Neither flying nor falling
			clear(bots.get(i), Items.ELYTRA);
			clear(bots.get(i), Items.WIND_CHARGE);
		}

		long start = helper.getLevel().getGameTime();
		helper.onEachTick(() -> {
			for (int i = 0; i < up.length; i++) {
				if (!up[i] && Math.abs(bots.get(i).body().player().getY() - targets.get(i).body().player().getY()) < 0.1 && bots.get(i).body().player().onGround()) {
					up[i] = true;
					log("ladder %s in mode %s: %d ticks", i % 2 == 0 ? "up" : "down", bots.get(i).mode().id(), helper.getLevel().getGameTime() - start);
				}
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (int i = 0; i < up.length; i++) {
					helper.assertTrue(up[i], bots.get(i).describe().getString());
				}
			})
			.thenExecute(() -> {
				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 900)
	public void buildsAPillarInEveryMode(final GameTestHelper helper) {
		this.buildsInEveryMode(helper, true);
	}

	@GameTest(maxTicks = 900)
	public void bridgesAGapInEveryMode(final GameTestHelper helper) {
		this.buildsInEveryMode(helper, false);
	}

	private void buildsInEveryMode(final GameTestHelper helper, final boolean pillar) {
		String name = pillar ? "Pillar" : "Bridge";
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		boolean[] across = new boolean[KITS.size()];
		for (int i = 0; i < across.length; i++) {
			int x = (pillar ? 4400 : 4600) + 30 * i;
			Vec3 corner = pillar ? cliff(helper, x, 4, false) : chasm(helper, x, 7);
			targets.add(target(helper, name + "T" + i, corner.add(pillar ? 11.5 : 16.5, pillar ? 4 : 0, 12.5)));
			ApexBot bot = attacker(helper, name + i, corner.add(3.5, 0, 8.5), KITS.get(i), targets.get(i));
			bots.add(bot);
			clear(bot, Items.ELYTRA);
			clear(bot, Items.WIND_CHARGE);
			give(bot, 30, Items.COBBLESTONE, 5);
			give(bot, 31, Items.STONE, 20);
		}

		long start = helper.getLevel().getGameTime();
		helper.onEachTick(() -> {
			for (int i = 0; i < across.length; i++) {
				Vec3 way = targets.get(i).body().player().position().subtract(bots.get(i).body().player().position());
				if (!across[i] && Math.abs(way.y) < 0.1 && way.horizontalDistance() < 4.5) {
					across[i] = true;
					log("%s in mode %s: %d ticks, %d blocks left", name, bots.get(i).mode().id(), helper.getLevel().getGameTime() - start,
						count(bots.get(i), Items.COBBLESTONE) + count(bots.get(i), Items.STONE));
				}
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (int i = 0; i < across.length; i++) {
					helper.assertTrue(across[i], bots.get(i).describe().getString());
				}
			})
			.thenExecuteAfter(15, () -> {
				for (ApexBot bot : bots) {
					ItemStack last = items(bot).getItem(8);
					// An explosion may have sent it back to the start
					boolean building = bot.state().id().equals("climbing");
					helper.assertTrue(building || !last.is(Items.STONE) && !last.is(Items.COBBLESTONE), "still has blocks in its hotbar: " + bot.describe().getString());
				}

				helper.assertTrue(items(bots.get(1)).getItem(8).is(Items.WATER_BUCKET), "the water bucket is not back in its slot");
				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void buildsOnlyIfAllowed(final GameTestHelper helper) {
		Vec3 corner = chasm(helper, 4800, 5);
		ApexBot target = target(helper, "NoBuildT", corner.add(15.5, 0, 10.5));
		ApexBot bot = attacker(helper, "NoBuild", corner.add(3.5, 0, 10.5), "sword", target);
		run(helper, "apexbot gamerule cleanup false NoBuild");
		run(helper, "apexbot gamerule building false NoBuild");
		give(bot, 30, Items.STONE, 32);
		helper.startSequence()
			.thenIdle(120)
			.thenExecute(() -> {
				helper.assertValueEqual(count(bot, Items.STONE), 32, "blocks left with the gamerule off");
				helper.assertTrue(bot.body().player().getY() > corner.y - 0.1, "fell down");
				run(helper, "apexbot gamerule building true NoBuild");
			})
			.thenWaitUntil(() -> helper.assertTrue(damage(target).hits > 0, bot.describe().getString()))
			.thenExecute(() -> {
				run(helper, "apexbot gamerule cleanup true NoBuild");
				remove(bot, target);
			})
			.thenSucceed();
	}

	/** Only in a fight. The enemy is far away, and nothing else is allowed, so the kits stay as they are. */
	@GameTest(maxTicks = 400)
	public void throwsAwayJunk(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<List<ItemStack>> before = new ArrayList<>();
		List<Item> junk = List.of(Items.STICK, Items.ROTTEN_FLESH, Items.SAND, Items.COBBLESTONE);
		for (int i = 0; i < KITS.size(); i++) {
			Vec3 corner = ground(helper, 4900 + 30 * i, SIZE);
			ApexBot bot = spawn(helper, "Junk" + i, corner.add(10.5, 0, 10.5), KITS.get(i), "medium");
			run(helper, "apexbot gamerule all false Junk" + i);
			bots.add(bot);
		}

		ApexBot idler = dummy(helper, "JunkKeeper", ground(helper, 121100, SIZE).add(10.5, 0, 10.5), "");
		run(helper, "apexbot gamerule cleanup true JunkKeeper");
		give(idler, 3, Items.STICK, 16);
		ApexBot enemy = target(helper, "JunkEnemy", ground(helper, 121200, SIZE).add(10.5, 0, 10.5));
		bots.forEach(bot -> run(helper, "apexbot start " + bot.name() + " JunkEnemy"));

		helper.startSequence()
			// Until they have sorted their hotbars
			.thenExecuteAfter(40, () -> bots.forEach(bot -> {
				List<ItemStack> kit = new ArrayList<>();
				for (int slot = 0; slot <= Inventory.SLOT_OFFHAND; slot++) {
					kit.add(items(bot).getItem(slot).copy());
				}

				before.add(kit);
				for (Item item : junk) {
					int free = items(bot).getFreeSlot();
					if (free >= 0) {
						give(bot, free, item, 16);
					}
				}
			}))
			.thenExecuteAfter(20, () -> {
				helper.assertValueEqual(count(bots.getFirst(), Items.STICK), 16, "sticks with the gamerule off");
				bots.forEach(bot -> run(helper, "apexbot gamerule cleanup true " + bot.name()));
			})
			.thenExecuteAfter(100, () -> {
				for (int i = 0; i < bots.size(); i++) {
					for (Item item : junk) {
						helper.assertValueEqual(count(bots.get(i), item), 0, item + " in mode " + bots.get(i).mode().id());
					}

					for (int slot = 0; slot <= Inventory.SLOT_OFFHAND; slot++) {
						helper.assertTrue(ItemStack.matches(before.get(i).get(slot), items(bots.get(i)).getItem(slot)),
							bots.get(i).mode().id() + " had " + before.get(i).get(slot) + " in slot " + slot + ", now " + items(bots.get(i)).getItem(slot));
					}
				}

				helper.assertTrue(items(idler).getItem(3).is(Items.STICK), "tidied up without a fight");
				// Two stacks of blocks are worth keeping if it may build
				ApexBot builder = bots.getFirst();
				run(helper, "apexbot gamerule building true " + builder.name());
				for (int slot = 20; slot < 24; slot++) {
					give(builder, slot, Items.STONE, 64);
				}
			})
			.thenExecuteAfter(60, () -> {
				helper.assertValueEqual(count(bots.getFirst(), Items.STONE), 128, "building blocks kept");
				remove(bots.toArray(ApexBot[]::new));
				remove(idler, enemy);
			})
			.thenSucceed();
	}
}
