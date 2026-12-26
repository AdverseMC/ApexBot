package dev.apexbot.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.command.ConfigCommand;
import dev.apexbot.config.Config;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Key;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Profiles;
import dev.apexbot.config.SettingInfo;
import dev.apexbot.config.Tuning;
import dev.apexbot.network.ConfigPackets;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Checks {@code config.json}, and the commands that show what bots are up to. */
public final class ConfigGameTest {
	private static Path folder() throws IOException {
		Path folder = Files.createTempDirectory("apexbot-config");
		folder.toFile().deleteOnExit();
		return folder;
	}

	private static Config with(final Path folder, final String json) throws IOException {
		Files.writeString(folder.resolve("config.json"), json);
		return new Config(folder);
	}

	/** What a command answers. */
	static String run(final GameTestHelper helper, final String command) {
		return answers(helper, command).stream().map(answer -> answer.getString() + "\n").collect(Collectors.joining());
	}

	static List<Component> answers(final GameTestHelper helper, final String command) {
		MinecraftServer server = helper.getLevel().getServer();
		List<Component> answers = new ArrayList<>();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(helper.getLevel()).withSource(new CommandSource() {
			@Override
			public void sendSystemMessage(final Component message) {
				answers.add(message);
			}

			@Override
			public boolean acceptsSuccess() {
				return true;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		}), command);
		return answers;
	}

	/** Fails unless some part of the answer has exactly this text and this color. */
	static void checkColor(final GameTestHelper helper, final List<Component> answers, final String text, final ChatFormatting color) {
		TextColor wanted = TextColor.fromLegacyFormat(color);
		boolean found = answers.stream().anyMatch(answer -> answer.getSiblings().stream().anyMatch(part -> {
			TextColor own = part.getStyle().getColor();
			return part.getString().equals(text) && wanted.equals(own == null ? answer.getStyle().getColor() : own);
		}));
		helper.assertTrue(found, "no " + color.name() + " \"" + text + "\" in " + answers);
	}

	@GameTest
	public void answersAreColored(final GameTestHelper helper) {
		// It may be left over from a run that failed
		answers(helper, "apexbot team delete painted");
		checkColor(helper, answers(helper, "apexbot team create painted"), "painted", ChatFormatting.AQUA);
		List<Component> set = answers(helper, "apexbot gamerule friendly_fire false painted");
		checkColor(helper, set, "friendly_fire", ChatFormatting.AQUA);
		checkColor(helper, set, "false", ChatFormatting.RED);
		checkColor(helper, set, " for team ", ChatFormatting.GREEN);
		List<Component> all = answers(helper, "apexbot gamerule");
		checkColor(helper, all, "Gamerules for all bots and teams:", ChatFormatting.YELLOW);
		checkColor(helper, all, "taught_moves", ChatFormatting.AQUA);
		checkColor(helper, all, "true", ChatFormatting.GREEN);
		checkColor(helper, all, "false", ChatFormatting.RED);
		checkColor(helper, all, "auto", ChatFormatting.YELLOW);
		helper.assertTrue(!all.getFirst().getString().contains("\u00a7"), "color codes in the text itself");
		answers(helper, "apexbot team delete painted");
		helper.succeed();
	}

	@GameTest
	public void theFilesExplainThemselves(final GameTestHelper helper) throws IOException {
		Path folder = folder();
		Config untouched = new Config(folder);
		helper.assertTrue(untouched.problems().isEmpty(), "problems: " + untouched.problems());
		JsonObject defaults = JsonParser.parseString(Files.readString(folder.resolve("config-defaults.json"))).getAsJsonObject();
		helper.assertValueEqual(defaults.getAsJsonObject("tuning").getAsJsonObject("sword").getAsJsonObject("easy").get("attack_speed").getAsInt(), 25, "easy attack speed");
		for (var setting : Config.explanations().entrySet()) {
			helper.assertTrue(setting.getValue().length() > 10, setting.getKey() + " is not explained");
			helper.assertTrue(!untouched.values(setting.getKey()).isEmpty(), setting.getKey() + " has no value");
			helper.assertTrue(defaults.getAsJsonObject("explanations").has(setting.getKey()), setting.getKey() + " is missing from the file");
		}

		// The template, and even a copy of all defaults, change nothing
		Config template = new Config(folder);
		Files.copy(folder.resolve("config-defaults.json"), folder.resolve("copy.json"));
		Config copy = with(folder, Files.readString(folder.resolve("copy.json")));
		helper.assertTrue(template.problems().isEmpty() && copy.problems().isEmpty(), "problems: " + template.problems() + copy.problems());
		for (String setting : Config.explanations().keySet()) {
			helper.assertValueEqual(template.values(setting), untouched.values(setting), setting + " with the template");
			helper.assertValueEqual(copy.values(setting), untouched.values(setting), setting + " with a copy of the defaults");
		}

		helper.succeed();
	}

