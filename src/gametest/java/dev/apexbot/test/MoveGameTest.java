package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.teach.Recording;
import dev.apexbot.teach.Recordings;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Two long moves that a real player recorded in a real game. They only work if the bot adapts them, and recovers from mistakes. */
public final class MoveGameTest {
	private static final int CHEST = 38;
	private static final double[] DISTANCES = {4.0, 6.0, 8.0, 12.0};
	/** What hit somebody, one text and one number for each hit. */
	private static final Map<UUID, List<Map.Entry<String, Float>>> HITS = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (HITS.containsKey(entity.getUUID())) {
				HITS.get(entity.getUUID()).add(Map.entry(source.getMsgId(), taken));
			}
		});
	}

	private static Recording recorded(final GameTestHelper helper, final String file) {
		try (InputStream in = MoveGameTest.class.getResourceAsStream("/moves/" + file + ".json")) {
			Path folder = Files.createTempDirectory("apexbot-moves");
			Files.copy(in, folder.resolve(file + ".json"));
			return new Recordings(folder, helper.getLevel().registryAccess()).get(file);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** One of everything they used, and enough of what gets used up. */
	private static void equip(final ApexBot bot, final Recording recording, final Item... more) {
		Inventory inventory = items(bot);
		List<ItemStack> kit = new ArrayList<>();
		recording.acts().stream().map(act -> act.item()).filter(item -> !item.isEmpty()).forEach(item -> {
			if (kit.stream().noneMatch(known -> ItemStack.isSameItem(known, item))) {
				kit.add(item.copyWithCount(item.getMaxStackSize()));
				kit.getLast().remove(DataComponents.DAMAGE);
			}
		});
		for (Item item : more) {
			kit.add(new ItemStack(item, item.getDefaultMaxStackSize()));
		}

		int slot = 0;
		for (ItemStack item : kit) {
			if (item.is(Items.NETHERITE_CHESTPLATE)) {
				inventory.setItem(CHEST, item);
			} else if (item.is(Items.TOTEM_OF_UNDYING)) {
				inventory.setItem(Inventory.SLOT_OFFHAND, item);
			} else {
				inventory.setItem(slot++, item);
			}
		}
	}

	private static void toughen(final ApexBot bot) {
		bot.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		bot.body().player().setHealth(1024.0F);
	}

	private interface Place {
		Vec3 of(int index);
	}

	private interface Check {
		/** @return whether it went as it should */
		boolean test(ApexBot bot, List<Map.Entry<String, Float>> hits);
	}

	private static void perform(final GameTestHelper helper, final String move, final Place place, final String prefix, final Check check, final Item... more) {
		Recording recording = recorded(helper, move);
		String name = "user_" + move;
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> victims = new ArrayList<>();
		Map<ApexBot, List<Map.Entry<String, Float>>> results = new HashMap<>();
		helper.startSequence()
			.thenExecuteAfter(5, () -> {
				helper.assertTrue(mod(helper).moves().put(name, recording), "not saved");
				log("%s: %s", move, mod(helper).manager().moveBook().describe(name));
				for (int i = 0; i < 2 * DISTANCES.length; i++) {
					Vec3 at = place.of(i);
					ApexBot bot = spawn(helper, prefix + "P" + i, at, "", i % 4 < 2 ? "extreme" : "hard");
					ApexBot victim = dummy(helper, prefix + "V" + i, at.add(DISTANCES[i / 2], 0, 0), "");
					toughen(bot);
					toughen(victim);
					equip(bot, recording, more);
					// So that everything else it does cannot be mistaken for the move
					run(helper, "apexbot combat_mode sword " + bot.name());
					HITS.put(victim.body().uuid(), new ArrayList<>());
					bots.add(bot);
					victims.add(victim);
					if (i % 2 == 1) {
						helper.onEachTick(() -> {
							if (helper.getTick() % 24 == 0 && victim.body().isSpawned()) {
								run(helper, "bot keys " + victim.name() + (helper.getTick() % 48 == 0 ? " left" : " right"));
							}
						});
					}

					AABB around = AABB.ofSize(at, 100, 40, 100);
					helper.onEachTick(() -> helper.getLevel().getEntitiesOfClass(Mob.class, around).forEach(Mob::discard));
				}
			})
			.thenExecuteAfter(10, () -> {
				for (int i = 0; i < bots.size(); i++) {
					run(helper, "apexbot start " + bots.get(i).name() + " " + victims.get(i).name());
					helper.assertValueEqual(run(helper, "apexbot move use " + name + " " + bots.get(i).name()), 1, "bots to use it");
				}
			})
			.thenWaitUntil(() -> {
				for (int i = 0; i < bots.size(); i++) {
					ApexBot bot = bots.get(i);
					if (!results.containsKey(bot) && !bot.moves().isRunning() && !bot.moves().success(name).startsWith("not used")
						&& !bot.moves().success(name).contains("of 0")) {
						results.put(bot, List.copyOf(HITS.get(victims.get(i).body().uuid())));
						log(
							"%s from %.0f, victim %s, %s: %s, tick %d, %s, %s", move, DISTANCES[i / 2], i % 2 == 0 ? "stands" : "walks", bot.difficulty(), bot.moves().success(name), helper.getTick(),
							results.get(bot).stream().map(hit -> hit.getKey() + " %.1f".formatted(hit.getValue())).toList(),
							bot.describe().getString().lines().filter(line -> line.contains("Taught")).findFirst().orElse("")
						);
						run(helper, "apexbot stop " + bot.name());
					}
				}

				helper.assertTrue(results.size() == bots.size(), results.size() + " of " + bots.size() + " are done");
			})
			.thenExecute(() -> {
				long good = results.entrySet().stream().filter(result -> check.test(result.getKey(), result.getValue())).count();
				log("%s: %d of %d as they should", move, good, bots.size());
				mod(helper).moves().remove(name);
				remove(bots.toArray(ApexBot[]::new));
				remove(victims.toArray(ApexBot[]::new));
				helper.assertTrue(good >= bots.size() - 1, move + " went well only " + good + " of " + bots.size() + " times");
			})
			.thenSucceed();
	}

	/** Five times away with elytra and firework, and back at the opponent with the spear held. */
	@GameTest(maxTicks = 1600)
	public void chargesWithASpear(final GameTestHelper helper) {
		perform(
			helper, "spear", i -> new Vec3(142000.5 + 90 * i, 4, 7000.5), "Spear",
			(bot, hits) -> hits.stream().filter(hit -> hit.getValue() > 8.0F).count() >= 3 && items(bot).getItem(CHEST).is(Items.NETHERITE_CHESTPLATE)
		);
	}

	/** A TNT minecart, set off by an arrow that is already in the air, and then a respawn anchor. */
	@GameTest(maxTicks = 1200)
	public void shootsACartAndBlowsUpAnAnchor(final GameTestHelper helper) {
		perform(
			helper, "tnt_cpvp", i -> CrystalGameTest.ground(helper, 143000 + 50 * i, 40).add(12.5, 0, 20.5), "Cart",
			(bot, hits) -> hits.stream().anyMatch(hit -> hit.getKey().startsWith("explosion")) && hits.stream().anyMatch(hit -> hit.getKey().startsWith("badRespawnPoint")),
			Items.ARROW
		);
	}
}
