package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;

import dev.apexbot.ai.ApexBot;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Crystal mode, with the script's own kit. */
public final class CrystalGameTest {
	private static final int Z = 7000;
	private static final int FLOOR = 100;
	private static final int HEIGHT = 7;
	/** Where the ground of the test world is. */
	private static final int GROUND = 3;

	/** Damage somebody took from explosions and swords. */
	static final class Damage {
		/** Or minecarts. */
		int crystals;
		float byCrystals;
		int anchors;
		float byAnchors;
		int own;
		float byOwn;
		int hits;
	}

	private static final Map<UUID, Damage> DAMAGE = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			Damage damage = DAMAGE.computeIfAbsent(entity.getUUID(), id -> new Damage());
			if (source.is(DamageTypes.BAD_RESPAWN_POINT)) {
				damage.anchors++;
				damage.byAnchors += taken;
			} else if (source.is(DamageTypeTags.IS_EXPLOSION) && source.getEntity() == entity) {
				damage.own++;
				damage.byOwn += taken;
			} else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
				damage.crystals++;
				damage.byCrystals += taken;
			} else if (source.is(DamageTypes.PLAYER_ATTACK)) {
				damage.hits++;
			}
		});
	}

	static Damage damage(final ApexBot victim) {
		return DAMAGE.computeIfAbsent(victim.body().uuid(), id -> new Damage());
	}

	/** Thick enough to leave craters in, and closed, because pearls would carry the bots over any wall. No higher than what they jump down. */
	static Vec3 ground(final GameTestHelper helper, final int x, final int size) {
		for (BlockPos pos : BlockPos.betweenClosed(x, FLOOR - 6, Z, x + size, FLOOR + HEIGHT, Z + size)) {
			boolean edge = pos.getX() == x || pos.getX() == x + size || pos.getZ() == Z || pos.getZ() == Z + size;
			Block block = pos.getY() == FLOOR - 6 || pos.getY() == FLOOR + HEIGHT || edge ? Blocks.BARRIER : pos.getY() <= FLOOR ? Blocks.STONE : Blocks.AIR;
			helper.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		clean(helper, new AABB(x, FLOOR - 6, Z, x + size, FLOOR + HEIGHT, Z + size));
		return new Vec3(x, FLOOR + 1, Z);
	}

	/** After many runs in the same place, craters get deeper than in any single fight. */
	private static final int DEEPEST = 40;

	/** The world itself, because pearls get bots out of any arena in the long run. Fills up the craters of the last run. */
	static Vec3 open(final GameTestHelper helper, final int x) {
		for (BlockPos pos : BlockPos.betweenClosed(x - 10, GROUND - DEEPEST, Z - 10, x + 50, GROUND + 5, Z + 50)) {
			Block block = pos.getY() <= GROUND ? Blocks.STONE : Blocks.AIR;
			if (!helper.getLevel().getBlockState(pos).is(block)) {
				helper.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}

		clean(helper, new AABB(x - 10, GROUND - DEEPEST, Z - 10, x + 50, GROUND + 5, Z + 50));
		return new Vec3(x, GROUND + 1, Z);
	}

	/** The world is kept between runs, with a minecart in the air that has yet to explode if need be. It loads after its chunk does. Shots of this run stay. */
	private static void clean(final GameTestHelper helper, final AABB arena) {
		int[] ticks = {0};
		helper.onEachTick(() -> {
			if (ticks[0]++ < 10) {
				helper.getLevel().getEntitiesOfClass(Entity.class, arena, entity -> !(entity instanceof Player) && !(entity instanceof Projectile shot && shot.getOwner() != null)).forEach(Entity::discard);
			}
		});
	}

	static ApexBot tank(final GameTestHelper helper, final String name, final Vec3 position) {
		ApexBot tank = dummy(helper, name, position, "CPVP");
		makeTough(tank);
		return tank;
	}

	private static void makeTough(final ApexBot bot) {
		ServerPlayer player = bot.body().player();
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		player.setHealth(1024.0F);
	}

	static int count(final ApexBot bot, final Item item) {
		return items(bot).countItem(item);
	}

	/** Besides the one in the offhand. */
	static void keepTotems(final ApexBot bot, final int limit) {
		int kept = 0;
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			if (items(bot).getItem(slot).is(Items.TOTEM_OF_UNDYING) && ++kept > limit) {
				items(bot).setItem(slot, ItemStack.EMPTY);
			}
		}
	}

	@GameTest(maxTicks = 100)
	public void keepsItsHotbarAndTotems(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 1000, 20);
		ApexBot bot = spawn(helper, "CrystalKeeper", corner.add(10.5, 0, 10.5), "CPVP", "medium");
		helper.assertValueEqual(bot.mode().id(), "cpvp", "mode after getting the kit");
		helper.startSequence()
			.thenExecuteAfter(25, () -> {
				List<Item> expected = List.of(
					Items.NETHERITE_SWORD, Items.RESPAWN_ANCHOR, Items.NETHERITE_AXE, Items.GOLDEN_APPLE, Items.GLOWSTONE, Items.ENDER_PEARL, Items.SHIELD,
					Items.OBSIDIAN, Items.END_CRYSTAL
				);
				for (int slot = 0; slot < 9; slot++) {
					helper.assertTrue(items(bot).getItem(slot).is(expected.get(slot)), "slot " + slot + " holds " + items(bot).getItem(slot));
				}

				bot.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
				helper.assertTrue(bot.body().player().isAlive(), "the totem did not save it");
			})
			.thenExecuteAfter(3, () -> {
				helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).isEmpty(), "needs time to react");
				helper.assertTrue(items(bot).getItem(6).is(Items.TOTEM_OF_UNDYING), "no spare totem on the hotbar");
			})
			.thenExecuteAfter(12, () -> {
				helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING), "no new totem");
				remove(bot);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void blowsUpItsTarget(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 1100, 30);
		ApexBot target = tank(helper, "CrystalTarget", corner.add(20.5, 0, 15.5));
		ApexBot bot = spawn(helper, "Crystaller", corner.add(13.5, 0, 15.5), "CPVP", "hard");
		run(helper, "apexbot start Crystaller CrystalTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(damage(target).crystals >= 3 && damage(target).anchors >= 1, "only " + damage(target).crystals + " crystals and " + damage(target).anchors + " anchors"))
			.thenExecute(() -> {
				helper.assertTrue(damage(target).byCrystals > 10.0F, "crystals only did " + damage(target).byCrystals);
				helper.assertTrue(run(helper, "apexbot debug Crystaller") == 1, "debug");
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void sparesItsTeammates(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 1200, 24);
		ApexBot target = tank(helper, "SpareTarget", corner.add(14.5, 0, 12.5));
		ApexBot friend = tank(helper, "SpareFriend", corner.add(15.5, 0, 12.5));
		ApexBot bot = spawn(helper, "Sparer", corner.add(9.5, 0, 12.5), "CPVP", "extreme");
		target.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		run(helper, "apexbot team create Crystals");
		helper.assertValueEqual(run(helper, "apexbot team add Crystals Sparer SpareFriend"), 2, "team add");
		run(helper, "apexbot start Sparer SpareTarget");
		helper.startSequence()
			.thenIdle(120)
			.thenExecute(() -> {
				helper.assertValueEqual(damage(friend).crystals + damage(friend).anchors, 0, "explosions that hit a teammate");
				helper.assertTrue(damage(target).hits > 0, "did not use the sword instead");
				run(helper, "apexbot team delete Crystals");
			})
			.thenWaitUntil(() -> helper.assertTrue(damage(target).crystals > 0, "no crystals without a teammate there"))
			.thenExecute(() -> remove(bot, target, friend))
			.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void shootsSlowFallingArrows(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 1300, 40);
		ApexBot target = tank(helper, "SlowTarget", corner.add(20.5, 0, 20.5));
		ApexBot bot = spawn(helper, "SlowShooter", corner.add(9.5, 0, 20.5), "CPVP", "medium");
		// The one in the kit is loaded already
		int crossbow = items(bot).findSlotMatchingItem(items(bot).getNonEquipmentItems().stream().filter(stack -> stack.is(Items.CROSSBOW)).findFirst().orElse(ItemStack.EMPTY));
		items(bot).setItem(crossbow, new ItemStack(Items.CROSSBOW));
		run(helper, "apexbot start SlowShooter SlowTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(target.body().player().hasEffect(MobEffects.SLOW_FALLING), "no slow falling"))
			.thenExecuteAfter(25, () -> {
				helper.assertTrue(items(bot).getItem(2).is(Items.NETHERITE_AXE), "axe not back in its slot");
				helper.assertTrue(count(bot, Items.TIPPED_ARROW) == 63, "arrows left: " + count(bot, Items.TIPPED_ARROW));
				remove(bot, target);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void pearlsOutOfACrater(final GameTestHelper helper) {
		Vec3 corner = open(helper, 70000);
		BlockPos middle = BlockPos.containing(corner.add(10.5, 0, 20.5));
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-1, -6, -1), middle.offset(1, -1, 1))) {
			helper.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		ApexBot target = tank(helper, "PitTarget", corner.add(26.5, 0, 20.5));
		ApexBot bot = spawn(helper, "PitBot", corner.add(10.5, -6, 20.5), "CPVP", "easy");
		run(helper, "apexbot start PitBot PitTarget");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().getY() > GROUND, "still in there: " + bot.describe().getString()))
			.thenExecute(() -> remove(bot, target))
			.thenSucceed();
	}

	/** Against someone who stands still and never dies. Prints how much each difficulty does to them, and to itself. */
	@GameTest(maxTicks = 700)
	public void everyDifficultyDoesDamage(final GameTestHelper helper) {
		List<ApexBot> attackers = new ArrayList<>();
		List<ApexBot> tanks = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = open(helper, 50000 + attackers.size() * 500);
			ApexBot tank = tank(helper, "CpTank_" + difficulty, corner.add(22.5, 0, 20.5));
			ApexBot attacker = spawn(helper, "Cp_" + difficulty, corner.add(14.5, 0, 20.5), "CPVP", difficulty);
			run(helper, "apexbot start " + attacker.name() + " " + tank.name());
			attackers.add(attacker);
			tanks.add(tank);
		}

		helper.startSequence()
			.thenExecuteFor(600, () -> tanks.forEach(tank -> tank.body().player().setHealth(1024.0F)))
			.thenExecute(() -> {
				for (int i = 0; i < attackers.size(); i++) {
					ApexBot bot = attackers.get(i);
					Damage given = damage(tanks.get(i));
					Damage taken = damage(bot);
					log("crystals %s, 30 s: %d crystals for %.0f, %d anchors for %.0f, %d sword hits; to itself %d crystals for %.0f, %d anchors for %.0f, %d totems left", bot.difficulty(),
						given.crystals, given.byCrystals, given.anchors, given.byAnchors, given.hits, taken.own, taken.byOwn, taken.anchors, taken.byAnchors, count(bot, Items.TOTEM_OF_UNDYING));
				}

				for (int i = 0; i < attackers.size(); i++) {
					helper.assertTrue(attackers.get(i).body().isSpawned(), attackers.get(i).difficulty() + " killed itself");
					helper.assertTrue(damage(tanks.get(i)).crystals + damage(tanks.get(i)).anchors >= 3, attackers.get(i).difficulty() + " hardly blew anything up: " + attackers.get(i).describe().getString());
				}

				remove(attackers.toArray(ApexBot[]::new));
				remove(tanks.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 6000)
	public void crystalFightsEndWithAWinner(final GameTestHelper helper) {
		List<ApexBot> ones = new ArrayList<>();
		List<ApexBot> twos = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = open(helper, 60000 + ones.size() * 500);
			ones.add(spawn(helper, "CpOne_" + difficulty, corner.add(20.5, 0, 30.5), "CPVP", difficulty));
			twos.add(spawn(helper, "CpTwo_" + difficulty, corner.add(40.5, 0, 30.5), "CPVP", difficulty));
			// The full kit has 29, which takes minutes
			keepTotems(ones.getLast(), 4);
			keepTotems(twos.getLast(), 4);

			run(helper, "apexbot start CpOne_" + difficulty + " CpTwo_" + difficulty);
			run(helper, "apexbot start CpTwo_" + difficulty + " CpOne_" + difficulty);
		}

		long start = helper.getLevel().getGameTime();
		boolean[] over = new boolean[ones.size()];
		helper.onEachTick(() -> {
			for (int i = 0; i < over.length; i++) {
				ApexBot one = ones.get(i);
				ApexBot two = twos.get(i);
				if (!over[i] && (!one.body().player().isAlive() || !two.body().player().isAlive())) {
					over[i] = true;
					Damage first = damage(one);
					Damage second = damage(two);
					log("crystal duel on %s: %d ticks, damage by the other's crystals %.0f and %.0f, own crystals %.0f and %.0f, anchors %.0f and %.0f, sword hits %d and %d", one.difficulty(),
						helper.getLevel().getGameTime() - start, first.byCrystals, second.byCrystals, first.byOwn, second.byOwn, first.byAnchors, second.byAnchors, first.hits, second.hits);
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