	@GameTest
	public void theMostSpecificSettingWins(final GameTestHelper helper) throws IOException {
		Config config = with(folder(), """
			{
				"server": {"look_up_skins": false, "path_nodes_per_tick": 1234},
				"tuning": {
					"all": {"eat_hp": 1, "totem_hp": 3, "aim": 0, "hard": {"eat_hp": 5, "totem_hp": 7}},
					"sword": {"all": {"eat_hp": 2}, "hard": {"eat_hp": 3, "combo_by_default": true}}
				}
			}""");
		helper.assertTrue(config.problems().isEmpty(), "problems: " + config.problems());
		helper.assertTrue(!config.server().lookUpSkins && config.server().pathNodesPerTick == 1234, "server settings");
		helper.assertValueEqual(config.profiles().get("diamond_smp", "easy").eatHp, 1.0, "for all");
		helper.assertValueEqual(config.profiles().get("diamond_smp", "hard").eatHp, 5.0, "for a difficulty of all modes");
		helper.assertValueEqual(config.profiles().get("sword", "hard").totemHp, 7.0, "for a difficulty, not mentioned for the mode");
		helper.assertValueEqual(config.profiles().get("sword", "easy").eatHp, 2.0, "for a mode");
		helper.assertValueEqual(config.profiles().get("sword", "hard").eatHp, 3.0, "for a mode and difficulty");
		helper.assertTrue(config.profiles().get("sword", "hard").comboByDefault && !config.profiles().get("sword", "easy").comboByDefault, "a switch");
		helper.assertValueEqual(config.profiles().get("sword", "hard").aimJitter, 1.6, "beats what is built in for hard");
		helper.assertValueEqual(config.profiles().get("sword", "hard").critChance, 0.75, "not mentioned");
		helper.succeed();
	}

	@GameTest
	public void mistakesAreReportedAndSkipped(final GameTestHelper helper) throws IOException {
		Path folder = folder();
		String text = """
			{
				"severs": {},
				"server": {"save_interval": 0, "look_around_ticks": "often"},
				"tuning": {
					"swrod": {},
					"all": {"sword_cd": 3, "strafing": -1, "eating_speed": 2.5, "aim": 101, "totem_hp": 5},
					"sword": {"hrad": {}, "easy": 5, "medium": {"combo_by_default": 1}}
				}
			}""";
		Config config = with(folder, text);
		for (String mistake : List.of("severs", "save_interval", "look_around_ticks", "swrod", "sword_cd", "strafing", "eating_speed", "aim", "hrad", "easy", "combo_by_default")) {
			helper.assertValueEqual(config.problems().stream().filter(problem -> problem.contains(" " + mistake) || problem.contains("." + mistake)).count(), 1L, "reports about " + mistake + " in " + config.problems());
		}

		helper.assertValueEqual(config.problems().size(), 11, "problems");
		helper.assertValueEqual(config.server().saveInterval, 100, "save interval");
		helper.assertValueEqual(config.profiles().get("sword", "easy").totemHp, 5.0, "what was right");

		// Not JSON at all: carry on with what there was, and leave the file alone
		Files.writeString(folder.resolve("config.json"), "{\"tuning\": {");
		helper.assertValueEqual(config.reload().size(), 1, "problems");
		helper.assertValueEqual(config.profiles().get("sword", "easy").totemHp, 5.0, "after a broken file");
		helper.assertTrue(new Config(folder).problems().size() == 1, "a broken file at the start");
		helper.assertValueEqual(Files.readString(folder.resolve("config.json")), "{\"tuning\": {", "the file");
		try (Stream<Path> files = Files.list(folder)) {
			helper.assertValueEqual(files.count(), 2L, "files");
		}

		helper.succeed();
	}

