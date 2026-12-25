package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;

import dev.apexbot.ai.BotState;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Mace mode, with the script's own kit. */
public final class MaceGameTest {
	private static final int CHEST = 38;

	/** Damage of every smash attack, by attacker. */
	private static final Map<UUID, List<Float>> SMASHES = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (source.is(DamageTypes.MACE_SMASH) && source.getEntity() != null && !blocked) {
				SMASHES.computeIfAbsent(source.getEntity().getUUID(), id -> new ArrayList<>()).add(dealt);
			}
		});
	}

	private static List<Float> smashes(final ApexBot bot) {
		return SMASHES.getOrDefault(bot.body().uuid(), List.of());
	}

	/** Someone who stands there and survives everything. */
	private static ApexBot tank(final GameTestHelper helper, final String name, final Vec3 position) {
		ApexBot tank = dummy(helper, name, position, "sword");
		tank.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		tank.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		tank.body().player().getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		tank.body().player().setHealth(1024.0F);
		return tank;
	}

	private static double height(final ApexBot bot, final Vec3 corner) {
		return bot.body().player().getY() - corner.y;
	}

	@GameTest(maxTicks = 400)
	public void divesOntoItsTarget(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 4000, 60);
		ApexBot target = tank(helper, "DiveTarget", corner.add(40.5, 0, 30.5));
		ApexBot bot = spawn(helper, "MaceDiver", corner.add(12.5, 0, 30.5), "mace", "medium");
		helper.assertValueEqual(bot.mode().id(), "mace", "mode after getting the kit");
		bot.rules().set(Gamerule.POTION_USE, false);
		run(helper, "apexbot start MaceDiver DiveTarget");
		double[] highest = {0.0};
		boolean[] glided = {false};
		helper.onEachTick(() -> {
			highest[0] = Math.max(highest[0], height(bot, corner));
			glided[0] |= bot.body().player().isFallFlying();
		});
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(!smashes(bot).isEmpty(), "no smash attack, is at " + bot.body().player().position()))
			// Otherwise it bounces on the target forever
			.thenExecute(() -> run(helper, "apexbot stop MaceDiver"))
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().onGround(), "still in the air"))
			.thenExecuteAfter(2, () -> {
				ServerPlayer player = bot.body().player();
				log("mace dive: %.1f blocks high, smashes %s, %.1f health left", highest[0], smashes(bot), player.getHealth());
				helper.assertTrue(glided[0] && highest[0] > 18.0, "did not fly");
				helper.assertTrue(smashes(bot).getFirst() > 40.0F, "too weak");
				helper.assertTrue(items(bot).getItem(CHEST).is(Items.NETHERITE_CHESTPLATE), "chestplate not back on");
				helper.assertTrue(player.getHealth() > 10.0F, "hurt itself");
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void jumpsWithAWindCharge(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 4100, 40);
		ApexBot target = tank(helper, "JumpTarget", corner.add(20.5, 0, 20.5));
		ApexBot bot = spawn(helper, "MaceJumper", corner.add(16.5, 0, 20.5), "mace", "medium");
		bot.rules().set(Gamerule.POTION_USE, false);
		run(helper, "apexbot start MaceJumper JumpTarget");
		boolean[] glided = {false};
		double[] highest = {0.0};
		helper.onEachTick(() -> {
			if (smashes(bot).isEmpty()) {
				glided[0] |= bot.body().player().isFallFlying();
				highest[0] = Math.max(highest[0], height(bot, corner));
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(!smashes(bot).isEmpty(), "no smash attack, is at " + bot.body().player().position()))
			.thenExecute(() -> {
				log("mace jump: %.1f blocks high, smashes %s", highest[0], smashes(bot));
				helper.assertTrue(highest[0] > 9.0, "only jumped " + highest[0] + " blocks high");
				helper.assertTrue(!glided[0], "used the elytra up close");
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 600)
	public void smashesThroughAShield(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 4200, 60);
		ApexBot target = tank(helper, "SlamTarget", corner.add(40.5, 0, 30.5));
		ApexBot bot = spawn(helper, "MaceSlammer", corner.add(20.5, 0, 30.5), "mace", "extreme");
		bot.rules().set(Gamerule.POTION_USE, false);
		items(target).setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.SHIELD));
		run(helper, "apexbot start MaceSlammer SlamTarget");
		boolean[] airborneAxe = {false};
		helper.onEachTick(() -> {
			if (target.body().isSpawned() && smashes(bot).isEmpty()) {
				target.body().controls().lookAt(bot.body().player().getEyePosition());
				target.body().controls().holdUse(true);
				airborneAxe[0] |= !bot.body().player().onGround() && items(bot).getSelectedItem().is(Items.NETHERITE_AXE);
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(!smashes(bot).isEmpty(), "no smash attack"))
			.thenExecute(() -> {
				log("stun slam: smashes %s", smashes(bot));
				helper.assertTrue(airborneAxe[0], "no axe before the mace");
				helper.assertTrue(target.body().player().getCooldowns().isOnCooldown(items(target).getItem(Inventory.SLOT_OFFHAND)), "shield not disabled");
				remove(bot, target);
			})
			.thenSucceed();
	}

	/** Badly hurt among enemies: up with a wind charge, and away with a pearl. */
	@GameTest(maxTicks = 200)
	public void getsAwayWhenBadlyHurt(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 6400, 100);
		ApexBot bot = spawn(helper, "MaceEscaper", corner.add(50.5, 0, 50.5), "mace", "extreme");
		bot.rules().set(Gamerule.POTION_USE, false);
		List<ApexBot> enemies = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			enemies.add(tank(helper, "EscapeEnemy" + i, corner.add(50.5 + (i % 2 == 0 ? 3 : 0), 0, 50.5 + (i - 1.5) * 1.5)));
		}

		Vec3 start = bot.body().player().position();
		double[] highest = {0.0};
		helper.onEachTick(() -> highest[0] = Math.max(highest[0], height(bot, corner)));
		helper.startSequence()
			// Everything has to be on the hotbar
			.thenExecuteAfter(25, () -> {
				bot.body().player().setHealth(3.5F);
				run(helper, "apexbot start MaceEscaper @a[name=EscapeEnemy0] EscapeEnemy1 EscapeEnemy2 EscapeEnemy3");
			})
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().position().subtract(start).horizontalDistance() > 18.0, "still at " + bot.body().player().position()))
			.thenExecute(() -> {
				double away = bot.body().player().position().subtract(start).horizontalDistance();
				log("mace escape: %.1f blocks high, %.1f away, %.1f health left", highest[0], away, bot.body().player().getHealth());
				helper.assertTrue(smashes(bot).isEmpty() && highest[0] > 5.0, "no wind charge");
				helper.assertTrue(items(bot).getItem(5).is(Items.ENDER_PEARL) && items(bot).getItem(5).getCount() == 15, "pearls left: " + items(bot).getItem(5));
				remove(bot);
				remove(enemies.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** With items given one by one instead of a kit, in plain armor. */
	@GameTest(maxTicks = 400)
	public void windBurstLaunchesItInArmor(final GameTestHelper helper) {
		double[] expected = {7.0, 14.0, 21.0};
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		double[] highest = new double[3];
		for (int i = 0; i < 3; i++) {
			Vec3 corner = arena(helper, 4900 + i * 30, 20);
			ApexBot target = tank(helper, "BurstTarget" + i, corner.add(12.5, 0, 10.5));
			ApexBot bot = dummy(helper, "MaceBurster" + i, corner.add(8.5, 0, 10.5), "sword");
			Inventory items = items(bot);
			items.clearContent();
			ItemStack mace = new ItemStack(Items.MACE);
			mace.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.WIND_BURST), i + 1);
			items.setItem(0, mace);
			items.setItem(1, new ItemStack(Items.WIND_CHARGE, 64));
			items.setItem(36, new ItemStack(Items.NETHERITE_BOOTS));
			items.setItem(37, new ItemStack(Items.NETHERITE_LEGGINGS));
			items.setItem(CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
			items.setItem(39, new ItemStack(Items.NETHERITE_HELMET));
			run(helper, "apexbot combat_mode mace " + bot.name());
			run(helper, "apexbot start " + bot.name() + " " + target.name());
			bots.add(bot);
			targets.add(target);
		}

		helper.onEachTick(() -> {
			for (int i = 0; i < 3; i++) {
				if (!smashes(bots.get(i)).isEmpty()) {
					highest[i] = Math.max(highest[i], bots.get(i).body().player().getY() - targets.get(i).body().player().getY());
				}
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (int i = 0; i < 3; i++) {
					helper.assertTrue(highest[i] > expected[i], "wind burst " + (i + 1) + ": only " + highest[i] + " blocks up, smashes " + smashes(bots.get(i)));
				}
			})
			.thenExecute(() -> {
				log("wind burst in armor: %.1f, %.1f and %.1f blocks up", highest[0], highest[1], highest[2]);
				bots.forEach(bot -> remove(bot));
				targets.forEach(target -> remove(target));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void alwaysHoldsATotem(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 4300, 20);
		ApexBot bot = spawn(helper, "MaceTotemKeeper", corner.add(10.5, 0, 10.5), "mace", "medium");
		helper.startSequence()
			.thenExecuteAfter(25, () -> {
				helper.assertTrue(items(bot).getItem(1).is(Items.MACE), "mace not in slot 2");
				helper.assertTrue(items(bot).getItem(4).is(Items.WIND_CHARGE), "wind charges not in slot 5");
				helper.assertTrue(items(bot).getItem(6).is(Items.SHIELD), "shield not in slot 7");
				helper.assertTrue(items(bot).getItem(7).is(Items.FIREWORK_ROCKET), "fireworks not in slot 8");
				bot.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().genericKill(), 1.0F);
				bot.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
				helper.assertTrue(bot.body().player().isAlive(), "the totem did not save it");
				helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).isEmpty(), "totem not used up");
			})
			.thenExecuteAfter(15, () -> {
				helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING), "no new totem");
				remove(bot);
			})
			.thenSucceed();
	}

	/** Stopping a fight must not drop anybody out of the sky. */
	@GameTest(maxTicks = 500)
	public void landsSafelyWhenStoppedInTheAir(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 4400, 90);
		ApexBot target = tank(helper, "StopTarget", corner.add(40.5, 0, 45.5));
		ApexBot bot = spawn(helper, "MaceStopper", corner.add(20.5, 0, 45.5), "mace", "medium");
		bot.rules().set(Gamerule.POTION_USE, false);
		run(helper, "apexbot start MaceStopper StopTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().isFallFlying() && height(bot, corner) > 15.0, "not high up"))
			.thenExecute(() -> run(helper, "apexbot stop MaceStopper"))
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().onGround(), "still in the air"))
			.thenExecuteAfter(15, () -> {
				helper.assertTrue(bot.body().player().getHealth() > 14.0F, "landed with " + bot.body().player().getHealth() + " health");
				helper.assertTrue(items(bot).getItem(CHEST).is(Items.NETHERITE_CHESTPLATE), "chestplate not back on");
				helper.assertTrue(bot.state() == BotState.IDLE, "is " + bot.state());
				remove(bot, target);
			})
			.thenSucceed();
	}

	/** Against someone who fights back, and never dies. Prints how often each difficulty hits. */
	@GameTest(maxTicks = 900)
	public void everyDifficultyLandsSmashes(final GameTestHelper helper) {
		List<ApexBot> attackers = new ArrayList<>();
		List<ApexBot> tanks = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = arena(helper, 4500 + attackers.size() * 100, 80);
			ApexBot tank = spawn(helper, "Tank_" + difficulty, corner.add(45.5, 0, 40.5), "sword", "medium");
			tank.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
			ApexBot attacker = spawn(helper, "Mace_" + difficulty, corner.add(30.5, 0, 40.5), "mace", difficulty);
			run(helper, "apexbot start " + attacker.name() + " " + tank.name());
			run(helper, "apexbot start " + tank.name() + " " + attacker.name());
			attackers.add(attacker);
			tanks.add(tank);
		}

		int[] takeOffs = new int[attackers.size()];
		boolean[] up = new boolean[attackers.size()];
		helper.startSequence()
			.thenExecuteFor(800, () -> {
				for (int i = 0; i < attackers.size(); i++) {
					tanks.get(i).body().player().setHealth(1024.0F);
					attackers.get(i).body().player().setHealth(20.0F);
					boolean high = height(attackers.get(i), CORNER) > 4.0;
					takeOffs[i] += high && !up[i] ? 1 : 0;
					up[i] = high;
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < attackers.size(); i++) {
					ApexBot bot = attackers.get(i);
					log("mace %s: %d smashes from %d times in the air in 40 s, average damage %.0f", bot.difficulty(), smashes(bot).size(), takeOffs[i],
						smashes(bot).stream().mapToDouble(Float::doubleValue).average().orElse(0.0));
				}

				for (ApexBot bot : attackers) {
					helper.assertTrue(!smashes(bot).isEmpty(), bot.difficulty() + " never landed a smash attack");
				}

				remove(attackers.toArray(ApexBot[]::new));
				remove(tanks.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	private static final Vec3 CORNER = new Vec3(0.0, 101.0, 0.0);

	@GameTest(maxTicks = 6000)
	public void maceFightsEndWithAWinner(final GameTestHelper helper) {
		List<ApexBot> ones = new ArrayList<>();
		List<ApexBot> twos = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			// On the ground itself: from a floating arena some would fall, survive, and never get back to each other
			int x = 40000 + ones.size() * 1000;
			int ground = helper.getLevel().getChunk(new BlockPos(x + 80, 0, 6090)).getHeight(Heightmap.Types.MOTION_BLOCKING, x + 80, 6090) + 1;
			Vec3 corner = new Vec3(x, ground, 6000.0);
			ones.add(spawn(helper, "One_" + difficulty, corner.add(80.5, 0, 90.5), "mace", difficulty));
			twos.add(spawn(helper, "Two_" + difficulty, corner.add(100.5, 0, 90.5), "mace", difficulty));
			run(helper, "apexbot start One_" + difficulty + " Two_" + difficulty);
			run(helper, "apexbot start Two_" + difficulty + " One_" + difficulty);
		}

		long start = helper.getLevel().getGameTime();
		boolean[] over = new boolean[ones.size()];
		helper.onEachTick(() -> {
			for (int i = 0; i < over.length; i++) {
				ApexBot one = ones.get(i);
				ApexBot two = twos.get(i);
				if (!over[i] && (!one.body().player().isAlive() || !two.body().player().isAlive())) {
					over[i] = true;
					log("mace duel on %s: %d ticks, %d and %d smashes", one.difficulty(), helper.getLevel().getGameTime() - start, smashes(one).size(), smashes(two).size());
				}
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (boolean done : over) {
					helper.assertTrue(done, "some fights are still going on");
				}
			})
			// Some are far up, and glide down from there for a while
			.thenIdle(30)
			.thenWaitUntil(() -> {
				for (int i = 0; i < over.length; i++) {
					ApexBot winner = ones.get(i).body().isSpawned() ? ones.get(i) : twos.get(i);
					helper.assertTrue(winner.body().isSpawned(), "nobody survived on " + winner.difficulty());
					helper.assertTrue(!winner.isFighting() && winner.body().player().onGround(), "the winner is still " + winner.state());
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < over.length; i++) {
					ApexBot winner = ones.get(i).body().isSpawned() ? ones.get(i) : twos.get(i);
					log("winner on %s: %.1f health", winner.difficulty(), winner.body().player().getHealth());
					remove(winner);
				}
			})
			.thenSucceed();
	}
}