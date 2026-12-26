package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.items;
import static dev.apexbot.test.CombatGameTest.keepMode;
import static dev.apexbot.test.CombatGameTest.remove;
import static dev.apexbot.test.CombatGameTest.run;
import static dev.apexbot.test.CombatGameTest.spawn;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.BotState;
import dev.apexbot.config.Config;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import dev.apexbot.config.Tuning;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Whatever players choose on the settings screen, a bot has to go on fighting. Bots fight with every option of their mode at its
 * lowest, middle and highest, as easy and as extreme bots, with all options at one end, and with random mixtures. These are many
 * fights, so set {@code APEXBOT_PART} to {@code 1/4} for the first quarter of them, and so on.
 */
public final class OptionsGameTest {
	private static final int TICKS = 600;
	private static final int MIXTURES = 16;
	private static final String[] PART = System.getenv().getOrDefault("APEXBOT_PART", "1/1").split("/");
	private static final String EVERYTHING = "everything";
	private static final String MIXTURE = "mixture";

	/** What an enemy took, and how often the bot took off with its elytra for that. */
	private static final class Taken {
		private int hits;
		private int crits;
		private int smashes;
		private int explosions;
		private int anchors;
		private double damage;
		private int flights;
		private boolean isUp;

		private void watch(final ServerPlayer attacker) {
			this.flights += attacker.isFallFlying() && !this.isUp ? 1 : 0;
			this.isUp = attacker.isFallFlying() || this.isUp && !attacker.onGround();
		}

		private int all() {
			return this.hits + this.smashes + this.explosions + this.anchors;
		}
	}

	private static final Map<UUID, Taken> TAKEN = new HashMap<>();

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			Taken victim = TAKEN.get(entity.getUUID());
			if (victim == null || source.getEntity() == entity) {
				return;
			}