	@GameTest
	public void theEditorKnowsEverySetting(final GameTestHelper helper) throws IOException {
		ConfigEditor editor = new ConfigEditor(folder());
		helper.assertValueEqual(editor.settings().stream().map(SettingInfo::name).toList(), List.copyOf(Config.explanations().keySet()), "settings");
		helper.assertValueEqual(editor.settings().stream().map(SettingInfo::label).distinct().count(), (long)editor.settings().size(), "different labels");
		Config config = new Config(folder());
		for (SettingInfo setting : editor.settings()) {
			helper.assertTrue(setting.effect().length() > 10, setting.name() + " has no effect");
			Map<Place, String> defaults = editor.defaults(setting, Place.EVERYWHERE);
			helper.assertValueEqual(editor.values(setting, Place.EVERYWHERE), defaults, setting.name());
			if (setting.isSwitch()) {
				continue;
			}

			SettingInfo.Slider slider = setting.slider(defaults.values());
			for (String value : defaults.values()) {
				helper.assertValueEqual(slider.value(slider.position(value)), value, setting.name() + " on its slider " + slider);
			}

			helper.assertTrue(slider.max().doubleValue() < 1_000_000.0, setting.name() + " has no end for its slider");
			helper.assertTrue(!setting.isBeyondSlider(slider.value(1.0)), setting.name() + " ends elsewhere");
			// Whatever the slider can reach has to be allowed
			for (double position : new double[] {0.0, 0.333, 0.5, 1.0}) {
				editor.set(setting, Place.EVERYWHERE, slider.value(position));
			}

			helper.assertTrue(slider.next(slider.value(0.5), true).compareTo(slider.value(0.5)) != 0, setting.name() + " has no steps");
			editor.reset(setting, Place.EVERYWHERE);
		}

		helper.assertTrue(!editor.hasUnsavedChanges() && config.problems().isEmpty(), "something changed");
		helper.succeed();
	}

	@GameTest
	public void theEditorWritesWhatTheModReads(final GameTestHelper helper) throws IOException {
		Path folder = folder();
		Files.writeString(folder.resolve("config.json"), "{\"_note\": \"mine\", \"tuning\": {\"sword\": {\"hard\": {\"block_chance\": 3, \"typo\": 1}}}}");
		ConfigEditor editor = new ConfigEditor(folder);
		SettingInfo blockChance = setting(editor, "block_chance");
		SettingInfo safeDistance = setting(editor, "cp_min_self");
		SettingInfo attackSpeed = setting(editor, "attack_speed");
		editor.set(blockChance, Place.EVERYWHERE, " 7.0 ");
		helper.assertValueEqual(editor.exceptions(blockChance, Place.EVERYWHERE), Map.of(new Place("sword", "hard"), "3"), "exceptions");
		editor.set(safeDistance, new Place("cpvp", ConfigEditor.ALL), "2.25");
		editor.set(setting(editor, "look_up_skins"), Place.EVERYWHERE, "false");
		// What it is anyway does not belong in the file
		editor.set(attackSpeed, new Place("sword", "easy"), "25");
		helper.assertTrue(editor.own(attackSpeed, new Place("sword", "easy")) == null, "wrote a default");
		for (String wrong : List.of("", "x", "2.5", "-1", "1e9", "NaN", "99999999999999", "101")) {
			try {
				editor.set(attackSpeed, Place.EVERYWHERE, wrong);
				throw new AssertionError("accepted " + wrong);
			} catch (IllegalArgumentException e) {
				helper.assertTrue(editor.own(attackSpeed, Place.EVERYWHERE) == null, "kept " + wrong);
			}
		}

		helper.assertTrue(editor.hasUnsavedChanges() && editor.save() && !editor.hasUnsavedChanges(), "saving");
		Config config = new Config(folder);
		helper.assertValueEqual(config.problems().size(), 1, "problems, the typo that was there");
		helper.assertValueEqual(config.profiles().get("mace", "easy").blockChance, 0.07, "everywhere");
		helper.assertValueEqual(config.profiles().get("sword", "hard").blockChance, 0.03, "the exception");
		helper.assertValueEqual(config.profiles().get("cpvp", "hard").cpMinSelf, 2.25, "for a mode");
		helper.assertTrue(!config.server().lookUpSkins, "server setting");
		helper.assertTrue(Files.readString(folder.resolve("config.json")).contains("mine"), "lost a comment");
		editor.resetAll();
		helper.assertTrue(editor.hasUnsavedChanges() && editor.save() && !editor.hasAnySet(), "resetting");
		helper.assertValueEqual(new Config(folder).values("eat_hp"), new Config(folder()).values("eat_hp"), "after resetting");

		Files.writeString(folder.resolve("config.json"), "{ broken");
		ConfigEditor broken = new ConfigEditor(folder);
		helper.assertTrue(broken.problem() != null, "no problem");
		broken.set(blockChance, Place.EVERYWHERE, "5");
		helper.assertTrue(broken.save(), "saving over a broken file");
		try (Stream<Path> files = Files.list(folder)) {
			helper.assertTrue(files.anyMatch(file -> file.getFileName().toString().contains(".broken-")), "no copy of the broken file");
		}

		helper.succeed();
	}

