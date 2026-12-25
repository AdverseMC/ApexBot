package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.log;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;
import static dev.apexbot.test.CrystalGameTest.ground;
import static dev.apexbot.test.CrystalGameTest.open;
import static dev.apexbot.test.CrystalGameTest.tank;
import static dev.apexbot.test.MinecartGameTest.clear;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import dev.apexbot.kit.Kit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.minecart.MinecartTNT;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Combat mode auto: the right mode for the items, and all of them in turn if there are items for all. */
public final class AutoModeGameTest {
	private enum Style {
		MELEE, MACE, CRYSTAL, MINECART
	}

	/** @param mode of the attacker at that moment */
	private record Hit(long at, Style style, float damage, String mode) {
		/** Not something left over from the mode before, such as a minecart that a crystal sets off. */
		private boolean isOfItsMode() {
			return switch (this.mode) {
				case "mace" -> this.style == Style.MACE || this.style == Style.MELEE;
				case "cpvp" -> this.style == Style.CRYSTAL || this.style == Style.MELEE;
				case "tnt_minecart" -> this.style == Style.MINECART || this.style == Style.MELEE;
				default -> this.style == Style.MELEE;
			};
		}
	}

	/** What happened to each victim. */
	private static final Map<UUID, List<Hit>> HITS = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			Style style = styleOf(source);
			if (style != null && source.getEntity() != entity && !blocked) {
				HITS.computeIfAbsent(entity.getUUID(), id -> new ArrayList<>()).add(new Hit(entity.level().getGameTime(), style, taken, modeOf(entity)));
			}
		});
	}

	private static @Nullable Style styleOf(final DamageSource source) {
		if (source.is(DamageTypes.MACE_SMASH)) {
			return Style.MACE;
		}

		if (source.is(DamageTypes.PLAYER_ATTACK)) {
			return Style.MELEE;
		}

		if (source.is(DamageTypes.BAD_RESPAWN_POINT)) {
			return Style.CRYSTAL;
		}

		return !source.is(DamageTypeTags.IS_EXPLOSION) ? null : source.getDirectEntity() instanceof MinecartTNT ? Style.MINECART : Style.CRYSTAL;
	}

	/** Who fights whom, by victim. The game does not say who blew up an anchor. */
	private static final Map<UUID, ApexBot> ATTACKERS = new HashMap<>();

	private static String modeOf(final LivingEntity victim) {
		ApexBot attacker = ATTACKERS.get(victim.getUUID());
		return attacker == null ? "" : attacker.mode().id();
	}

	private static List<Hit> hitsOn(final ApexBot victim) {
		return HITS.getOrDefault(victim.body().uuid(), List.of());
	}

	/** Something for every mode, out of the script's kits. */
	static void giveEverything(final GameTestHelper helper, final ApexBot bot) {
		SavingGameTest.installKits();
		Inventory items = items(bot);
		mod(helper).kits().get("Mace").giveTo(bot.body().player());
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			items.setItem(slot, ItemStack.EMPTY);
		}

		items.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.SHIELD));
		List<Item> once = List.of(
			Items.MACE, Items.NETHERITE_SWORD, Items.NETHERITE_AXE, Items.NETHERITE_SPEAR, Items.ELYTRA, Items.FIREWORK_ROCKET, Items.GOLDEN_APPLE, Items.WATER_BUCKET, Items.END_CRYSTAL,
			Items.RESPAWN_ANCHOR
		);
		once.forEach(item -> items.add(fromKits(helper, item)));
		items.add(fromKit(helper, "tnt_minecart", Items.BOW));
		items.add(new ItemStack(Items.ARROW, 64));
		items.add(new ItemStack(Items.RAIL, 64));
		items.add(new ItemStack(Items.OBSIDIAN, 64));
		items.add(new ItemStack(Items.GLOWSTONE, 64));
		items.add(new ItemStack(Items.WIND_CHARGE, 64));
		items.add(new ItemStack(Items.ENDER_PEARL, 16));
		for (int i = 0; i < 11; i++) {
			items.add(new ItemStack(Items.TNT_MINECART));
		}

		while (items.getFreeSlot() >= 0) {
			items.setItem(items.getFreeSlot(), new ItemStack(Items.TOTEM_OF_UNDYING));
		}

		bot.onItemsChanged();
	}

	private static ItemStack fromKits(final GameTestHelper helper, final Item item) {
		for (String kit : List.of("Mace", "CPVP", "diamond_smp", "tnt_minecart")) {
			ItemStack found = fromKit(helper, kit, item);
			if (!found.isEmpty()) {
				return found;
			}
		}

		throw helper.assertionException("no kit has " + item);
	}

	private static ItemStack fromKit(final GameTestHelper helper, final String name, final Item item) {
		Kit kit = mod(helper).kits().get(name);
		return kit.items().stream().filter(stack -> stack.is(item)).findFirst().orElse(ItemStack.EMPTY).copy();
	}

	// ---- The right mode ----

	@GameTest(maxTicks = 100)
	public void choosesTheModeByItsItems(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 7000, 12);
		ApexBot bot = spawn(helper, "AutoChooser", corner.add(6.5, 0, 6.5), "", "medium");
		helper.assertValueEqual(bot.modeLabel(), "auto (sword)", "mode without items");
		Map<String, String> expected = Map.of("CPVP", "cpvp", "Mace", "mace", "diamond_smp", "diamond_smp", "sword", "sword", "tnt_minecart", "tnt_minecart");
		expected.forEach((kit, mode) -> {
			run(helper, "kit give " + kit + " AutoChooser");
			helper.assertValueEqual(bot.modeLabel(), "auto (" + mode + ")", "mode with the kit " + kit);
			// The name of a kit means nothing
			mod(helper).kits().put("autotest", mod(helper).kits().get(kit));
			run(helper, "kit give " + (kit.equals("sword") ? "CPVP" : "sword") + " AutoChooser");
			run(helper, "kit give autotest AutoChooser");
			helper.assertValueEqual(bot.modeLabel(), "auto (" + mode + ")", "mode with a renamed kit " + kit);
		});
		run(helper, "kit delete autotest");

		helper.assertValueEqual(run(helper, "apexbot combat_mode mace AutoChooser"), 1, "combat_mode mace");
		run(helper, "kit give CPVP AutoChooser");
		helper.assertValueEqual(bot.modeLabel(), "mace", "a mode somebody chose stays");
		helper.assertValueEqual(run(helper, "apexbot combat_mode AUTO AutoChooser"), 1, "combat_mode auto");
		helper.assertValueEqual(bot.modeLabel(), "auto (cpvp)", "back to auto");

		// Half of what a mode needs is not enough
		clear(bot, Items.RESPAWN_ANCHOR);
		clear(bot, Items.OBSIDIAN);
		bot.onItemsChanged();
		helper.assertTrue(!bot.mode().id().equals("cpvp"), "crystals without obsidian");
		giveEverything(helper, bot);
		helper.assertValueEqual(bot.modeLabel(), "auto (tnt_minecart)", "with everything");
		remove(bot);
		helper.succeed();
	}

	@GameTest(maxTicks = 700)
	public void switchesWhenItRunsOut(final GameTestHelper helper) {
		Vec3 corner = ground(helper, 3000, 30);
		ApexBot target = tank(helper, "RunOutT", corner.add(19.5, 0, 15.5));
		ApexBot bot = spawn(helper, "RunOut", corner.add(12.5, 0, 15.5), "CPVP", "medium");
		ApexBot locked = spawn(helper, "RunOutLocked", arena(helper, 7300, 6).add(3.5, 0, 3.5), "CPVP", "medium");
		run(helper, "apexbot combat_mode cpvp RunOutLocked");
		run(helper, "apexbot start RunOut RunOutT");
		long[] emptyAt = {0L};
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(hitsOn(target).stream().anyMatch(hit -> hit.style == Style.CRYSTAL), "no explosion"))
			.thenExecute(() -> {
				for (ApexBot each : List.of(bot, locked)) {
					clear(each, Items.END_CRYSTAL);
					clear(each, Items.RESPAWN_ANCHOR);
				}

				emptyAt[0] = helper.getLevel().getGameTime();
			})
			.thenWaitUntil(() -> helper.assertTrue(!bot.mode().id().equals("cpvp"), "still " + bot.describe().getString()))
			.thenExecute(() -> {
				long after = helper.getLevel().getGameTime() - emptyAt[0];
				log("ran out of crystals: %s after %d ticks", bot.modeLabel(), after);
				helper.assertTrue(after >= 40, "gave up after only " + after + " ticks");
				HITS.remove(target.body().uuid());
			})
			.thenWaitUntil(() -> helper.assertTrue(hitsOn(target).stream().anyMatch(hit -> hit.style == Style.MELEE), "does not use its sword: " + bot.describe().getString()))
			.thenExecute(() -> {
				helper.assertValueEqual(locked.mode().id(), "cpvp", "the mode somebody chose");
				remove(bot, locked, target);
			})
			.thenSucceed();
	}

	// ---- Several modes in one fight ----

	/** Also how far apart the big hits are: nobody should die within a moment of two at once. */
	@GameTest(maxTicks = 2600)
	public void usesEverythingInOneFight(final GameTestHelper helper) {
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		List<StringBuilder> turns = new ArrayList<>();
		for (String difficulty : mod(helper).manager().profiles().difficulties()) {
			Vec3 corner = open(helper, 130000 + 400 * bots.size());
			targets.add(tank(helper, "AllT_" + difficulty, corner.add(24.5, 0, 20.5)));
			ApexBot bot = spawn(helper, "All_" + difficulty, corner.add(12.5, 0, 20.5), "", difficulty);
			giveEverything(helper, bot);
			run(helper, "apexbot start " + bot.name() + " AllT_" + difficulty);
			ATTACKERS.put(targets.getLast().body().uuid(), bot);
			bots.add(bot);
			turns.add(new StringBuilder(bot.mode().id()));
		}

		String[] last = bots.stream().map(bot -> bot.mode().id()).toArray(String[]::new);
		helper.startSequence()
			.thenExecuteFor(2400, () -> {
				for (int i = 0; i < bots.size(); i++) {
					targets.get(i).body().player().setHealth(1024.0F);
					bots.get(i).body().player().setHealth(20.0F);
					String mode = bots.get(i).mode().id();
					if (!mode.equals(last[i])) {
						last[i] = mode;
						turns.get(i).append(" > ").append(mode);
					}
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < bots.size(); i++) {
					ApexBot bot = bots.get(i);
					Map<Style, Integer> count = new EnumMap<>(Style.class);
					long closest = Long.MAX_VALUE;
					Hit previous = null;
					for (Hit hit : hitsOn(targets.get(i))) {
						count.merge(hit.style, 1, Integer::sum);
						if (hit.damage >= 6.0F) {
							closest = previous != null && previous.style != hit.style ? Math.min(closest, hit.at - previous.at) : closest;
							previous = hit;
						}
					}

					log("everything on %s: %s, big hits of different kinds at least %d ticks apart, turns: %s", bot.difficulty(), count, closest, turns.get(i));
				}

				for (int i = 0; i < bots.size(); i++) {
					for (Style style : Style.values()) {
						helper.assertTrue(hitsOn(targets.get(i)).stream().anyMatch(hit -> hit.style == style), bots.get(i).difficulty() + " never hit with " + style);
					}
				}

				for (int i = 0; i < bots.size(); i++) {
					Hit previous = null;
					for (Hit hit : hitsOn(targets.get(i))) {
						if (hit.damage >= 6.0F) {
							boolean switched = previous != null && !previous.mode.equals(hit.mode);
							helper.assertTrue(!switched || !hit.isOfItsMode() || hit.at - previous.at >= 10, bots.get(i).difficulty() + ": " + previous + ", then " + hit);
							previous = hit;
						}
					}
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	// ---- The spear ----

	/** Up with a wind charge, towards the target with the spear, down with the mace. */
	@GameTest(maxTicks = 300)
	public void lungesWithTheSpear(final GameTestHelper helper) {
		double[] distances = {8.5, 10.5, 12.5};
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> targets = new ArrayList<>();
		for (double distance : distances) {
			Vec3 corner = arena(helper, 7100 + 50 * bots.size(), 40);
			ApexBot target = dummy(helper, "LungeT" + bots.size(), corner.add(10.5 + distance, 0, 20.5), "sword");
			ServerPlayer player = target.body().player();
			player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
			player.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			player.setHealth(1024.0F);
			ApexBot bot = spawn(helper, "Lunger" + bots.size(), corner.add(10.5, 0, 20.5), "Mace", "medium");
			bot.rules().set(Gamerule.POTION_USE, false);
			clear(bot, Items.ELYTRA);
			bots.add(bot);
			targets.add(target);
		}

		boolean[] ready = {false};
		boolean[] stabbed = new boolean[distances.length];
		double[] speed = new double[distances.length];
		double[] height = new double[distances.length];
		helper.onEachTick(() -> {
			for (int i = 0; ready[0] && i < distances.length; i++) {
				ServerPlayer player = bots.get(i).body().player();
				if (hitsOn(targets.get(i)).isEmpty()) {
					stabbed[i] |= !player.onGround() && items(bots.get(i)).getSelectedItem().is(Items.NETHERITE_SPEAR);
					speed[i] = Math.max(speed[i], player.getKnownMovement().horizontalDistance());
					height[i] = Math.max(height[i], player.getY() - targets.get(i).body().player().getY());
				}
			}
		});
		helper.startSequence()
			// Until they have sorted their hotbars
			.thenExecuteAfter(25, () -> {
				ready[0] = true;
				for (int i = 0; i < distances.length; i++) {
					run(helper, "apexbot start Lunger" + i + " LungeT" + i);
				}
			})
			.thenWaitUntil(() -> {
				for (int i = 0; i < distances.length; i++) {
					helper.assertTrue(!hitsOn(targets.get(i)).isEmpty(), "from " + distances[i] + " blocks: speed " + speed[i] + ", " + bots.get(i).describe().getString());
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < distances.length; i++) {
					Hit first = hitsOn(targets.get(i)).getFirst();
					log("lunge from %.1f blocks: %.1f high, %.2f blocks per tick, first hit %s", distances[i], height[i], speed[i], first);
					helper.assertTrue(stabbed[i] && speed[i] > 0.6, "no lunge from " + distances[i] + " blocks, speed " + speed[i]);
					helper.assertTrue(first.style == Style.MACE, "hit with " + first);
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(targets.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}
}
