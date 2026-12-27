package dev.apexbot.test;

import static dev.apexbot.test.ClimbGameTest.target;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.count;
import static dev.apexbot.test.CrystalGameTest.ground;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Logs become planks, as many as there is room for. */
public final class PlanksGameTest {
	/** @param empty how many slots are, besides those with logs. The others are full of something else */
	private record Case(String name, Item log, Item planks, int[] logs, int empty, boolean box, int logsLeft, int planksMade, int emptyLeft) {
	}

	private static final List<Case> CASES = List.of(
		new Case("PlanksRoomy", Items.OAK_LOG, Items.OAK_PLANKS, new int[] {64}, 35, false, 0, 256, 32),
		new Case("PlanksNether", Items.CRIMSON_STEM, Items.CRIMSON_PLANKS, new int[] {16}, 5, false, 0, 64, 5),
		new Case("PlanksFull", Items.OAK_LOG, Items.OAK_PLANKS, new int[] {64}, 0, false, 64, 0, 0),
		// Fit where the logs were
		new Case("PlanksFew", Items.OAK_LOG, Items.OAK_PLANKS, new int[] {10}, 0, false, 0, 40, 0),
		new Case("PlanksTight", Items.OAK_LOG, Items.OAK_PLANKS, new int[] {64, 64, 64}, 3, false, 160, 128, 1),
		new Case("PlanksBox", Items.OAK_LOG, Items.OAK_PLANKS, new int[] {64, 64}, 5, true, 64, 256, 2)
	);

	private static int empty(final ApexBot bot) {
		int count = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			count += items(bot).getItem(slot).isEmpty() ? 1 : 0;
		}

		return count;
	}

	@GameTest(maxTicks = 300)
	public void craftsAsManyPlanksAsFit(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 122000, 24);
		List<ApexBot> bots = new ArrayList<>();
		for (Case one : CASES) {
			ApexBot bot = spawn(helper, one.name, corner.add(3.5 + 3 * bots.size(), 0, 5.5), "", "medium");
			int slot = Inventory.INVENTORY_SIZE;
			for (int count : one.logs) {
				items(bot).setItem(--slot, new ItemStack(one.log, count));
			}

			if (one.box) {
				// The bot wants 32 of them, which take two slots
				ItemStack box = new ItemStack(Items.SHULKER_BOX);
				box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.ENDER_PEARL, 16))));
				items(bot).setItem(--slot, box);
			}

			while (slot > one.empty) {
				items(bot).setItem(--slot, new ItemStack(Items.STICK, 64));
			}

			bots.add(bot);
		}

		ApexBot forbidden = spawn(helper, "PlanksForbidden", corner.add(3.5, 0, 10.5), "", "medium");
		run(helper, "apexbot gamerule crafting false PlanksForbidden");
		items(forbidden).setItem(20, new ItemStack(Items.OAK_LOG, 64));

		helper.startSequence()
			.thenExecuteAfter(120, () -> {
				for (int i = 0; i < CASES.size(); i++) {
					Case one = CASES.get(i);
					ApexBot bot = bots.get(i);
					helper.assertValueEqual(count(bot, one.log), one.logsLeft, one.name + ": logs left");
					helper.assertValueEqual(count(bot, one.planks), one.planksMade, one.name + ": planks");
					helper.assertValueEqual(empty(bot), one.emptyLeft, one.name + ": empty slots");
				}

				helper.assertValueEqual(count(forbidden, Items.OAK_LOG), 64, "logs with the gamerule off");
				// Room again, so it goes on
				ApexBot tight = bots.get(4);
				for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
					if (items(tight).getItem(slot).is(Items.STICK)) {
						items(tight).setItem(slot, ItemStack.EMPTY);
					}
				}
			})
			.thenExecuteAfter(120, () -> {
				helper.assertValueEqual(count(bots.get(4), Items.OAK_LOG), 0, "logs left after making room");
				helper.assertValueEqual(count(bots.get(4), Items.OAK_PLANKS), 768, "planks after making room");
				remove(bots.toArray(ApexBot[]::new));
				remove(forbidden);
			})
			.thenSucceed();
	}

	/** In a fight the bot also throws things away, but never logs or planks. */
	@GameTest(maxTicks = 300)
	public void keepsItsPlanksInAFight(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<Vec3> corners = new ArrayList<>();
		ApexBot enemy = target(helper, "PlanksEnemy", ground(helper, 122400, 20).add(10.5, 0, 10.5));
		for (String kit : List.of("sword", "diamond_smp", "Mace", "CPVP", "tnt_minecart")) {
			Vec3 corner = ground(helper, 122100 + 30 * bots.size(), 20);
			ApexBot bot = spawn(helper, "PlanksFight" + bots.size(), corner.add(10.5, 0, 10.5), kit, "extreme");
			for (Gamerule rule : Gamerule.ofBots()) {
				bot.rules().set(rule, rule == Gamerule.CRAFTING || rule == Gamerule.CLEANUP || rule == Gamerule.BUILDING);
			}

			for (int slot = 26; slot < Inventory.INVENTORY_SIZE; slot++) {
				items(bot).setItem(slot, slot < 28 ? new ItemStack(Items.SPRUCE_LOG, 64) : ItemStack.EMPTY);
			}

			bots.add(bot);
			corners.add(corner);
			run(helper, "apexbot start " + bot.name() + " PlanksEnemy");
		}

		helper.startSequence()
			.thenExecuteAfter(200, () -> {
				for (int i = 0; i < bots.size(); i++) {
					ApexBot bot = bots.get(i);
					int logs = count(bot, Items.SPRUCE_LOG);
					int planks = count(bot, Items.SPRUCE_PLANKS);
					CombatGameTest.log("planks in mode %s: %d logs left, %d planks, %d slots empty", bot.mode().id(), logs, planks, empty(bot));
					// The TNT minecart bot keeps its room for what is in its shulker boxes
					helper.assertTrue(planks >= 128 || count(bot, Items.SHULKER_BOX) > 0 && empty(bot) >= 4, bot.name() + " made only " + planks + " planks");
					helper.assertValueEqual(planks + 4 * logs, 512, bot.name() + ": planks and what the logs are worth");
					helper.assertTrue(empty(bot) >= 1, bot.name() + " has no empty slot left");
					int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(corners.get(i).add(10.0, 0.0, 10.0), 24.0, 20.0, 24.0),
						item -> item.getItem().is(Items.SPRUCE_PLANKS) || item.getItem().is(Items.SPRUCE_LOG)).size();
					helper.assertValueEqual(dropped, 0, bot.name() + ": stacks thrown away");
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(enemy);
			})
			.thenSucceed();
	}
}