	/** Without changes, bots are exactly what the mod's own file says. */
	@GameTest
	public void theDefaultsChangeNothing(final GameTestHelper helper) throws IOException, ReflectiveOperationException {
		JsonObject file;
		try (var stream = Config.class.getResourceAsStream("/apexbot/profiles.json")) {
			file = JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}

		Profiles profiles = new Config(folder()).profiles();
		for (String mode : profiles.modes()) {
			for (String level : profiles.difficulties()) {
				for (Field field : Tuning.class.getFields()) {
					String name = field.getName().replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
					JsonElement expected = file.getAsJsonObject(mode).getAsJsonObject(level).get(name);
					expected = expected != null ? expected : file.getAsJsonObject("all").getAsJsonObject(level).get(name);
					Object used = field.get(profiles.get(mode, level));
					Object wanted = expected == null ? field.get(new Tuning()) : used instanceof Boolean ? (Object)expected.getAsBoolean() : (Object)expected.getAsDouble();
					helper.assertTrue(used instanceof Number number ? number.doubleValue() == ((Number)wanted).doubleValue() : used.equals(wanted), mode + " " + level + " " + name + " is " + used + ", not " + wanted);
				}
			}
		}

		helper.succeed();
	}

	/** From one end to the other, every number an option moves goes one way only, whatever the difficulty. So faster is always faster. */
	@GameTest
	public void optionsMoveTheirNumbersOneWay(final GameTestHelper helper) throws IOException, ReflectiveOperationException {
		Path folder = folder();
		List<SettingInfo> dials = new ConfigEditor(folder).settings().stream().filter(SettingInfo::isDial).toList();
		helper.assertTrue(dials.size() > 15, "only " + dials.size());
		for (SettingInfo dial : dials) {
			Map<String, List<Double>> numbers = new TreeMap<>();
			for (int position = 0; position <= 100; position += 5) {
				Profiles profiles = with(folder, "{\"tuning\": {\"all\": {\"" + dial.name() + "\": " + position + "}}}").profiles();
				for (String mode : profiles.modes()) {
					for (String level : profiles.difficulties()) {
						for (Field field : Tuning.class.getFields()) {
							Object value = field.get(profiles.get(mode, level));
							numbers.computeIfAbsent(field.getName() + " in " + mode + " " + level, key -> new ArrayList<>()).add(value instanceof Number number ? number.doubleValue() : value.equals(true) ? 1.0 : 0.0);
						}
					}
				}
			}

			numbers.values().removeIf(values -> values.stream().distinct().count() == 1);
			helper.assertTrue(!numbers.isEmpty(), dial.name() + " does nothing");
			numbers.forEach((name, values) -> {
				List<Double> sorted = values.stream().sorted(values.getFirst() < values.getLast() ? Comparator.naturalOrder() : Comparator.reverseOrder()).toList();
				helper.assertValueEqual(values, sorted, dial.name() + " moves " + name);
			});
		}

		helper.succeed();
	}

