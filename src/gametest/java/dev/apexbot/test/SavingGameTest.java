package dev.apexbot.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.config.JsonFile;
import dev.apexbot.kit.Kit;
import dev.apexbot.kit.Kits;
import dev.apexbot.team.BotTeams;
import dev.apexbot.team.TeamFile;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Checks the files. That bots come back when a world is opened again is checked in a real game, by {@link InGameTest}. */
public final class SavingGameTest {
	static final Path KITS_FILE = FabricLoader.getInstance().getConfigDir().resolve("apexbot/kits.json");
	/** A file made by {@code pvpbot.sc}. */
	private static final String SCRIPT_KITS = "/pvpbot_kits.json";
	private static boolean kitsInstalled;

	/** Puts the script's kits where a user would. */
	static void installKits() {
		if (!kitsInstalled) {
			kitsInstalled = true;
			copyScriptKits(KITS_FILE);
		}
	}

	private static void copyScriptKits(final Path to) {
		try (InputStream kits = SavingGameTest.class.getResourceAsStream(SCRIPT_KITS)) {
			Files.createDirectories(to.getParent());
			Files.copy(kits, to, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private static Path folder(final String name) throws IOException {
		Path folder = Files.createTempDirectory("apexbot-" + name);
		folder.toFile().deleteOnExit();
		return folder;
	}

	@GameTest
	public void readsAndWritesKitsOfTheScript(final GameTestHelper helper) throws IOException {
		Path file = folder("kits").resolve("kits.json");
		Kits none = new Kits(file, helper.getLevel().registryAccess());
		helper.assertTrue(none.names().isEmpty() && Files.notExists(file), "there must be no kits, and no file, until someone makes one");

		// Appears while the server is running
		copyScriptKits(file);
		helper.assertValueEqual(List.copyOf(none.names()), List.of("CPVP", "diamond_smp", "Mace", "sword", "tnt_minecart"), "kits in the file");
		for (String name : none.names()) {
			helper.assertTrue(none.get(name) != null, name + ": " + none.problem(name));
		}

		Kit smp = none.get("DIAMOND_SMP");
		helper.assertTrue(smp.items().get(0).is(Items.DIAMOND_SWORD) && smp.items().get(0).isEnchanted(), "wrong sword");
		helper.assertTrue(smp.items().get(40).is(Items.SHIELD), "no shield in the offhand");
		helper.assertTrue(!none.get("sword").items().get(38).isEmpty(), "no chestplate");

		// What was written must read back the same, down to trims, banner patterns and shulker boxes
		for (String name : List.copyOf(none.names())) {
			helper.assertTrue(none.put("copy_" + name, none.get(name)), "not saved");
		}

		Kits again = new Kits(file, helper.getLevel().registryAccess());
		helper.assertValueEqual(again.names().size(), 10, "kits after saving");
		for (String name : List.of("CPVP", "diamond_smp", "Mace", "sword", "tnt_minecart")) {
			for (int slot = 0; slot < Kit.SIZE; slot++) {
				ItemStack original = none.get(name).items().get(slot);
				helper.assertTrue(ItemStack.matches(original, again.get("copy_" + name).items().get(slot)), name + " changed in slot " + slot + ": " + original);
			}
		}

		JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		JsonArray totem = json.getAsJsonArray("copy_CPVP").get(2).getAsJsonArray();
		helper.assertTrue(totem.get(0).getAsString().equals("totem_of_undying") && totem.get(1).getAsInt() == 1, "not in the format of the script: " + totem);
		helper.succeed();
	}

	@GameTest
	public void neverLosesKitsItCannotRead(final GameTestHelper helper) throws IOException {
		Path folder = folder("broken");
		Path file = folder.resolve("kits.json");
		Files.writeString(file, "{\"good\": [[\"stone\", 3, null]], \"odd\": [[], [\"no_such_item\", 1, null]], \"silly\": 5}");
		Kits kits = new Kits(file, helper.getLevel().registryAccess());
		helper.assertValueEqual(kits.get("good").items().getFirst().getCount(), 3, "stones");
		helper.assertTrue(kits.get("odd") == null && kits.problem("odd").contains("slot 1"), "problem: " + kits.problem("odd"));
		helper.assertTrue(kits.get("silly") == null && kits.problem("silly") != null, "accepted nonsense");
		kits.put("new", kits.get("good"));
		helper.assertTrue(Files.readString(file).contains("no_such_item"), "saving lost the kit that cannot be read");

		// A typo while editing: the kits in memory stay, and the file is copied before it is replaced
		Files.writeString(file, "{\"mine\": [[\"dirt\", 1, null]], oops");
		helper.assertTrue(kits.get("good") != null, "forgot the kits because of a typo");
		kits.put("another", kits.get("good"));
		try (Stream<Path> files = Files.list(folder)) {
			Path copy = files.filter(path -> path.getFileName().toString().contains(".broken-")).findFirst().orElseThrow();
			helper.assertTrue(Files.readString(copy).contains("mine"), "the copy is not the broken file");
		}

		helper.assertTrue(new Kits(file, helper.getLevel().registryAccess()).get("another") != null, "not saved after a broken file");
		helper.succeed();
	}

	/** One test, because all of these look at every team there is. */
	@GameTest
	public void teamsFollowTheirFile(final GameTestHelper helper) throws IOException {
		BotTeams teams = new BotTeams(helper.getLevel().getServer());
		Path path = folder("teams").resolve("teams.json");
		TeamFile file = new TeamFile(teams, path);
		var team = teams.create("Saved");
		helper.getLevel().getServer().getScoreboard().addPlayerToTeam("OfflineOne", team);
		helper.getLevel().getServer().getScoreboard().addPlayerToTeam("OfflineTwo", team);
		file.saveIfChanged();
		JsonObject json = new JsonFile(path).read();
		helper.assertValueEqual(json.getAsJsonObject("pb_saved").getAsJsonArray("members").size(), 2, "members in the file");

		// As after a crash: the scoreboard is older than the file
		teams.remove(team, "offlineone");
		helper.getLevel().getServer().getScoreboard().addPlayerToTeam("Stranger", team);
		new TeamFile(teams, path).load();
		helper.assertTrue(team.getPlayers().size() == 2 && team.getPlayers().containsAll(List.of("OfflineOne", "OfflineTwo")), "members: " + team.getPlayers());
		teams.delete(team);
		new TeamFile(teams, path).load();
		var restored = teams.get("saved");
		helper.assertTrue(restored != null && restored.getPlayers().size() == 2 && !restored.isAllowFriendlyFire(), "team not restored");
		teams.setFriendlyFire(restored, true);
		file.saveIfChanged();
		teams.delete(restored);
		new TeamFile(new BotTeams(helper.getLevel().getServer()), path).load();
		restored = teams.get("saved");
		helper.assertTrue(restored.isAllowFriendlyFire(), "friendly fire not restored");
		teams.delete(restored);

		// The format from before friendly fire was saved
		json = new JsonFile(path).read();
		json.add("pb_saved", JsonParser.parseString("[\"OfflineOne\"]"));
		new JsonFile(path).write(json);
		new TeamFile(teams, path).load();
		restored = teams.get("saved");
		helper.assertTrue(restored != null && restored.getPlayers().size() == 1 && !restored.isAllowFriendlyFire(), "old format not read");
		teams.delete(restored);
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void bringsABotBackAsItWas(final GameTestHelper helper) throws BotSpawnException {
		installKits();
		ApexBots mod = ApexBots.of(helper.getLevel().getServer());
		BlockPos floor = new BlockPos(3000, 100, 6000);
		BlockPos.betweenClosed(floor, floor.offset(6, 0, 6)).forEach(pos -> helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS));
		BotSpawnRequest request = BotSpawnRequest.of("Returning", helper.getLevel(), new Vec3(3003.5, 101, 6003.5), 90.0F, 10.0F);
		BotBody before = mod.bodies().spawn(request);
		mod.kits().get("diamond_smp").giveTo(before.player());
		before.player().addEffect(new MobEffectInstance(MobEffects.STRENGTH, 2000, 1));
		before.player().setHealth(7.0F);
		before.despawn(Component.literal("Restart"));

		BotBody after = mod.bodies().restore(request);
		helper.assertTrue(after != before && after.player().getInventory().getItem(3).is(Items.GOLDEN_APPLE), "lost its items");
		helper.assertTrue(after.player().getInventory().getItem(39).is(Items.DIAMOND_HELMET), "lost its armor");
		helper.assertValueEqual(after.player().getHealth(), 7.0F, "health");
		helper.assertTrue(after.player().hasEffect(MobEffects.STRENGTH), "lost its effects");
		after.despawn(Component.literal("Restart"));

		// A new bot of that name starts from nothing
		BotBody fresh = mod.bodies().spawn(request);
		helper.assertTrue(fresh.player().getInventory().isEmpty() && fresh.player().getHealth() == 20.0F, "not a new bot");
		fresh.despawn(Component.literal("Test finished"));
		helper.succeed();
	}
}
