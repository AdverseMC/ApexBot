package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.fill;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.teach.Recording;
import dev.apexbot.teach.Recordings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/** Recording what somebody does, and using it in fights. */
public final class TeachGameTest {
	/** The hardest hit each one took. */
	private static final Map<UUID, Float> HARDEST = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			HARDEST.merge(entity.getUUID(), dealt, Math::max);
			if (entity.getPlainTextName().matches("(Web|Crit|Smash)P.")) {
				log("%s hurt by %s for %.1f", entity.getPlainTextName(), source, dealt);
			}
		});
	}

	private static Vec3 field(final GameTestHelper helper, final int x, final int size) {
		Vec3 corner = arena(helper, x, size);
		BlockPos low = BlockPos.containing(corner);
		fill(helper, low, low.offset(size, 14, size), Blocks.AIR);
		// At night, zombies would come
		helper.onEachTick(() -> helper.getLevel().getEntitiesOfClass(Mob.class, AABB.encapsulatingFullBlocks(low.offset(-20, -5, -20), low.offset(size + 20, 20, size + 20))).forEach(Mob::discard));
		return corner;
	}

	private static void give(final ApexBot bot, final Item... what) {
		for (int slot = 0; slot < what.length; slot++) {
			items(bot).setItem(slot, new ItemStack(what[slot], what[slot].getDefaultMaxStackSize()));
		}
	}

	private static void record(final GameTestHelper helper, final ApexBot who, final String what) {
		helper.assertValueEqual(run(helper, "execute as " + who.name() + " at @s run apexbot move record " + what), 1, "outcome of recording " + what);
	}

	/** Against someone other than the Apprentice, whose place matters to these tests. */
	private static void recordMove(final GameTestHelper helper, final ApexBot who, final String move, final ApexBot foe) {
		mod(helper).recorders().start(who.body().player(), move, foe.body().player());
	}

	// ---- Fighting ----

	private static ApexBot victim(final GameTestHelper helper, final String name, final Vec3 at) {
		ApexBot bot = dummy(helper, name, at, "");
		ServerPlayer player = bot.body().player();
		player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
		player.setHealth(1024.0F);
		HARDEST.remove(player.getUUID());
		return bot;
	}

	private static float hardest(final ApexBot victim) {
		return HARDEST.getOrDefault(victim.body().uuid(), 0.0F);
	}

	private static double distance(final ApexBot one, final ApexBot other) {
		return one.body().player().position().subtract(other.body().player().position()).horizontalDistance();
	}

	private static void aim(final Script script, final ApexBot foe) {
		script.controls().lookAt(foe.body().player().getBoundingBox().getCenter());
	}

	private static boolean canHit(final Script script, final ApexBot foe) {
		return script.player.getKnownMovement().y < -0.1 && script.controls().crosshair() instanceof EntityHitResult hit && hit.getEntity() == foe.body().player();
	}

	/**
	 * Records a move, then has bots do it once from several distances, against someone who stands still or walks.
	 *
	 * @param check gets each victim and the one of the teacher
	 */
	private static void teach(
		final GameTestHelper helper, final int x, final String move, final double distance, final Item[] kit, final BiConsumer<Script, ApexBot> doIt,
		final double[] distances, final BiConsumer<ApexBot, ApexBot> check
	) {
		Vec3 corner = field(helper, x, 90);
		ApexBot teacher = dummy(helper, move + "T", corner.add(5.5, 0, 5.5), "");
		ApexBot first = victim(helper, move + "V", corner.add(5.5 + distance, 0, 5.5));
		// So that it leaves its hotbar alone
		run(helper, "apexbot combat_mode sword " + teacher.name());
		give(teacher, kit);
		Script script = new Script(teacher).pause(12);
		doIt.accept(script, first);
		script.pause(10);
		List<ApexBot> pupils = new ArrayList<>();
		List<ApexBot> victims = new ArrayList<>();
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				recordMove(helper, teacher, move, first);
				script.play(helper);
			})
			.thenWaitUntil(() -> helper.assertTrue(script.isOver(), "still showing it"))
			.thenExecuteAfter(1, () -> {
				record(helper, teacher, "stop");
				run(helper, "apexbot move info " + move);
				log("%s: %s, hit for %.1f", move, mod(helper).manager().moveBook().describe(move), hardest(first));
				for (int i = 0; i < 2 * distances.length; i++) {
					Vec3 at = corner.add(10.5, 0, 14.5 + 9 * i);
					ApexBot pupil = CombatGameTest.spawn(helper, move + "P" + i, at, "", "hard");
					// It may stand next to its own explosion
					pupil.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
					pupil.body().player().setHealth(1024.0F);
					give(pupil, kit);
					pupils.add(pupil);
					ApexBot victim = victim(helper, move + "O" + i, at.add(distances[i / 2], 0, 0));
					victims.add(victim);
					if (i % 2 == 1) {
						// To and fro
						helper.onEachTick(() -> {
							if (helper.getTick() % 24 == 0) {
								run(helper, "bot keys " + victim.name() + (helper.getTick() % 48 == 0 ? " left" : " right"));
							}
						});
					}

					helper.assertValueEqual(run(helper, "apexbot move teach " + move + " " + pupil.name()), 1, "pupils");
				}
			})
			.thenExecuteAfter(1, () -> {
				for (int i = 0; i < pupils.size(); i++) {
					run(helper, "apexbot start " + pupils.get(i).name() + " " + victims.get(i).name());
					helper.assertValueEqual(run(helper, "apexbot move use " + move + " " + pupils.get(i).name()), 1, "bots to use it");
				}
			})
			.thenWaitUntil(() -> helper.assertTrue(pupils.stream().allMatch(bot -> bot.moves().success(move).matches("worked . of [1-9].*") && !bot.moves().isRunning()), "waiting"))
			.thenExecute(() -> {
				int worked = 0;
				for (int i = 0; i < pupils.size(); i++) {
					ApexBot pupil = pupils.get(i);
					log(
						"%s from %.0f, victim %s: %s, hardest %.1f, at tick %d. %s", move, distances[i / 2], i % 2 == 0 ? "stands" : "walks", pupil.moves().success(move),
						hardest(victims.get(i)), helper.getTick(), pupil.describe().getString().lines().filter(line -> line.contains("Taught")).findFirst().orElse("")
					);
					worked += pupil.moves().success(move).startsWith("worked 0") ? 0 : 1;
				}

				helper.assertTrue(worked >= pupils.size() - 1, "worked for " + worked + " of " + pupils.size());
				victims.forEach(victim -> check.accept(victim, first));
				run(helper, "apexbot move delete " + move);
				remove(teacher, first);
				remove(pupils.toArray(ApexBot[]::new));
				remove(victims.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 900)
	public void learnsACriticalHit(final GameTestHelper helper) {
		teach(
			helper, 140400, "Crit", 7.0, new Item[] {Items.DIAMOND_SWORD},
			(script, foe) -> script
				.until(() -> script.player.distanceTo(foe.body().player()) < 5.5, () -> {
					aim(script, foe);
					script.press("forward sprint");
				})
				.keys("forward sprint jump", 1)
				.until(() -> canHit(script, foe) && script.player.distanceTo(foe.body().player()) < 3.4, () -> {
					aim(script, foe);
					script.press("forward");
				})
				.now(() -> script.controls().attack()),
			new double[] {3.5, 7.0, 14.0},
			(victim, first) -> {
			}
		);
	}

	@GameTest(maxTicks = 900)
	public void learnsAMaceSmash(final GameTestHelper helper) {
		teach(
			helper, 140600, "Smash", 5.0, new Item[] {Items.MACE, Items.WIND_CHARGE},
			(script, foe) -> script
				.now(() -> script.controls().look(-90, 90)).keys("jump", 1)
				.now(() -> {
					script.hold(Items.WIND_CHARGE);
					script.controls().use();
				})
				.now(() -> script.hold(Items.MACE))
				.until(() -> canHit(script, foe) && script.player.distanceTo(foe.body().player()) < 3.0, () -> {
					aim(script, foe);
					script.press(distanceTo(script, foe) > 1.0 ? "forward" : "none");
				})
				.now(() -> script.controls().attack()),
			new double[] {3.5, 5.0, 12.0},
			(victim, first) -> {
			}
		);
	}

	private static double distanceTo(final Script script, final ApexBot foe) {
		return script.player.position().subtract(foe.body().player().position()).horizontalDistance();
	}

	@GameTest(maxTicks = 900)
	public void learnsToPlaceACobweb(final GameTestHelper helper) {
		teach(
			helper, 140800, "Web", 3.0, new Item[] {Items.DIAMOND_SWORD, Items.COBWEB},
			(script, foe) -> script
				.now(() -> {
					script.hold(Items.COBWEB);
					script.controls().lookAt(Vec3.atLowerCornerOf(script.startBlock()).add(2.6, 0, 0.5));
					script.controls().use();
				})
				.now(() -> script.hold(Items.DIAMOND_SWORD)).pause(14).now(() -> aim(script, foe)).now(() -> script.controls().attack()),
			new double[] {3.0, 8.0},
			(victim, first) -> {
				BlockPos at = victim.body().player().blockPosition();
				boolean web = BlockPos.betweenClosedStream(at.offset(-3, 0, -3), at.offset(3, 1, 3)).anyMatch(pos -> helper.getLevel().getBlockState(pos).is(Blocks.COBWEB));
				helper.assertTrue(web, "no cobweb at " + victim.name());
			}
		);
	}

	@GameTest(maxTicks = 900)
	public void learnsToBlowUpACrystal(final GameTestHelper helper) {
		teach(
			helper, 141100, "Boom", 4.0, new Item[] {Items.DIAMOND_SWORD, Items.OBSIDIAN, Items.END_CRYSTAL},
			(script, foe) -> {
				Vec3 corner = Vec3.atLowerCornerOf(script.startBlock());
				script
					.now(() -> {
						script.hold(Items.OBSIDIAN);
						script.controls().lookAt(corner.add(2.9, 0, 0.5));
						script.controls().use();
					})
					.pause(4)
					.now(() -> {
						script.hold(Items.END_CRYSTAL);
						script.controls().lookAt(corner.add(2.5, 1, 0.5));
						script.controls().use();
					})
					.pause(3)
					.now(() -> script.controls().lookAt(corner.add(2.5, 1.8, 0.5)))
					.now(() -> script.controls().attack());
			},
			new double[] {4.0, 7.0},
			(victim, first) -> helper.assertTrue(hardest(victim) > 5.0F, victim.name() + " was hit for only " + hardest(victim))
		);
	}

	// ---- Files and commands ----

	@GameTest(maxTicks = 200)
	public void keepsRecordingsInFiles(final GameTestHelper helper) throws IOException {
		Vec3 corner = field(helper, 141000, 20);
		ApexBot actor = dummy(helper, "Writer", corner.add(5.5, 0, 5.5), "");
		ApexBot foe = victim(helper, "Written", corner.add(7.5, 0, 5.5));
		give(actor, Items.COBBLESTONE);
		Path folder = Files.createTempDirectory("apexbot-moves");
		Script script = new Script(actor);
		script.pause(3).use(0, 1.5, 0, 2.5).now(() -> aim(script, foe)).now(() -> script.controls().attack()).keys("left sprint", 3).pause(5);
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				helper.assertValueEqual(run(helper, "execute as Writer run apexbot move record stop"), 0, "recordings stopped before the start");
				recordMove(helper, actor, "Test_File", foe);
				script.play(helper);
			})
			.thenWaitUntil(() -> helper.assertTrue(script.isOver(), "still acting"))
			.thenExecuteAfter(1, () -> {
				record(helper, actor, "stop");
				Recording recording = mod(helper).moves().get("test_file");
				Recordings files = new Recordings(folder, helper.getLevel().registryAccess());
				helper.assertTrue(files.names().isEmpty() && files.put("Same", recording), "not saved");
				Recording again = new Recordings(folder, helper.getLevel().registryAccess()).get("same");
				helper.assertTrue(again != null && again.frames().size() == recording.frames().size() && again.acts().size() == recording.acts().size(), "not the same");
				for (int i = 0; i < again.acts().size(); i++) {
					var one = recording.acts().get(i);
					var other = again.acts().get(i);
					helper.assertTrue(one.tick() == other.tick() && one.kind() == other.kind() && ItemStack.matches(one.item(), other.item()), one + " became " + other);
					helper.assertTrue(one.change() == null ? other.change() == null : one.change().equals(other.change()), one + " became " + other);
				}

				helper.assertTrue(again.frames().stream().map(frame -> frame.keys()).toList().equals(recording.frames().stream().map(frame -> frame.keys()).toList()), "keys");
				try {
					Files.writeString(folder.resolve("broken.json"), "{\"kind\": \"move\", \"facing\": \"east\", \"frames\": [\"1 2\"], \"actions\": []}");
				} catch (IOException e) {
					throw new AssertionError(e);
				}

				helper.assertTrue(files.get("broken") == null && files.problem("broken") != null, "accepted nonsense");
				helper.assertValueEqual(run(helper, "apexbot move teach test_file Writer Written"), 2, "pupils");
				helper.assertTrue(run(helper, "apexbot move list") >= 1 && run(helper, "apexbot move info test_file") == 1, "not listed");
				helper.assertValueEqual(run(helper, "apexbot move use test_file Writer"), 0, "bots that use it without a fight");
				helper.assertValueEqual(run(helper, "apexbot move forget Test_FILE Writer Written"), 2, "bots that forget it");
				helper.assertTrue(actor.moves().names().isEmpty(), "still knows it");
				helper.assertValueEqual(run(helper, "apexbot move teach no_such_move Writer"), 0, "pupils of nothing");
				helper.assertValueEqual(run(helper, "apexbot move delete test_file"), 1, "deleted moves");
				helper.assertTrue(!mod(helper).moves().contains("test_file") && mod(helper).moves().get("test_file") == null, "not deleted");
				recordMove(helper, actor, "nothing", foe);
				record(helper, actor, "cancel");
				helper.assertTrue(!mod(helper).moves().contains("nothing"), "saved nothing");
				remove(actor, foe);
			})
			.thenSucceed();
	}

	/** The Apprentice appears where the player looks, just stands there whatever happens, and leaves with the recording. */
	@GameTest(maxTicks = 200)
	public void practisesOnTheApprentice(final GameTestHelper helper) {
		Vec3 corner = field(helper, 144000, 20);
		ApexBot actor = dummy(helper, "Master", corner.add(5.5, 0, 5.5), "sword");
		ApexBot walker = mod(helper).manager().spawned(dummy(helper, "Plain", corner.add(5.5, 0, 12.5), "sword").body(), false);
		Vec3 beside = corner.add(9.5, 0, 12.5);
		List<Vec3> places = new ArrayList<>();
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				actor.body().controls().look(-90.0F, 30.0F);
				helper.assertValueEqual(run(helper, "execute as Master at @s run apexbot move record test_lesson"), 1, "recording");
				ApexBot apprentice = mod(helper).manager().get("Apprentice");
				helper.assertTrue(apprentice != null && !apprentice.hasBrain(), "no Apprentice");
				helper.assertTrue(apprentice.body().player().position().distanceTo(actor.body().player().position()) < 6.0, "too far away");
				places.add(apprentice.body().player().position());
				for (ApexBot bot : List.of(apprentice, walker)) {
					bot.body().player().hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(actor.body().player()), 15.0F);
				}

				// It heals quickly, so look at once
				helper.assertTrue(walker.body().player().getHealth() < 20.0F, "the plain bot was not hurt");
				helper.assertValueEqual(run(helper, "apexbot start Apprentice Master"), 0, "fights of a bot without a brain");
				helper.assertValueEqual(run(helper, "apexbot difficulty hard Plain"), 0, "difficulties");
				helper.assertValueEqual(run(helper, "apexbot combat_mode mace Plain"), 0, "combat modes");
				helper.assertValueEqual(run(helper, "apexbot gamerule eating false Plain"), 0, "gamerules");
				helper.assertValueEqual(run(helper, "apexbot stats Plain"), 1, "stats");
				helper.assertValueEqual(run(helper, "apexbot stop Plain"), 0, "bots that stop fighting");
				helper.assertValueEqual(run(helper, "apexbot kill Plain"), 0, "bots removed");
				helper.assertValueEqual(run(helper, "kit give sword Plain"), 1, "/kit");
			})
			.thenExecuteAfter(40, () -> {
				ApexBot apprentice = mod(helper).manager().get("Apprentice");
				helper.assertTrue(apprentice.body().player().getHealth() == 20.0F, "the Apprentice was hurt");
				helper.assertTrue(apprentice.targets().isEmpty() && walker.targets().isEmpty() && !walker.isFighting(), "wants revenge");
				double pushed = apprentice.body().player().position().distanceTo(places.getFirst());
				helper.assertTrue(pushed > 0.3 && pushed < 3.0, "the hit pushed it " + pushed + " blocks");
				places.clear();
				for (ApexBot bot : List.of(apprentice, walker)) {
					Vec3 pos = bot.body().player().position();
					places.add(pos);
					helper.getLevel().explode(null, pos.x - 1.0, pos.y, pos.z, 1.5F, Level.ExplosionInteraction.NONE);
				}
			})
			.thenExecuteAfter(20, () -> {
				double apprenticePushed = mod(helper).bodies().get("Apprentice").player().position().distanceTo(places.get(0));
				double walkerPushed = walker.body().player().position().distanceTo(places.get(1));
				helper.assertTrue(apprenticePushed < 0.05 && walkerPushed > 0.3, "explosions pushed them " + apprenticePushed + " and " + walkerPushed + " blocks");
				helper.assertValueEqual(run(helper, String.format(java.util.Locale.ROOT, "bot go %.1f %.1f %.1f Plain", beside.x, beside.y, beside.z)), 1, "bots that go");
			})
			.thenWaitUntil(() -> helper.assertTrue(walker.body().player().position().distanceTo(beside) < 1.0, "not there yet"))
			.thenExecute(() -> {
				helper.assertValueEqual(run(helper, "execute as Master run apexbot move record cancel"), 1, "cancelled");
				helper.assertTrue(mod(helper).bodies().get("Apprentice") == null, "the Apprentice is still there");
				helper.assertTrue(mod(helper).manager().saveSettings().get("Plain").get("brain").getAsBoolean() == false, "not saved");
				remove(actor, walker);
				helper.assertTrue(!mod(helper).manager().saveSettings().containsKey("Plain") || !mod(helper).manager().saveSettings().get("Plain").has("brain"), "stays without a brain for good");
			})
			.thenSucceed();
	}
}