	/** A mode shows only what is special about it. Everything else is global. */
	@GameTest
	public void modesShowOnlyWhatMatters(final GameTestHelper helper) throws IOException {
		ConfigEditor editor = new ConfigEditor(folder());
		Place crystal = new Place("cpvp", ConfigEditor.ALL);
		Set<String> shown = editor.settings().stream().filter(setting -> setting.belongsTo(crystal)).map(SettingInfo::name).collect(Collectors.toSet());
		helper.assertValueEqual(shown, Set.of("totem_speed", "cp_min_self", "crystal_speed", "anchor_speed", "slow_falling_arrows"), "for crystals");
		for (SettingInfo setting : editor.settings()) {
			long modes = editor.modes().stream().filter(mode -> setting.belongsTo(new Place(mode, ConfigEditor.ALL))).count();
			helper.assertTrue(setting.isGlobal() == (modes == 0) && modes < editor.modes().size(), setting.name() + " is shown for " + modes + " modes");
		}

		helper.succeed();
	}

	@GameTest
	public void theEditorAgreesWithTheModAboutWhatWins(final GameTestHelper helper) throws IOException {
		Path folder = folder();
		ConfigEditor editor = new ConfigEditor(folder);
		SettingInfo blockChance = setting(editor, "block_chance");
		Place allHard = new Place(ConfigEditor.ALL, "hard");
		Place sword = new Place("sword", ConfigEditor.ALL);
		editor.set(blockChance, Place.EVERYWHERE, "1");
		editor.set(blockChance, allHard, "2");
		editor.set(blockChance, sword, "3");
		editor.set(blockChance, new Place("sword", "easy"), "4");
		helper.assertValueEqual(editor.exceptions(blockChance, allHard), Map.of(sword, "3"), "what wins over a difficulty of all modes");
		helper.assertValueEqual(editor.exceptions(blockChance, sword), Map.of(new Place("sword", "easy"), "4"), "what wins over a mode");
		helper.assertValueEqual(editor.exceptions(blockChance, Place.EVERYWHERE).size(), 3, "what wins over all");

		// What matters in every mode depends on the difficulty only, and what was set for one mode anyway goes away
		SettingInfo modeDelay = setting(editor, "style_speed");
		Place allEasy = new Place(ConfigEditor.ALL, "easy");
		helper.assertValueEqual(Set.copyOf(editor.defaults(modeDelay, allEasy).values()), Set.of("25"), "the same for all modes");
		helper.assertTrue(modeDelay.belongsTo(allEasy) && !modeDelay.belongsTo(sword), "where it is shown");
		editor.set(modeDelay, new Place("mace", "easy"), "50");
		editor.set(modeDelay, allEasy, "21");
		helper.assertValueEqual(Set.copyOf(editor.values(modeDelay, allEasy).values()), Set.of("21"), "after setting it");

		helper.assertTrue(editor.save(), "saving");
		Config config = new Config(folder);
		helper.assertTrue(config.problems().isEmpty(), "problems: " + config.problems());
		for (SettingInfo setting : List.of(blockChance, modeDelay)) {
			for (Map.Entry<Place, String> value : editor.values(setting, Place.EVERYWHERE).entrySet()) {
				String used = config.values(setting.name()).get(value.getKey().mode() + " " + value.getKey().difficulty());
				helper.assertValueEqual(Double.parseDouble(used), Double.parseDouble(value.getValue()), setting.name() + " for " + value.getKey());
			}
		}

		helper.succeed();
	}