			victim.damage += taken;
			if (source.is(DamageTypes.MACE_SMASH)) {
				victim.smashes++;
			} else if (source.is(DamageTypes.PLAYER_ATTACK)) {
				victim.hits++;
				// Like in CombatGameTest, for a diamond sword
				victim.crits += source.getEntity() instanceof ServerPlayer attacker && dealt > (attacker.hasEffect(MobEffects.STRENGTH) ? 20.0F : 12.0F) ? 1 : 0;
			} else if (source.is(DamageTypes.BAD_RESPAWN_POINT)) {
				victim.anchors++;
			} else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
				victim.explosions++;
			}
		});
	}

	/** One bot with these options, against an enemy who fights back without explosives, and never dies. */
	private record Trial(String option, String position, String level, Tuning tuning, ApexBot bot, ApexBot enemy) {
		private Taken taken() {
			return TAKEN.get(this.enemy.body().uuid());
		}
	}

	// ---- Using options without changing them for all other tests ----

	private static ConfigEditor editor() {
		try {
			return new ConfigEditor(Files.createTempDirectory("apexbot-options"));
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	/** Through the file, as the mod does it. */
	private static Tuning tuning(final GameTestHelper helper, final String mode, final String level, final Map<String, String> options) {
		try {
			Path folder = Files.createTempDirectory("apexbot-options");
			StringBuilder json = new StringBuilder();
			options.forEach((name, value) -> json.append(json.isEmpty() ? "" : ", ").append('"').append(name).append("\": ").append(value));
			Files.writeString(folder.resolve("config.json"), "{\"tuning\": {\"" + mode + "\": {\"" + level + "\": {" + json + "}}}}");
			Config config = new Config(folder);
			helper.assertTrue(config.problems().isEmpty(), "problems: " + config.problems());
			return config.profiles().get(mode, level);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static void use(final ApexBot bot, final Tuning tuning) {
		try {
			Field field = ApexBot.class.getDeclaredField("tuning");
			field.setAccessible(true);
			field.set(bot, tuning);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static List<SettingInfo> options(final ConfigEditor editor, final String mode) {
		return editor.settings().stream().filter(setting -> !setting.isForServer() && (setting.isGlobal() || setting.belongsTo(new Place(mode, ConfigEditor.ALL)))).toList();
	}

	/** @param position 0 is the lowest, 1 the highest */
	private static String at(final ConfigEditor editor, final SettingInfo option, final double position) {
		return option.isSwitch() ? String.valueOf(position >= 0.5) : option.slider(editor.defaults(option, Place.EVERYWHERE).values()).value(position);
	}

	static void log(final String format, final Object... values) {
		System.out.printf(Locale.ROOT, "[options] " + format + "%n", values);
	}

	// ---- Every option, in a fight ----

	private void fights(final GameTestHelper helper, final String mode, final String kit, final int x) {
		ConfigEditor editor = editor();
		List<Trial> trials = new ArrayList<>();
		List<SettingInfo> options = options(editor, mode);
		int parts = Integer.parseInt(PART[1]);
		int part = Integer.parseInt(PART[0]) - 1;
		for (String level : List.of("easy", "extreme")) {
			for (int i = part; i < options.size(); i += parts) {
				SettingInfo option = options.get(i);
				for (double position : option.isDial() ? new double[] {0.0, 0.5, 1.0} : new double[] {0.0, 1.0}) {
					trials.add(this.trial(helper, mode, kit, x, trials.size(), option.name(), level, Map.of(option.name(), at(editor, option, position)), position));
				}
			}

			for (double position : part == 0 ? new double[] {0.0, 1.0} : new double[0]) {
				Map<String, String> all = new LinkedHashMap<>();
				options.forEach(option -> all.put(option.name(), at(editor, option, position)));
				trials.add(this.trial(helper, mode, kit, x, trials.size(), EVERYTHING, level, all, position));
			}
		}

		Random random = new Random(mode.hashCode());
		for (int i = 0; i < MIXTURES; i++) {
			Map<String, String> mixed = new LinkedHashMap<>();
			options.forEach(option -> mixed.put(option.name(), at(editor, option, random.nextDouble())));
			if (i % parts != part) {
				continue;
			}

			trials.add(this.trial(helper, mode, kit, x, trials.size(), MIXTURE, "medium", mixed, i));
			log("%s mixture %d: %s", mode, i, mixed);
		}

		helper.startSequence()
			.thenExecuteFor(TICKS, () -> {
				for (Trial trial : trials) {
					// Gets into every kind of trouble, but does not die of it
					if (trial.bot.body().player().getHealth() < 4.0F) {
						trial.bot.body().player().setHealth(20.0F);
					}

					trial.enemy.body().player().setHealth(1024.0F);
					trial.taken().watch(trial.bot.body().player());
				}
			})
			.thenExecute(() -> {
				List<String> broken = new ArrayList<>();
				for (Trial trial : trials) {
					Taken taken = trial.taken();
					String line = String.format(Locale.ROOT, "%s %s, %s at %s: %d hits, %d critical, %d smashes from %d flights, %d explosions, %d anchors, damage %.0f%s", mode, trial.level, trial.option, trial.position,
						taken.hits, taken.crits, taken.smashes, taken.flights, taken.explosions, taken.anchors, taken.damage, trial.bot.body().isSpawned() ? "" : " (died)");
					log("%s", line);
					// On easy, a few hits in this time are normal, or just the fire of an anchor
					if (taken.all() < 1 && taken.damage <= 0.0) {
						broken.add(line + "\n" + trial.bot.describe().getString());
					}
				}

				switch (mode) {
					case "mace" -> {
						this.checkFaster(helper, trials, "elytra_mace_speed", taken -> taken.flights);
						this.checkFaster(helper, trials, "attack_speed", taken -> taken.hits);
					}
					case "cpvp" -> {
						this.checkFaster(helper, trials, "crystal_speed", taken -> taken.explosions);
						this.checkFaster(helper, trials, "anchor_speed", taken -> taken.anchors);
					}
					case "tnt_minecart" -> this.checkFaster(helper, trials, "minecart_speed", taken -> taken.explosions);
					default -> {
						this.checkFaster(helper, trials, "attack_speed", taken -> taken.hits);
						this.checkFaster(helper, trials, "critical_hits", taken -> taken.crits);
					}
				}

				trials.forEach(trial -> remove(trial.bot, trial.enemy));
				helper.assertTrue(broken.isEmpty(), "never attacked:\n" + String.join("\n", broken));
			})
			.thenSucceed();
	}

	private Trial trial(
		final GameTestHelper helper, final String mode, final String kit, final int x, final int index, final String option, final String level, final Map<String, String> options, final double position
	) {
		String name = mode.substring(0, 2) + index;
		boolean explosive = mode.equals("cpvp") || mode.equals("tnt_minecart");
		Vec3 corner = explosive ? CrystalGameTest.open(helper, x + index * 300) : CombatGameTest.walledArena(helper, x + index * 100, mode.equals("mace") ? 50 : 30);
		ApexBot enemy = spawn(helper, "E_" + name, corner.add(22.5, 0, 15.5), "diamond_smp", "medium");
		enemy.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		ApexBot bot = spawn(helper, "B_" + name, corner.add(14.5, 0, 15.5), kit, level);
		keepMode(helper, bot);
		helper.assertValueEqual(bot.mode().id(), mode, "mode");
		Tuning tuning = tuning(helper, mode, level, options);
		use(bot, tuning);
		TAKEN.put(enemy.body().uuid(), new Taken());
		run(helper, "apexbot start " + bot.name() + " " + enemy.name());
		run(helper, "apexbot start " + enemy.name() + " " + bot.name());
		return new Trial(option, String.valueOf(option.equals(MIXTURE) ? (Object)(int)position : options.getOrDefault(option, position == 0.0 ? "the lowest" : "the highest")), level, tuning, bot, enemy);
	}

	private void checkFaster(final GameTestHelper helper, final List<Trial> trials, final String option, final ToIntFunction<Taken> count) {
		int[] sums = {0, 0};
		trials.stream().filter(trial -> trial.option.equals(option)).forEach(trial -> {
			if (trial.position.equals("0")) {
				sums[0] += count.applyAsInt(trial.taken());
			} else if (trial.position.equals("100")) {
				sums[1] += count.applyAsInt(trial.taken());
			}
		});
		if (trials.stream().noneMatch(trial -> trial.option.equals(option))) {
			// In another part
			return;
		}

		log("%s: %d at 0, %d at 100", option, sums[0], sums[1]);
		helper.assertTrue(sums[1] > sums[0], option + " makes no difference: " + sums[0] + " at 0, " + sums[1] + " at 100");
	}

	@GameTest(maxTicks = 1000)
	public void diamondSmpBotsFightWithAnyOptions(final GameTestHelper helper) {
		this.fights(helper, "diamond_smp", "diamond_smp", 200000);
	}

	@GameTest(maxTicks = 1000)
	public void swordBotsFightWithAnyOptions(final GameTestHelper helper) {
		this.fights(helper, "sword", "sword", 220000);
	}

	@GameTest(maxTicks = 1000)
	public void maceBotsFightWithAnyOptions(final GameTestHelper helper) {
		this.fights(helper, "mace", "mace", 240000);
	}

	@GameTest(maxTicks = 1000)
	public void crystalBotsFightWithAnyOptions(final GameTestHelper helper) {
		this.fights(helper, "cpvp", "CPVP", 300000);
	}

	@GameTest(maxTicks = 1000)
	public void minecartBotsFightWithAnyOptions(final GameTestHelper helper) {
		this.fights(helper, "tnt_minecart", "tnt_minecart", 350000);
	}

	// ---- What fights do not show ----

	/** Until all three are thrown. How long they fall depends on whether the bot is jumping. */
	@GameTest(maxTicks = 1500)
	public void repotSpeedChangesHowFastPotionsAreThrown(final GameTestHelper helper) {
		int[] positions = {0, 25, 50, 75, 100};
		List<ApexBot> bots = new ArrayList<>();
		List<ApexBot> enemies = new ArrayList<>();
		for (int position : positions) {
			Vec3 corner = CombatGameTest.arena(helper, 400000 + position * 10, 40);
			ApexBot enemy = dummy(helper, "RepotE" + position, corner.add(38.5, 0, 20.5), "sword");
			// Whoever wins stops throwing
			enemy.body().player().getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
			enemy.body().player().setHealth(1024.0F);
			enemies.add(enemy);
			ApexBot bot = spawn(helper, "Repot" + position, corner.add(4.5, 0, 20.5), "diamond_smp", "medium");
			use(bot, tuning(helper, "diamond_smp", "medium", Map.of("repot_speed", String.valueOf(position), "refill_speed", "0")));
			run(helper, "apexbot start " + bot.name() + " RepotE" + position);
			bots.add(bot);
		}

		int[] took = new int[positions.length];
		boolean[] worked = new boolean[positions.length];
		int[] ticks = {0};
		helper.onEachTick(() -> {
			ticks[0]++;
			for (int i = 0; i < took.length; i++) {
				ServerPlayer player = bots.get(i).body().player();
				if (took[i] == 0 && player.getStats().getValue(Stats.ITEM_USED.get(Items.SPLASH_POTION)) >= 3) {
					took[i] = ticks[0];
				}

				worked[i] |= player.hasEffect(MobEffects.STRENGTH) && player.hasEffect(MobEffects.SPEED) && player.hasEffect(MobEffects.FIRE_RESISTANCE);
			}
		});
		helper.startSequence()
			.thenWaitUntil(() -> {
				for (int i = 0; i < took.length; i++) {
					ServerPlayer player = bots.get(i).body().player();
					helper.assertTrue(took[i] > 0 && worked[i], "not all effects at repot speed " + positions[i] + ": " + player.getActiveEffects() + "\n" + bots.get(i).describe().getString());
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < took.length; i++) {
					log("repot speed %d: all thrown after %d ticks", positions[i], took[i]);
					helper.assertTrue(i == 0 || took[i] < took[i - 1], "not faster than with less");
				}

				remove(bots.toArray(ApexBot[]::new));
				remove(enemies.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}

	/** Armor with some durability left is repaired if that is less than chosen, and then stays on. */
	@GameTest(maxTicks = 1200)
	public void repairsBelowTheChosenDurability(final GameTestHelper helper) {
		int[] thresholds = {0, 5, 20, 35, 50};
		int[] left = {3, 12, 28, 45, 60};
		List<ApexBot> bots = new ArrayList<>();
		List<Boolean> expected = new ArrayList<>();
		for (int threshold : thresholds) {
			Tuning tuning = tuning(helper, "diamond_smp", "medium", Map.of("mending_threshold", String.valueOf(threshold)));
			for (int durability : left) {
				Vec3 corner = CombatGameTest.arena(helper, 410000 + bots.size() * 40, 20);
				ApexBot bot = spawn(helper, "Mend" + threshold + "_" + durability, corner.add(10.5, 0, 10.5), "diamond_smp", "medium");
				use(bot, tuning);
				for (int slot = 36; slot <= 39; slot++) {
					ItemStack piece = items(bot).getItem(slot);
					piece.setDamageValue(piece.getMaxDamage() * (100 - (slot == 38 ? durability : 80)) / 100);
				}

				bots.add(bot);
				expected.add(durability < threshold);
			}
		}

		boolean[] mended = new boolean[bots.size()];
		helper.startSequence()
			.thenExecuteFor(1000, () -> {
				for (int i = 0; i < mended.length; i++) {
					mended[i] |= bots.get(i).state() == BotState.MENDING;
				}
			})
			.thenExecute(() -> {
				for (int i = 0; i < mended.length; i++) {
					ItemStack piece = items(bots.get(i)).getItem(38);
					int now = 100 - 100 * piece.getDamageValue() / Math.max(1, piece.getMaxDamage());
					log("%s: %s, now at %d%%", bots.get(i).name(), mended[i] ? "repaired" : "left alone", now);
					helper.assertValueEqual(mended[i], expected.get(i), bots.get(i).name() + " repairs");
					helper.assertTrue(piece.isDamageableItem() && bots.get(i).state() == BotState.IDLE, bots.get(i).name() + " is not done: " + bots.get(i).state());
				}

				remove(bots.toArray(ApexBot[]::new));
			})
			.thenSucceed();
	}
}
