package dev.apexbot.test;

import com.mojang.authlib.properties.Property;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.BotState;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.config.Gamerule;
import dev.apexbot.kit.Kit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Puts bots into situations and checks that they fight their way out as they should. Everything is set up with the commands. */
public final class CombatGameTest {
	private static final Component DONE = Component.literal("Test finished");
	private static final int Z = 6000;
	private static final int FLOOR = 100;

	private static final Set<String> NAMES = new HashSet<>();

	/** What each attacker did, by UUID. */
	private static final Map<UUID, Hits> HITS = new HashMap<>();

	private static final class Hits {
		private int count;
		private int crits;
	}

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer attacker && source.getDirectEntity() == attacker) {
				Hits hits = HITS.computeIfAbsent(attacker.getUUID(), id -> new Hits());
				hits.count++;
				// A diamond sword with Sharpness V does 7 + 3, a critical hit 7 * 1.5 + 3. Strength II adds 6 to the 7
				boolean strong = attacker.hasEffect(MobEffects.STRENGTH);
				hits.crits += dealt > (strong ? 20.0F : 12.0F) ? 1 : 0;
			}
		});
	}

	// ---- Setting up ----

	static ApexBots mod(final GameTestHelper helper) {
		return ApexBots.of(helper.getLevel().getServer());
	}

	static Vec3 arena(final GameTestHelper helper, final int x, final int size) {
		fill(helper, new BlockPos(x, FLOOR, Z), new BlockPos(x + size, FLOOR, Z + size), Blocks.STONE);
		return new Vec3(x, FLOOR + 1, Z);
	}

	/** So that nobody is knocked off. */
	static Vec3 walledArena(final GameTestHelper helper, final int x, final int size) {
		fill(helper, new BlockPos(x, FLOOR + 1, Z), new BlockPos(x + size, FLOOR + 3, Z + size), Blocks.STONE);
		fill(helper, new BlockPos(x + 1, FLOOR + 1, Z + 1), new BlockPos(x + size - 1, FLOOR + 3, Z + size - 1), Blocks.AIR);
		return arena(helper, x, size);
	}

	static void fill(final GameTestHelper helper, final BlockPos from, final BlockPos to, final Block block) {
		for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
			helper.getLevel().setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	private static int count(final GameTestHelper helper, final Vec3 corner, final int size, final Block block) {
		int count = 0;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(corner), BlockPos.containing(corner).offset(size, 4, size))) {
			count += helper.getLevel().getBlockState(pos).is(block) ? 1 : 0;
		}

		return count;
	}

	static int run(final GameTestHelper helper, final String command) {
		MinecraftServer server = helper.getLevel().getServer();
		int[] outcome = {0};
		CommandSourceStack source = server.createCommandSourceStack().withLevel(helper.getLevel()).withCallback((success, result) -> outcome[0] = result);
		server.getCommands().performPrefixedCommand(source, command);
		return outcome[0];
	}

	static ApexBot spawn(final GameTestHelper helper, final String name, final Vec3 position, final String kit, final String difficulty) {
		// The first bot of that name in this run, so one that exists is left over from a run that failed
		BotBody old = NAMES.add(name) ? mod(helper).bodies().get(name) : null;
		if (old != null) {
			old.despawn(DONE);
		}

		try {
			mod(helper).bodies().spawn(BotSpawnRequest.of(name, helper.getLevel(), position, -90.0F, 0.0F));
		} catch (BotSpawnException e) {
			throw new AssertionError(e);
		}

		ApexBot bot = mod(helper).manager().get(name);
		SavingGameTest.installKits();
		if (!kit.isEmpty()) {
			helper.assertValueEqual(run(helper, "kit give " + kit + " " + name), 1, "players given the kit");
		}

		helper.assertValueEqual(run(helper, "apexbot difficulty " + difficulty + " " + name), 1, "bots with a new difficulty");
		return bot;
	}

	/** Someone to hit who just stands there. */
	static ApexBot dummy(final GameTestHelper helper, final String name, final Vec3 position, final String kit) {
		ApexBot bot = spawn(helper, name, position, kit, "medium");
		for (Gamerule rule : Gamerule.ofBots()) {
			bot.rules().set(rule, false);
		}

		return bot;
	}

	/** Whatever happens to its items. */
	static void keepMode(final GameTestHelper helper, final ApexBot bot) {
		helper.assertValueEqual(run(helper, "apexbot combat_mode " + bot.mode().id() + " " + bot.name()), 1, "bots that keep their mode");
	}

	static void remove(final ApexBot... bots) {
		for (ApexBot bot : bots) {
			bot.body().despawn(DONE);
		}
	}

	static Inventory items(final ApexBot bot) {
		return bot.body().player().getInventory();
	}

	private static Hits hits(final ApexBot bot) {
		return HITS.getOrDefault(bot.body().uuid(), new Hits());
	}

	static void log(final String format, final Object... values) {
		System.out.printf(Locale.ROOT, "[combat] " + format + "%n", values);
	}

	// ---- Fighting ----

	@GameTest(maxTicks = 2400)
	public void aSwordFightEndsWithAWinner(final GameTestHelper helper) {
		Vec3 corner = walledArena(helper, 1000, 24);
		ApexBot one = spawn(helper, "DuelOne", corner.add(4.5, 0, 12.5), "sword", "hard");
		ApexBot two = spawn(helper, "DuelTwo", corner.add(20.5, 0, 12.5), "sword", "hard");
		helper.assertValueEqual(run(helper, "apexbot start DuelOne DuelTwo"), 1, "bots started");
		helper.assertValueEqual(run(helper, "apexbot start DuelTwo DuelOne"), 1, "bots started");
		long start = helper.getLevel().getGameTime();
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(!one.body().player().isAlive() || !two.body().player().isAlive(), "both still alive"))
			.thenExecute(() -> log("sword duel: %d ticks, hits %d and %d", helper.getLevel().getGameTime() - start, hits(one).count, hits(two).count))
			.thenExecuteAfter(30, () -> {
				ApexBot winner = one.body().isSpawned() ? one : two;
				helper.assertTrue(winner.body().isSpawned(), "nobody won");
				helper.assertTrue(!winner.isFighting() && winner.state() == BotState.IDLE, "the winner is still " + winner.state());
				helper.assertTrue(winner.body().player().getY() > FLOOR, "the winner fell off");
				remove(winner);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 500)
	public void hitsAndCritsOnEveryDifficulty(final GameTestHelper helper) {
		List<ApexBot> attackers = new ArrayList<>();
		List<ApexBot> dummies = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = walledArena(helper, 1100 + attackers.size() * 40, 24);
			ApexBot dummy = dummy(helper, "Dummy_" + difficulty, corner.add(16.5, 0, 12.5), "sword");
			ApexBot attacker = spawn(helper, "Hitter_" + difficulty, corner.add(8.5, 0, 12.5), "diamond_smp", difficulty);
			run(helper, "apexbot start " + attacker.name() + " " + dummy.name());
			attackers.add(attacker);
			dummies.add(dummy);
		}

		helper.startSequence()
			.thenExecuteFor(400, () -> dummies.forEach(dummy -> dummy.body().player().setHealth(20.0F)))
			.thenExecute(() -> {
				for (ApexBot attacker : attackers) {
					log("%s: %d hits, %d of them critical, in 20 s", attacker.difficulty(), hits(attacker).count, hits(attacker).crits);
				}

				for (ApexBot attacker : attackers) {
					// Easy bots hit slowly, and miss
					int enough = attacker.difficulty().equals("easy") ? 5 : 10;
					helper.assertTrue(hits(attacker).count >= enough, attacker.difficulty() + " hit only " + hits(attacker).count + " times");
					// On easy only one hit in ten is meant to be critical, so there may be none
					helper.assertTrue(hits(attacker).crits >= 1 || attacker.difficulty().equals("easy"), attacker.difficulty() + " never landed a critical hit");
				}

				remove(attackers.toArray(ApexBot[]::new));
				remove(dummies.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** One critical hit after the other, against someone who stands there, backs off, or fights back. A sword takes 12 ticks to charge, and so does a jump. */
	@GameTest(maxTicks = 500)
	public void chainsCriticalHits(final GameTestHelper helper) {
		String[] levels = {"medium", "hard", "extreme"};
		String[] targets = {"stands", "backs off", "fights"};
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> enemies = new ArrayList<>();
		for (int i = 0; i < levels.length * targets.length; i++) {
			int kind = i % targets.length;
			Vec3 corner = walledArena(helper, 9100 + 50 * i, 30);
			ApexBot enemy = kind == 2 ? spawn(helper, "ChainEnemy" + i, corner.add(18.5, 0, 15.5), "diamond_smp", "medium")
				: dummy(helper, "ChainEnemy" + i, corner.add(18.5, 0, 15.5), "");
			ApexBot bot = spawn(helper, "Chainer" + i, corner.add(12.5, 0, 15.5), "diamond_smp", levels[i / targets.length]);
			// Only the rhythm counts here, and each cobweb costs about one hit
			bot.rules().set(Gamerule.WEB_TRAP, false);
			for (ApexBot one : List.of(bot, enemy)) {
				one.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
				one.body().player().setHealth(1024.0F);
			}

			bots.add(bot);
			enemies.add(enemy);
			run(helper, "apexbot start " + bot.name() + " " + enemy.name());
			if (kind == 2) {
				run(helper, "apexbot start " + enemy.name() + " " + bot.name());
			} else if (kind == 1) {
				helper.onEachTick(() -> {
					if (enemy.body().isSpawned() && bot.body().isSpawned()) {
						enemy.body().controls().lookAt(bot.body().player().getEyePosition());
						run(helper, "bot keys " + enemy.name() + (enemy.body().player().distanceTo(bot.body().player()) < 3.4 ? " back" : ""));
					}
				});
			}
		}

		helper.startSequence()
			.thenExecuteAfter(400, () -> {
				for (int i = 0; i < bots.size(); i++) {
					log("%s, target %s: %d hits, %d of them critical, in 20 s, dealt %.0f", levels[i / targets.length], targets[i % targets.length], hits(bots.get(i)).count,
						hits(bots.get(i)).crits, 1024.0F - enemies.get(i).body().player().getHealth());
				}

				int hard = hits(bots.get(3)).crits;
				int extreme = hits(bots.get(6)).crits;
				helper.assertTrue(extreme >= 27, "extreme landed only " + extreme + " critical hits");
				helper.assertTrue(hard >= 13 && hard < extreme, "hard landed " + hard + " critical hits, and extreme " + extreme);

				remove(bots.toArray(ApexBot[]::new));
				remove(enemies.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void breaksAShieldWithTheAxe(final GameTestHelper helper) {
		Vec3 corner = walledArena(helper, 1300, 20);
		ApexBot blocker = dummy(helper, "Blocker", corner.add(12.5, 0, 10.5), "diamond_smp");
		ApexBot attacker = spawn(helper, "AxeUser", corner.add(5.5, 0, 10.5), "diamond_smp", "extreme");
		run(helper, "apexbot start AxeUser Blocker");
		boolean[] usedAxe = {false};
		helper.onEachTick(() -> {
			if (blocker.body().isSpawned()) {
				if (blocker.body().player().getHealth() < 10.0F) {
					blocker.body().player().setHealth(20.0F);
				}

				blocker.body().controls().lookAt(attacker.body().player().getEyePosition());
				blocker.body().controls().holdUse(true);
				usedAxe[0] |= attacker.body().player().getMainHandItem().is(Items.DIAMOND_AXE);
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(blocker.body().player().getCooldowns().isOnCooldown(items(blocker).getItem(Inventory.SLOT_OFFHAND)), "shield not broken"))
			.thenExecute(() -> helper.assertTrue(usedAxe[0], "broke the shield without an axe?"))
			.thenExecuteAfter(40, () -> {
				helper.assertTrue(attacker.body().player().getMainHandItem().is(Items.DIAMOND_SWORD), "did not go back to the sword");
				remove(attacker, blocker);
			})
			.thenSucceed();
	}

	// ---- Staying alive ----

	@GameTest(maxTicks = 200)
	public void eatsWhenHurt(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1400, 30);
		ApexBot enemy = dummy(helper, "EatEnemy", corner.add(25.5, 0, 15.5), "sword");
		ApexBot bot = spawn(helper, "Eater", corner.add(12.5, 0, 15.5), "diamond_smp", "medium");
		run(helper, "apexbot gamerule pearling false Eater");
		run(helper, "apexbot start Eater EatEnemy");
		boolean[] eating = {false};
		helper.onEachTick(() -> eating[0] |= bot.state() == BotState.EATING);
		helper.startSequence()
			.thenExecuteAfter(12, () -> bot.body().player().setHealth(9.0F))
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().getAbsorptionAmount() > 0.0F, "no golden apple eaten, " + bot.state()))
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(eating[0], "was never EATING");
				helper.assertValueEqual(items(bot).getItem(3).getCount(), 63, "golden apples left");
				remove(bot, enemy);
			})
			.thenSucceed();
	}

	/** The shield is still up when it decides to eat. The game does not eat as long as that is so. */
	@GameTest(maxTicks = 900)
	public void eatsRightAfterBlocking(final GameTestHelper helper) {
		Vec3 corner = walledArena(helper, 1430, 18);
		ApexBot enemy = dummy(helper, "EatEnemy2", corner.add(9.5, 0, 9.5), "");
		enemy.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		enemy.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		enemy.body().player().setHealth(1024.0F);
		ApexBot bot = spawn(helper, "BlockEater", corner.add(6.5, 0, 9.5), "diamond_smp", "medium");
		run(helper, "apexbot gamerule pearling false BlockEater");
		run(helper, "apexbot start BlockEater EatEnemy2");
		long[] hurtAt = {0L};
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().isBlocking(), "never blocks"))
			.thenExecute(() -> {
				bot.body().player().setHealth(9.0F);
				hurtAt[0] = helper.getTick();
			})
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().getAbsorptionAmount() > 0.0F || helper.getTick() - hurtAt[0] > 100, "waiting"))
			.thenExecute(() -> {
				log("ate %d ticks after blocking", helper.getTick() - hurtAt[0]);
				helper.assertTrue(helper.getTick() - hurtAt[0] <= 45, "no golden apple eaten in time, " + bot.state());
				remove(bot, enemy);
			})
			.thenSucceed();
	}
	/** Its target stands still behind a cobweb. The bot goes around it, and never turns its back. */
	@GameTest(maxTicks = 400)
	public void doesNotSpinAtTheCornerOfACobweb(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		int[] turned = new int[4];
		int[] touching = new int[4];
		double[][] starts = {{4.5, 0.0}, {4.75, 0.79}, {4.75, -0.79}, {4.2, 0.6}};
		for (int i = 0; i < starts.length; i++) {
			Vec3 corner = walledArena(helper, 8100 + 40 * i, 16);
			BlockPos web = BlockPos.containing(corner.add(6.5, 0, 8.5));
			fill(helper, web, web.above(), Blocks.COBWEB);
			ApexBot target = dummy(helper, "WebStand" + i, corner.add(10.5, 0, 8.5), "");
			target.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
			target.body().player().getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			target.body().player().setHealth(1024.0F);
			targets.add(target);
			ApexBot bot = spawn(helper, "WebCorner" + i, corner.add(1.0 + starts[i][0], 0, 8.5 + starts[i][1]), "sword", i % 2 == 0 ? "medium" : "hard");
			bots.add(bot);
			run(helper, "apexbot start " + bot.name() + " " + target.name());
			int number = i;
			helper.onEachTick(() -> {
				if (bot.body().isSpawned() && helper.getTick() > 10) {
					Vec3 way = target.body().player().position().subtract(bot.body().player().position()).multiply(1.0, 0.0, 1.0).normalize();
					turned[number] += way.dot(Vec3.directionFromRotation(0.0F, bot.body().player().getYRot())) < 0.0 ? 1 : 0;
					touching[number] += bot.body().player().getBoundingBox().intersects(AABB.encapsulatingFullBlocks(web, web.above())) ? 1 : 0;
				}
			});
		}

		helper.startSequence()
			.thenExecuteAfter(200, () -> {
				for (int i = 0; i < bots.size(); i++) {
					float damage = 1024.0F - targets.get(i).body().player().getHealth();
					log("cobweb corner %d: looked away for %d ticks, touched the web for %d, dealt %.0f", i, turned[i], touching[i], damage);
				}

				for (int i = 0; i < bots.size(); i++) {
					float damage = 1024.0F - targets.get(i).body().player().getHealth();
					helper.assertTrue(turned[i] <= 10, bots.get(i).name() + " looked away for " + turned[i] + " ticks");
					helper.assertTrue(touching[i] <= 40, bots.get(i).name() + " was in the web for " + touching[i] + " ticks");
					helper.assertTrue(damage > 20.0F, bots.get(i).name() + " dealt only " + damage);
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** The target walks around just out of reach, where blocking all the time would be the easiest thing to do. */
	@GameTest(maxTicks = 700)
	public void doesNotHideBehindItsShield(final GameTestHelper helper) {
		String[] levels = {"easy", "medium", "hard", "extreme"};
		int[] blocked = new int[levels.length];
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		for (int i = 0; i < levels.length; i++) {
			Vec3 corner = walledArena(helper, 8300 + 50 * i, 30);
			ApexBot target = dummy(helper, "Teaser" + i, corner.add(15.5, 0, 15.5), "");
			target.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
			target.body().player().setHealth(1024.0F);
			targets.add(target);
			ApexBot bot = spawn(helper, "Pusher" + i, corner.add(11.5, 0, 15.5), "diamond_smp", levels[i]);
			bots.add(bot);
			run(helper, "apexbot start " + bot.name() + " " + target.name());
			int number = i;
			helper.onEachTick(() -> {
				if (bot.body().isSpawned()) {
					blocked[number] += bot.body().player().isBlocking() ? 1 : 0;
					double distance = bot.body().player().distanceTo(target.body().player());
					target.body().controls().lookAt(bot.body().player().getEyePosition());
					run(helper, "bot keys " + target.name() + (distance < 3.4 ? " back" : distance > 4.4 ? " forward" : ""));
				}
			});
		}

		helper.startSequence()
			.thenExecuteAfter(600, () -> {
				for (int i = 0; i < levels.length; i++) {
					log("%s: shield up for %d of 600 ticks, dealt %.0f", levels[i], blocked[i], 1024.0F - targets.get(i).body().player().getHealth());
				}

				helper.assertTrue(blocked[1] < 300 && blocked[2] < 150 && blocked[3] < 100, "blocks too much");
				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 200)
	public void holdsATotemWhileNearlyDead(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1450, 30);
		ApexBot enemy = dummy(helper, "TotemEnemy", corner.add(24.5, 0, 15.5), "sword");
		ApexBot bot = spawn(helper, "TotemUser", corner.add(8.5, 0, 15.5), "diamond_smp", "medium");
		run(helper, "apexbot gamerule eating false TotemUser");
		run(helper, "apexbot gamerule pearling false TotemUser");
		run(helper, "apexbot start TotemUser TotemEnemy");
		helper.startSequence()
			.thenExecuteAfter(12, () -> bot.body().player().setHealth(3.0F))
			.thenWaitUntil(() -> helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).is(Items.TOTEM_OF_UNDYING), "no totem in the offhand"))
			.thenExecuteAfter(3, () -> {
				helper.assertTrue(bot.state() == BotState.RECOVERING, "is " + bot.state());
				helper.assertTrue(items(bot).getSelectedItem().is(Items.SHIELD), "is not holding the shield");
				bot.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 100.0F);
				helper.assertTrue(bot.body().player().isAlive(), "the totem did not save it");
				bot.body().player().setHealth(18.0F);
			})
			.thenWaitUntil(() -> helper.assertTrue(items(bot).getItem(Inventory.SLOT_OFFHAND).is(Items.SHIELD), "shield not back in the offhand"))
			.thenExecute(() -> remove(bot, enemy))
			.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void retreatsWithAPearlBehindCobwebs(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1500, 60);
		ApexBot enemy = dummy(helper, "Chaser", corner.add(48.5, 0, 30.5), "sword");
		ApexBot bot = spawn(helper, "Retreater", corner.add(44.5, 0, 30.5), "diamond_smp", "medium");
		run(helper, "apexbot gamerule eating false Retreater");
		// Only those it leaves behind count here
		run(helper, "apexbot gamerule web_trap false Retreater");
		run(helper, "apexbot start Retreater Chaser");
		int[] webs = {0};
		helper.onEachTick(() -> webs[0] = Math.max(webs[0], bot.body().isSpawned() ? count(helper, corner, 60, Blocks.COBWEB) : 0));
		helper.startSequence()
			.thenExecuteAfter(12, () -> bot.body().player().setHealth(6.0F))
			.thenWaitUntil(() -> helper.assertTrue(bot.body().player().distanceTo(enemy.body().player()) > 18.0F, "still close to the enemy"))
			.thenExecuteAfter(5, () -> {
				log("retreat: %.1f blocks away, %d cobwebs placed", bot.body().player().distanceTo(enemy.body().player()), webs[0]);
				helper.assertTrue(webs[0] >= 1, "left no cobwebs behind");
				remove(bot, enemy);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void pearlsAfterATargetThatGotAway(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1600, 60);
		List<ApexBot> runners = new ArrayList<>();
		List<ApexBot> bots = new ArrayList<>();
		// Several, because it depends on what the bot is doing at that moment: standing, strafing or jumping
		for (int i = 0; i < 5; i++) {
			runners.add(dummy(helper, "Runner" + i, corner.add(14.5, 0, 6.5 + i * 11), "sword"));
			bots.add(spawn(helper, "Pearler" + i, corner.add(8.5, 0, 6.5 + i * 11), "diamond_smp", "hard"));
			run(helper, "apexbot start Pearler" + i + " Runner" + i);
		}

		helper.startSequence()
			.thenExecuteFor(40, () -> runners.forEach(runner -> runner.body().player().setHealth(20.0F)))
			.thenExecute(() -> {
				for (int i = 0; i < 5; i++) {
					Vec3 far = corner.add(50.5, 0, 6.5 + i * 11);
					runners.get(i).body().player().teleportTo(far.x, far.y, far.z);
				}
			})
			.thenExecuteAfter(45, () -> {
				List<Float> distances = new ArrayList<>();
				for (int i = 0; i < 5; i++) {
					distances.add(bots.get(i).body().player().distanceTo(runners.get(i).body().player()));
				}

				log("chase pearls: blocks from the target after 45 ticks: %s", distances);
				for (int i = 0; i < 5; i++) {
					helper.assertTrue(items(bots.get(i)).getItem(5).getCount() < 16, "threw no pearl");
					helper.assertTrue(distances.get(i) < 8.0F, "still " + distances.get(i) + " blocks away");
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(runners.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void washesItselfOutOfCobwebs(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1700, 30);
		ApexBot enemy = dummy(helper, "WebEnemy", corner.add(25.5, 0, 15.5), "sword");
		ApexBot low = spawn(helper, "LowWeb", corner.add(6.5, 0, 6.5), "diamond_smp", "medium");
		ApexBot tall = spawn(helper, "TallWeb", corner.add(6.5, 0, 22.5), "diamond_smp", "medium");
		run(helper, "apexbot gamerule pearling false");
		for (ApexBot bot : List.of(low, tall)) {
			bot.rules().set(Gamerule.PEARLING, false);
			run(helper, "apexbot start " + bot.name() + " WebEnemy");
		}

		run(helper, "apexbot gamerule pearling true");
		boolean[] escaping = {false};
		helper.onEachTick(() -> escaping[0] |= low.state() == BotState.REJECTING);
		helper.startSequence()
			.thenExecute(() -> {
				BlockPos feet = low.body().player().blockPosition();
				fill(helper, feet, feet, Blocks.COBWEB);
				feet = tall.body().player().blockPosition();
				fill(helper, feet, feet.above(), Blocks.COBWEB);
			})
			.thenWaitUntil(() -> helper.assertTrue(count(helper, corner, 30, Blocks.COBWEB) == 0, "cobwebs left, " + low.state() + " and " + tall.state()))
			.thenWaitUntil(() -> helper.assertTrue(count(helper, corner, 30, Blocks.WATER) == 0, "water left behind"))
			.thenExecuteAfter(12, () -> {
				helper.assertTrue(escaping[0], "was never REJECTING");
				for (ApexBot bot : List.of(low, tall)) {
					helper.assertTrue(items(bot).getItem(8).is(Items.WATER_BUCKET), bot.name() + " did not take its water back");
				}

				remove(low, tall, enemy);
			})
			.thenSucceed();
	}

	/** Only a corner of the cobweb touches them. One at the feet gets water on top, one at the head cannot be reached like that. */
	@GameTest(maxTicks = 300)
	public void washesAwayACobwebAtItsCorner(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1760, 30);
		ApexBot enemy = dummy(helper, "EdgeEnemy", corner.add(25.5, 0, 15.5), "sword");
		ApexBot low = spawn(helper, "LowEdge", corner.add(6.2, 0, 6.2), "diamond_smp", "medium");
		ApexBot high = spawn(helper, "HighEdge", corner.add(6.2, 0, 22.2), "diamond_smp", "medium");
		BlockPos lowWeb = BlockPos.containing(corner.add(5.5, 0, 5.5));
		BlockPos highWeb = BlockPos.containing(corner.add(5.5, 1, 21.5));
		boolean[] seen = new boolean[3];
		helper.onEachTick(() -> {
			seen[0] |= helper.getLevel().getBlockState(lowWeb.above()).is(Blocks.WATER);
			for (BlockPos pos : BlockPos.betweenClosed(highWeb.offset(-3, -1, -3), highWeb.offset(3, 2, 3))) {
				seen[1] |= helper.getLevel().getBlockState(pos).is(Blocks.WATER);
			}

			seen[2] |= !high.body().player().getBoundingBox().intersects(new AABB(highWeb));
		});
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				fill(helper, lowWeb, lowWeb, Blocks.COBWEB);
				fill(helper, highWeb, highWeb, Blocks.COBWEB);
				seen[2] = false;
				for (ApexBot bot : List.of(low, high)) {
					bot.rules().set(Gamerule.PEARLING, false);
					helper.assertTrue(bot.body().player().getBoundingBox().intersects(new AABB(bot == low ? lowWeb : highWeb)), bot.name() + " does not touch its cobweb");
					run(helper, "apexbot start " + bot.name() + " EdgeEnemy");
				}
			})
			.thenExecuteAfter(120, () -> {
				helper.assertTrue(seen[0] && !helper.getLevel().getBlockState(lowWeb).is(Blocks.COBWEB), "no water on top of the cobweb at the feet: " + seen[0]);
				helper.assertTrue(items(low).contains(stack -> stack.is(Items.WATER_BUCKET)), "did not take its water back");
				helper.assertTrue(!seen[1] && seen[2], "at the head: water " + seen[1] + ", got out " + seen[2]);
				remove(low, high, enemy);
			})
			.thenSucceed();
	}

	/** As in a big fight, where there is always another one. */
	@GameTest(maxTicks = 600)
	public void getsOutOfOneCobwebAfterAnother(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 6550, 40);
		// The mace bot kills anyone else with its first dive
		ApexBot enemy = CrystalGameTest.tank(helper, "AgainEnemy", corner.add(38.5, 0, 20.5));
		List<ApexBot> bots = new ArrayList<>();
		for (String kit : List.of("diamond_smp", "sword", "mace")) {
			ApexBot bot = spawn(helper, "Again" + bots.size(), corner.add(6.5, 0, 8.5 + bots.size() * 12), kit, "hard");
			bot.rules().set(Gamerule.PEARLING, false);
			if (!items(bot).contains(stack -> stack.is(Items.WATER_BUCKET))) {
				items(bot).setItem(20, new ItemStack(Items.WATER_BUCKET));
			}

			bots.add(bot);
		}

		int[] stuck = new int[bots.size()];
		int[] longest = new int[bots.size()];
		int[] times = new int[bots.size()];
		int[] free = new int[bots.size()];
		helper.startSequence()
			.thenExecuteAfter(25, () -> bots.forEach(bot -> bot.startFighting(List.of(enemy.body().uuid()))))
			.thenExecuteFor(400, () -> {
				for (int i = 0; i < bots.size(); i++) {
					ServerPlayer player = bots.get(i).body().player();
					BlockPos feet = player.blockPosition();
					if (helper.getLevel().getBlockState(feet).is(Blocks.COBWEB)) {
						longest[i] = Math.max(longest[i], ++stuck[i]);
						free[i] = 0;
					} else {
						stuck[i] = 0;
						// Not into the bot's own water: that would take the water away for good
						if (++free[i] >= 3 && player.onGround() && helper.getLevel().getBlockState(feet).isAir() && times[i] < 5) {
							times[i]++;
							fill(helper, feet, feet, Blocks.COBWEB);
							stuck[i] = 1;
						}
					}
				}
			})
			.thenExecute(() -> {
				log("cobwebs one after another: longest %s ticks, %s times", java.util.Arrays.toString(longest), java.util.Arrays.toString(times));
				for (int i = 0; i < bots.size(); i++) {
					helper.assertTrue(times[i] >= 3 && longest[i] < 45, bots.get(i).name() + " was stuck for " + longest[i] + " ticks, " + times[i] + " times");
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(enemy);
			})
			.thenSucceed();
	}

	/** Stays with one target although another one is closer, but not forever. */
	@GameTest(maxTicks = 300)
	public void fightsOneAfterTheOther(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 6650, 24);
		ApexBot first = dummy(helper, "FocusFirst", corner.add(12.5, 0, 12.5), "sword");
		ApexBot second = dummy(helper, "FocusSecond", corner.add(12.5, 0, 20.5), "sword");
		ApexBot bot = spawn(helper, "FocusBot", corner.add(9.5, 0, 12.5), "sword", "medium");
		run(helper, "apexbot start FocusBot FocusFirst FocusSecond");
		helper.onEachTick(() -> List.of(first, second, bot).forEach(one -> one.body().player().setHealth(20.0F)));
		helper.startSequence()
			.thenExecuteAfter(10, () -> {
				helper.assertTrue(bot.describe().getString().contains("Target: FocusFirst"), "not the nearest");
				Vec3 beside = bot.body().player().position().add(-0.5, 0.0, 1.0);
				second.body().player().teleportTo(beside.x, beside.y, beside.z);
			})
			.thenExecuteAfter(40, () -> helper.assertTrue(bot.describe().getString().contains("Target: FocusFirst"), "changed at once"))
			.thenWaitUntil(() -> {
				Vec3 beside = bot.body().player().position().add(-0.5, 0.0, 1.0);
				second.body().player().teleportTo(beside.x, beside.y, beside.z);
				helper.assertTrue(bot.describe().getString().contains("Target: FocusSecond"), "never changed");
			})
			.thenExecute(() -> remove(first, second, bot))
			.thenSucceed();
	}

	@GameTest(maxTicks = 400)
	public void opensUpATargetInCobwebs(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1800, 24);
		ApexBot target = dummy(helper, "Webbed", corner.add(14.5, 0, 12.5), "sword");
		ApexBot bot = spawn(helper, "WebBreaker", corner.add(6.5, 0, 12.5), "diamond_smp", "hard");
		BlockPos feet = target.body().player().blockPosition();
		fill(helper, feet, feet.above(), Blocks.COBWEB);
		run(helper, "apexbot start WebBreaker Webbed");
		helper.onEachTick(() -> target.body().player().setHealth(20.0F));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(!helper.getLevel().getBlockState(feet).is(Blocks.COBWEB), "web at the feet still there"))
			.thenWaitUntil(() -> helper.assertTrue(count(helper, corner, 24, Blocks.WATER) == 0, "water left behind"))
			.thenWaitUntil(() -> helper.assertTrue(hits(bot).count >= 2, "did not hit the target"))
			.thenExecute(() -> remove(bot, target))
			.thenSucceed();
	}

	/** On someone who stands there, who runs in circles, and who fights back. After that, the bot still has to hit, and stay out of the cobweb itself. */
	@GameTest(maxTicks = 700)
	public void putsCobwebsOnItsTarget(final GameTestHelper helper) {
		String[] kits = {"diamond_smp", "sword", "mace"};
		String[] targets = {"stands", "runs", "fights"};
		int count = kits.length * targets.length;
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> enemies = new ArrayList<>();
		int[] caught = new int[count + 1];
		int[] inOwnWeb = new int[count + 1];
		int[] hitsInWeb = new int[count + 1];
		int[] hitsBefore = new int[count + 1];
		for (int i = 0; i <= count; i++) {
			// The last one is not allowed to
			int kind = i % targets.length;
			Vec3 corner = walledArena(helper, 123000 + 50 * i, 30);
			fill(helper, BlockPos.containing(corner.add(1, 0, 1)), BlockPos.containing(corner.add(29, 2, 29)), Blocks.AIR);
			ApexBot enemy = kind == 2 ? spawn(helper, "TrapEnemy" + i, corner.add(18.5, 0, 15.5), "sword", "medium") : dummy(helper, "TrapEnemy" + i, corner.add(18.5, 0, 15.5), "");
			enemy.rules().set(Gamerule.WEB_TRAP, false);
			ApexBot bot = spawn(helper, "Trapper" + i, corner.add(12.5, 0, 15.5), i == count ? "diamond_smp" : kits[i / targets.length], "hard");
			items(bot).setItem(20, new ItemStack(Items.COBWEB, 16));
			for (ApexBot one : List.of(bot, enemy)) {
				one.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
				one.body().player().setHealth(1024.0F);
			}

			bots.add(bot);
			enemies.add(enemy);
			run(helper, "apexbot start " + bot.name() + " " + enemy.name());
			if (kind == 2) {
				run(helper, "apexbot start " + enemy.name() + " " + bot.name());
			}
		}

		bots.get(count).rules().set(Gamerule.WEB_TRAP, false);
		helper.startSequence()
			.thenExecuteFor(600, () -> {
				for (int i = 0; i <= count; i++) {
					ServerPlayer enemy = enemies.get(i).body().player();
					if (i % targets.length == 1) {
						enemies.get(i).body().controls().look(helper.getTick() * 6.0F, 0.0F);
						run(helper, "bot keys " + enemies.get(i).name() + " forward sprint");
					}

					boolean stuck = touchesWeb(helper, enemy);
					caught[i] += stuck ? 1 : 0;
					inOwnWeb[i] += touchesWeb(helper, bots.get(i).body().player()) ? 1 : 0;
					int hits = hits(bots.get(i)).count;
					hitsInWeb[i] += stuck ? hits - hitsBefore[i] : 0;
					hitsBefore[i] = hits;
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i <= count; i++) {
					String who = (i == count ? "not allowed" : kits[i / targets.length]) + ", target " + targets[i % targets.length];
					log("cobwebs, %s: caught for %d of 600 ticks, %d of %d hits meanwhile, in it itself for %d, %d cobwebs left", who, caught[i], hitsInWeb[i], hits(bots.get(i)).count, inOwnWeb[i],
						items(bots.get(i)).countItem(Items.COBWEB));
				}

				for (int i = 0; i < count; i++) {
					// How often someone who fights back gets caught is a matter of luck
					helper.assertTrue(caught[i] >= 20 || i % targets.length == 2, bots.get(i).name() + " caught its target only for " + caught[i] + " ticks");
					helper.assertTrue(hits(bots.get(i)).count >= 8, bots.get(i).name() + " hit only " + hits(bots.get(i)).count + " times");
					helper.assertTrue(inOwnWeb[i] < 150, bots.get(i).name() + " was in a cobweb itself for " + inOwnWeb[i] + " ticks");
				}

				helper.assertTrue(caught[2] + caught[5] + caught[8] >= 20, "those who fight back were caught only for " + (caught[2] + caught[5] + caught[8]) + " ticks");
				helper.assertTrue(hitsInWeb[0] >= 5, "hits hardly get past the cobweb: " + hitsInWeb[0]);
				helper.assertValueEqual(caught[count], 0, "ticks in a cobweb with the gamerule off");
				remove(bots.toArray(ApexBot[]::new));
				remove(enemies.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	private static boolean touchesWeb(final GameTestHelper helper, final ServerPlayer player) {
		return BlockPos.betweenClosedStream(player.getBoundingBox().deflate(0.001)).anyMatch(pos -> helper.getLevel().getBlockState(pos).is(Blocks.COBWEB));
	}

	@GameTest(maxTicks = 300)
	public void drinksInTheRightPotions(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1850, 40);
		ApexBot enemy = dummy(helper, "PotionEnemy", corner.add(38.5, 0, 20.5), "sword");
		ApexBot bot = spawn(helper, "Splasher", corner.add(4.5, 0, 20.5), "diamond_smp", "medium");
		run(helper, "apexbot start Splasher PotionEnemy");
		helper.startSequence()
			.thenWaitUntil(() -> {
				ServerPlayer player = bot.body().player();
				helper.assertTrue(player.hasEffect(MobEffects.STRENGTH), "no strength");
				helper.assertTrue(player.hasEffect(MobEffects.SPEED), "no speed");
				helper.assertTrue(player.hasEffect(MobEffects.FIRE_RESISTANCE), "no fire resistance");
			})
			.thenExecuteAfter(60, () -> {
				int left = 0;
				for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
					left += items(bot).getItem(slot).is(Items.SPLASH_POTION) ? 1 : 0;
				}

				helper.assertValueEqual(left, 13, "potions left of 16");
				remove(bot, enemy);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 600)
	public void repairsItsArmor(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 1920, 20);
		ApexBot bot = spawn(helper, "Mender", corner.add(10.5, 0, 10.5), "diamond_smp", "medium");
		for (int slot = 36; slot <= 39; slot++) {
			ItemStack piece = items(bot).getItem(slot);
			piece.setDamageValue((int)(piece.getMaxDamage() * (slot == 38 ? 0.96 : 0.7)));
		}

		boolean[] mending = {false};
		helper.onEachTick(() -> mending[0] |= bot.state() == BotState.MENDING);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(mending[0] && bot.state() == BotState.IDLE, "is " + bot.state()))
			.thenExecute(() -> {
				StringBuilder left = new StringBuilder();
				for (int slot = 36; slot <= 39; slot++) {
					ItemStack piece = items(bot).getItem(slot);
					helper.assertTrue(piece.isDamageableItem(), "armor slot " + slot + " is empty");
					double share = 1.0 - (double)piece.getDamageValue() / piece.getMaxDamage();
					left.append(String.format(Locale.ROOT, " %.0f%%", share * 100.0));
					helper.assertTrue(share > 0.25, "armor slot " + slot + " is only at " + share);
				}

				log("mending: boots to helmet at%s with %d bottles left", left, items(bot).getItem(1).getCount());
				remove(bot);
			})
			.thenSucceed();
	}

	// ---- Finding the way ----

	@GameTest(maxTicks = 500)
	public void findsAWayAroundWallsAndHoles(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 2000, 30);
		int x = 2000;
		// A wall with a gap at the far side, then a deep trench with a bridge at the near side
		fill(helper, new BlockPos(x + 10, FLOOR + 1, Z), new BlockPos(x + 10, FLOOR + 3, Z + 26), Blocks.STONE);
		fill(helper, new BlockPos(x + 17, FLOOR, Z + 4), new BlockPos(x + 20, FLOOR, Z + 30), Blocks.AIR);
		ApexBot target = dummy(helper, "Hidden", corner.add(26.5, 0, 15.5), "sword");
		ApexBot bot = spawn(helper, "Finder", corner.add(4.5, 0, 15.5), "sword", "hard");
		run(helper, "apexbot start Finder Hidden");
		helper.onEachTick(() -> target.body().player().setHealth(20.0F));
		long start = helper.getLevel().getGameTime();
		helper.startSequence()
			.thenWaitUntil(() -> {
				helper.assertTrue(bot.body().isSpawned() && bot.body().player().getY() > FLOOR, "fell down");
				helper.assertTrue(hits(bot).count >= 1, "did not get there, is at " + bot.body().player().position());
			})
			.thenExecute(() -> log("path: reached the target after %d ticks", helper.getLevel().getGameTime() - start))
			.thenExecute(() -> remove(bot, target))
			.thenSucceed();
	}

	// ---- Commands and teams ----

	@GameTest(maxTicks = 200)
	public void teamsStickTogether(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 2100, 24);
		ApexBot one = spawn(helper, "RedOne", corner.add(6.5, 0, 6.5), "sword", "medium");
		ApexBot two = spawn(helper, "RedTwo", corner.add(8.5, 0, 6.5), "sword", "medium");
		ApexBot enemy = dummy(helper, "Blue", corner.add(18.5, 0, 18.5), "sword");
		helper.assertValueEqual(run(helper, "apexbot team create Reds"), 1, "team create");
		helper.assertValueEqual(run(helper, "apexbot team create reds"), 0, "team create with a name that is taken");
		helper.assertValueEqual(run(helper, "apexbot team add Reds RedOne RedTwo"), 2, "team add");
		run(helper, "apexbot start RedOne RedTwo");
		helper.startSequence()
			.thenExecuteAfter(60, () -> {
				helper.assertValueEqual(two.body().player().getHealth(), 20.0F, "health of a teammate");
				helper.assertTrue(!one.isFighting(), "fights a teammate");
				one.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(enemy.body().player()), 2.0F);
				helper.assertTrue(one.targets().contains(enemy.body().uuid()), "no revenge");
				helper.assertTrue(two.targets().contains(enemy.body().uuid()), "the teammate does not help");
				helper.assertValueEqual(run(helper, "apexbot team remove Reds RedOne"), 1, "team remove");
				helper.assertTrue(one.body().player().getTeam() == null, "still in the team");
				helper.assertValueEqual(run(helper, "apexbot team delete Reds"), 1, "team delete");
				helper.assertTrue(two.body().player().getTeam() == null, "still in the deleted team");
				remove(one, two, enemy);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void commandsDoWhatTheySay(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 2200, 12);
		ApexBot one = spawn(helper, "CmdOne", corner.add(3.5, 0, 3.5), "", "hard");
		ApexBot two = spawn(helper, "CmdTwo", corner.add(8.5, 0, 8.5), "", "easy");

		helper.assertValueEqual(run(helper, "apexbot start CmdOne CmdTwo NoSuchPlayer"), 0, "start with a misspelled name");
		helper.assertTrue(!one.isFighting(), "started anyway");
		helper.assertValueEqual(run(helper, "apexbot start CmdOne @a[name=CmdTwo]"), 1, "start with a selector");
		helper.assertTrue(one.targets().contains(two.body().uuid()) && one.targets().size() == 1, "wrong targets");
		run(helper, "apexbot start CmdOne !CmdTwo");
		helper.assertTrue(!one.targets().contains(two.body().uuid()) && !one.targets().contains(one.body().uuid()), "exclusion ignored");
		helper.assertValueEqual(run(helper, "apexbot stop CmdOne"), 1, "stop");
		helper.assertTrue(!one.isFighting() && one.targets().isEmpty(), "did not stop");

		helper.assertValueEqual(run(helper, "apexbot difficulty extreme CmdOne CmdTwo"), 2, "difficulty");
		helper.assertValueEqual(two.difficulty(), "extreme", "difficulty");
		helper.assertValueEqual(run(helper, "apexbot difficulty silly CmdOne"), 0, "unknown difficulty");
		helper.assertValueEqual(run(helper, "apexbot combat_mode diamond_smp CmdOne"), 1, "combat_mode");
		helper.assertValueEqual(one.mode().id(), "diamond_smp", "mode");
		helper.assertValueEqual(run(helper, "apexbot combat_mode silly CmdOne"), 0, "unknown mode");
		helper.assertValueEqual(run(helper, "apexbot stats CmdOne"), 1, "stats");

		helper.assertValueEqual(run(helper, "apexbot gamerule eating false CmdOne"), 1, "gamerule for a bot");
		helper.assertTrue(Boolean.FALSE.equals(one.rules().get(Gamerule.EATING)) && Boolean.TRUE.equals(two.rules().get(Gamerule.EATING)), "wrong scope");
		helper.assertValueEqual(run(helper, "apexbot gamerule eating auto CmdOne"), 0, "auto where it makes no sense");
		helper.assertValueEqual(run(helper, "apexbot gamerule combo auto CmdOne"), 1, "combo auto");
		helper.assertTrue(run(helper, "apexbot gamerule all auto CmdOne") > 0 && Boolean.TRUE.equals(one.rules().get(Gamerule.EATING)), "all auto did not reset");

		helper.assertValueEqual(run(helper, "apexbot kit sword CmdOne CmdTwo"), 2, "/apexbot kit");
		helper.assertValueEqual(one.mode().id(), "diamond_smp", "the mode somebody chose, whatever the kit");
		helper.assertValueEqual(two.modeLabel(), "auto (sword)", "mode by the items of the kit");
		mod(helper).kits().put("cmdkit", Kit.copyOf(two.body().player()));
		helper.assertTrue(run(helper, "kit list") >= 3, "kit list");
		helper.assertValueEqual(run(helper, "kit delete cmdkit"), 1, "kit delete");
		helper.assertValueEqual(run(helper, "kit give cmdkit CmdOne"), 0, "deleted kit");

		helper.assertValueEqual(run(helper, "apexbot kill CmdOne CmdTwo"), 2, "kill");
		helper.assertTrue(!one.body().isSpawned() && !two.body().isSpawned(), "still there");
		run(helper, "apexbot spawn CmdOne");
		ApexBot again = mod(helper).manager().get("CmdOne");
		helper.assertTrue(again != null && again.difficulty().equals("medium"), "not back with default settings");
		run(helper, "apexbot spawn CmdOne");
		helper.assertTrue(!again.body().isSpawned() && mod(helper).bodies().get("CmdOne") != null, "not replaced");
		helper.assertValueEqual(run(helper, "apexbot kill CmdOne"), 1, "kill");
		helper.succeed();
	}

	/** Changes the rule for all teams only within one tick, because the teams of other tests go by it too. */
	@GameTest(maxTicks = 100)
	public void friendlyFireIsAGamerule(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 2250, 12);
		ApexBot one = spawn(helper, "FfOne", corner.add(3.5, 0, 3.5), "", "hard");
		ApexBot two = spawn(helper, "FfTwo", corner.add(5.0, 0, 3.5), "", "easy");
		// Left over if the last run failed, because the world is kept
		List.of("FfTeam", "FfOther", "FfLate").forEach(team -> run(helper, "apexbot team delete " + team));
		run(helper, "apexbot team create FfTeam");
		run(helper, "apexbot team create FfOther");
		run(helper, "apexbot team add FfTeam FfOne FfTwo");
		helper.assertTrue(!canHurt(one, two), "on by default");

		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire true"), 1, "for all teams");
		helper.assertTrue(canHurt(one, two), "still off");
		helper.assertTrue(mod(helper).teams().get("ffother").isAllowFriendlyFire(), "not for the other team");
		run(helper, "apexbot team create FfLate");
		helper.assertTrue(mod(helper).teams().get("fflate").isAllowFriendlyFire(), "not for a new team");

		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire false FfTeam"), 1, "for one team");
		helper.assertTrue(!canHurt(one, two) && mod(helper).teams().get("ffother").isAllowFriendlyFire(), "the team's own setting does not count");
		run(helper, "apexbot gamerule friendly_fire false");
		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire true FfTeam"), 1, "on for one team");
		helper.assertTrue(canHurt(one, two) && !mod(helper).teams().get("ffother").isAllowFriendlyFire(), "not only for one team");
		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire auto FfTeam"), 1, "auto");
		helper.assertTrue(!canHurt(one, two), "does not follow all teams again");

		run(helper, "team modify pb_ffteam friendlyFire true");
		run(helper, "apexbot gamerule friendly_fire true");
		run(helper, "apexbot gamerule friendly_fire false");
		helper.assertTrue(canHurt(one, two), "forgot what vanilla's command did");
		run(helper, "apexbot gamerule all true");
		helper.assertTrue(!mod(helper).teams().get("ffother").isAllowFriendlyFire(), "part of all");
		run(helper, "apexbot gamerule all auto");
		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire true FfOne"), 0, "for a bot");
		helper.assertValueEqual(run(helper, "apexbot gamerule friendly_fire auto"), 0, "auto for all teams");
		helper.assertTrue(run(helper, "apexbot gamerule") > 0 && run(helper, "apexbot gamerule friendly_fire") == 1, "list");
		// The rule in practice: a hit hurts, but the bots leave each other alone
		run(helper, "apexbot gamerule friendly_fire false FfTeam");
		ServerPlayer victim = two.body().player();
		one.body().player().attack(victim);
		helper.assertTrue(!(victim.getHealth() < 20.0F), "hurt with friendly fire off");
		run(helper, "apexbot gamerule friendly_fire true FfTeam");
		one.body().player().attack(victim);
		float health = victim.getHealth();
		helper.assertTrue(health < 20.0F, "not hurt with friendly fire on");
		run(helper, "apexbot start FfOne FfTwo");
		run(helper, "apexbot start FfTwo FfOne");
		helper.startSequence()
			.thenExecuteFor(60, () -> helper.assertTrue(victim.getHealth() >= health && one.body().player().getHealth() >= 20.0F, "attacks a teammate"))
			.thenExecute(() -> {
				List.of("FfTeam", "FfOther", "FfLate").forEach(team -> run(helper, "apexbot team delete " + team));
				remove(one, two);
			})
			.thenSucceed();
	}

	private static boolean canHurt(final ApexBot attacker, final ApexBot victim) {
		return attacker.body().player().canHarmPlayer(victim.body().player());
	}

	/** The lookup itself needs Mojang's servers, see {@link InGameTest}. */
	@GameTest
	public void wearsTheSkinItIsGiven(final GameTestHelper helper) throws BotSpawnException {
		Vec3 corner = arena(helper, 2300, 6);
		BotBody bot = mod(helper).bodies()
			.spawn(BotSpawnRequest.of("Skinned", helper.getLevel(), corner.add(3, 0, 3), 0.0F, 0.0F).withSkin(Optional.of(new Property("textures", "value", "signature"))));
		helper.assertTrue(
			bot.player().getGameProfile().properties().get("textures").stream().anyMatch(skin -> skin.value().equals("value") && skin.hasSignature()), "no skin"
		);
		bot.despawn(DONE);
		helper.succeed();
	}

	// ---- Speed ----

	/** Everyone against everyone with full kits. Prints what a tick costs. */
	@GameTest(maxTicks = 3000)
	public void aHugeBrawl(final GameTestHelper helper) {
		int count = Integer.parseInt(System.getenv().getOrDefault("APEXBOT_BOTS", "200"));
		int size = 64;
		List<ApexBot> bots = new ArrayList<>();
		Map<BotState, Integer> states = new EnumMap<>(BotState.class);
		long[] ticks = {0L, 0L, 0L};
		MinecraftServer server = helper.getLevel().getServer();
		helper.startSequence()
			.thenExecuteAfter(1000, () -> {
				Vec3 corner = arena(helper, 9000, size);
				Random random = new Random(2);
				SavingGameTest.installKits();
				// Or "everything"
				Kit kit = mod(helper).kits().get(System.getenv().getOrDefault("APEXBOT_KIT", "diamond_smp"));
				List<UUID> everyone = new ArrayList<>();
				for (int i = 0; i < count; i++) {
					ApexBot bot = spawn(helper, "Brawler" + i, corner.add(2 + random.nextDouble() * (size - 4), 0, 2 + random.nextDouble() * (size - 4)), "", "hard");
					if (kit == null) {
						AutoModeGameTest.giveEverything(helper, bot);
					} else {
						kit.giveTo(bot.body().player());
						bot.onItemsChanged();
					}

					bots.add(bot);
					everyone.add(bot.body().uuid());
				}

				bots.forEach(bot -> bot.startFighting(everyone));
			})
			.thenIdle(100)
			.thenExecuteFor(300, () -> {
				for (ApexBot bot : bots) {
					ServerPlayer player = bot.body().player();
					states.merge(bot.state(), 1, Integer::sum);
					// Low enough for eating, retreating and totems, but nobody dies
					if (player.isAlive() && player.getHealth() < 3.0F) {
						player.setHealth(20.0F);
					}
				}

				long nanos = server.getTickTimesNanos()[(server.getTickCount() - 1 + 100) % 100];
				ticks[0] += nanos;
				ticks[1]++;
				ticks[2] = Math.max(ticks[2], nanos);
			})
			.thenExecute(() -> {
				long alive = bots.stream().filter(bot -> bot.body().isSpawned() && bot.body().player().isAlive()).count();
				log(
					"brawl of %d: %.2f ms per tick, worst %.2f ms, %d hits, %d left, states %s", count, ticks[0] / 1.0E6 / ticks[1], ticks[2] / 1.0E6,
					bots.stream().mapToInt(bot -> hits(bot).count).sum(), alive, states
				);
				helper.assertTrue(states.getOrDefault(BotState.IDLE, 0) < count * 30, "many bots did nothing");
				bots.forEach(bot -> bot.body().despawn(DONE));
			})
			.thenSucceed();
	}
}