	/** All in one tick, because there is only one config for all bots. */
	@GameTest
	public void theServerChecksWhatIsSentToIt(final GameTestHelper helper) throws IOException, BotSpawnException {
		MinecraftServer server = helper.getLevel().getServer();
		ApexBots mod = ApexBots.of(server);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("apexbot/config.json");
		String before = Files.readString(file);
		ServerPlayer player = mod.bodies().spawn(BotSpawnRequest.of("Sender", helper.getLevel(), new Vec3(3200.5, 101, 6008.5), 0.0F, 0.0F)).player();
		Key key = new Key("strafing", new Place("sword", "hard"));
		try {
			Files.writeString(file, "{\"_note\": \"mine\", \"tuning\": {\"all\": {\"strafing\": 31}}}");
			ConfigEditor there = mod.config().editor();
			int revision = there.revision();
			// The operator's side, with everything going through the packets
			ConfigPackets.Open open = sent(ConfigPackets.Open.CODEC, new ConfigPackets.Open(Config.fingerprint(), Optional.empty(), revision, there.everythingSet()));
			ConfigEditor here = new ConfigEditor(open.values(), null);
			helper.assertTrue(!here.hasUnsavedChanges() && here.changes().isEmpty() && here.revision() == revision, "differs before any change");
			here.reset(setting(here, "strafing"), Place.EVERYWHERE);
			here.set(setting(here, "strafing"), key.place(), "33");
			ConfigPackets.Save save = sent(ConfigPackets.Save.CODEC, new ConfigPackets.Save(open.revision(), here.changes()));
			helper.assertValueEqual(save.changes(), Map.of(new Key("strafing", Place.EVERYWHERE), Optional.empty(), key, Optional.of("33")), "changes");

			String untouched = Files.readString(file);
			server.getPlayerList().deop(player.nameAndId());
			helper.assertTrue(ConfigCommand.save(player, save).orElse("").contains("operators"), "anyone can save");
			// The test server gives operators no permissions unless told to
			server.getPlayerList().op(player.nameAndId(), Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
			for (Map.Entry<Key, String> wrong : List.of(
				Map.entry(key, "-1"), Map.entry(key, "x"), Map.entry(new Key("nonsense", key.place()), "1"), Map.entry(new Key("strafing", new Place("all", "nonsense")), "1"),
				Map.entry(new Key("strafing", new Place("nonsense", "all")), "1"), Map.entry(new Key("save_interval", key.place()), "50")
			)) {
				helper.assertTrue(ConfigCommand.save(player, new ConfigPackets.Save(revision, Map.of(wrong.getKey(), Optional.of(wrong.getValue())))).orElse("").contains("does not accept"), "accepted " + wrong);
			}

			helper.assertTrue(ConfigCommand.save(player, new ConfigPackets.Save(revision + 1, save.changes())).orElse("").contains("Somebody else"), "overwrote other changes");
			helper.assertValueEqual(Files.readString(file), untouched, "the file");

			helper.assertValueEqual(ConfigCommand.save(player, save), Optional.empty(), "the answer");
			helper.assertValueEqual(mod.config().profiles().get("sword", "hard").strafeMinTicks, 26, "in use");
			helper.assertValueEqual(mod.config().profiles().get("sword", "easy").strafeMinTicks, new Config(folder()).profiles().get("sword", "easy").strafeMinTicks, "after resetting");
			helper.assertTrue(Files.readString(file).contains("mine"), "lost a comment");
			helper.assertTrue(ConfigCommand.save(player, save).isPresent(), "saved twice");
		} finally {
			server.getPlayerList().deop(player.nameAndId());
			mod.bodies().get("Sender").despawn(Component.literal("Done"));
			Files.writeString(file, before);
			mod.reloadConfig();
		}

		helper.succeed();
	}

	/** Written and read, as if it had gone over the network. */
	private static <T> T sent(final StreamCodec<ByteBuf, T> codec, final T packet) {
		ByteBuf buffer = Unpooled.buffer();
		codec.encode(buffer, packet);
		return codec.decode(buffer);
	}

	private static SettingInfo setting(final ConfigEditor editor, final String name) {
		return editor.settings().stream().filter(setting -> setting.name().equals(name)).findFirst().orElseThrow();
	}

	/** One test, because there is only one config for all bots. It only touches a number no other test needs. */
	@GameTest(maxTicks = 100)
	public void reloadsWhileBotsAreFighting(final GameTestHelper helper) throws IOException, BotSpawnException {
		SavingGameTest.installKits();
		ApexBots mod = ApexBots.of(helper.getLevel().getServer());
		BlockPos floor = new BlockPos(3100, 100, 6000);
		BlockPos.betweenClosed(floor, floor.offset(16, 0, 16)).forEach(pos -> helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
		// Left over if the last run failed, because the world is kept
		run(helper, "apexbot kill Watched");
		run(helper, "apexbot kill Watcher");
		mod.bodies().spawn(BotSpawnRequest.of("Watched", helper.getLevel(), new Vec3(3104.5, 101, 6008.5), 0.0F, 0.0F));
		mod.bodies().spawn(BotSpawnRequest.of("Watcher", helper.getLevel(), new Vec3(3111.5, 101, 6008.5), 0.0F, 0.0F));
		ApexBot bot = mod.manager().get("Watched");
		run(helper, "kit give diamond_smp Watched");
		String idle = run(helper, "apexbot debug Watched");
		helper.assertTrue(idle.startsWith("Watched: idle, auto (diamond_smp), medium\nTarget: none, 0 on the list"), "debug says " + idle);
		run(helper, "apexbot start Watched Watcher");

		Path file = FabricLoader.getInstance().getConfigDir().resolve("apexbot/config.json");
		String before = Files.readString(file);
		helper.startSequence().thenExecuteAfter(30, () -> {
			String fighting = run(helper, "apexbot debug Watched");
			System.out.println("[debug] " + fighting);
			for (String part : List.of("Target: Watcher at ", "Keys: ", "Route: ", "Melee: ", "Pearls: ", "Web escape: ", "Mending: no", "Hotbar: diamond_sword", "Offhand: shield", "Armor: diamond_helmet ")) {
				helper.assertTrue(fighting.contains(part), "no '" + part + "' in " + fighting);
			}

			String all = run(helper, "apexbot debug");
			System.out.println("[debug] " + all);
			helper.assertTrue(all.contains(" bots\nDoing: ") && all.contains("\nAI: "), "debug says " + all);
			String stats = run(helper, "apexbot stats Watched");
		for (Gamerule rule : Gamerule.ofBots()) {
			helper.assertTrue(stats.lines().filter(line -> line.startsWith("  " + rule.id() + " = ")).count() == 1, rule.id() + " has no line of its own in " + stats);
		}
			System.out.println("[debug] " + stats);
			for (String part : List.of("Difficulty: medium", "Combat mode: auto (diamond_smp)", "Team: none", "Health: ", "Position: ", "Targets: Watcher", "combo = auto")) {
				helper.assertTrue(stats.contains(part), "no '" + part + "' in " + stats);
			}

			helper.assertTrue(run(helper, "apexbot debug Nobody").contains("no bot named Nobody"), "found Nobody");

			try {
				Files.writeString(file, "{\"tuning\": {\"diamond_smp\": {\"medium\": {\"focus_time\": 77, \"nonsense\": 1}}}}");
				String answer = run(helper, "apexbot config reload");
				helper.assertTrue(answer.contains("tuning.diamond_smp.medium: there is no setting nonsense"), "reload says " + answer);
				helper.assertValueEqual(bot.tuning().focusTime, 77, "the bot's own number");
				helper.assertTrue(bot.isFighting(), "stopped fighting");
				String shown = run(helper, "apexbot config show focus_time");
				helper.assertTrue(shown.contains("diamond_smp medium = 77") && shown.contains("sword medium = 100"), "show says " + shown);
			} catch (IOException e) {
				throw new AssertionError(e);
			} finally {
				try {
					Files.writeString(file, before);
				} catch (IOException e) {
					throw new AssertionError(e);
				}
			}

			helper.assertTrue(run(helper, "apexbot config reload").contains("Reloaded"), "the original does not load");
			helper.assertValueEqual(bot.tuning().focusTime, 100, "after going back");
			run(helper, "apexbot kill Watched Watcher");
		}).thenSucceed();
	}
}
