package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.run;

import com.mojang.authlib.properties.Property;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.CombatMode;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.JsonFile;
import dev.apexbot.network.SkinLookup;
import dev.apexbot.network.SkinLookup.Account;
import dev.apexbot.network.SkinLookup.Answer;
import dev.apexbot.network.SkinLookup.Lookup;
import dev.apexbot.spawn.KnownAccounts;
import dev.apexbot.spawn.MassSpawner;
import dev.apexbot.team.BotTeams;
import dev.apexbot.team.TeamFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** Crowds and whole teams, with a stand-in for Mojang. {@link InGameTest} asks the real one. */
public final class MassSpawnGameTest {
	private static final int COUNT = 24;

	/** Every third name does not exist, and every fourth of the others gets no answer the first time. */
	private static final class FakeMojang implements Function<List<String>, List<Lookup>> {
		private final Set<String> asked = new HashSet<>();
		private final Set<String> missing = new HashSet<>();

		@Override
		public List<Lookup> apply(final List<String> names) {
			return names.stream().map(name -> {
				CompletableFuture<Answer> account = this.find(name);
				Answer known = this.missing.contains(name) ? SkinLookup.NO_ACCOUNT : new Answer(new Account(name, Optional.empty()), true);
				return new Lookup(CompletableFuture.completedFuture(known), account);
			}).toList();
		}

		private CompletableFuture<Answer> find(final String name) {
			boolean first = this.asked.add(name);
			if (this.missing.contains(name) || first && this.asked.size() % 3 == 0) {
				this.missing.add(name);
				return CompletableFuture.completedFuture(SkinLookup.NO_ACCOUNT);
			} else if (first && this.asked.size() % 4 == 0) {
				return CompletableFuture.completedFuture(SkinLookup.NO_ANSWER);
			}

			return CompletableFuture.supplyAsync(() -> new Answer(new Account(name, Optional.of(new Property("textures", "skin of " + name, "signature"))), true));
		}
	}

	private static boolean hasOwnSkin(final BotBody bot) {
		return bot.player().getGameProfile().properties().get("textures").stream().anyMatch(skin -> skin.value().equals("skin of " + bot.name()));
	}

	@GameTest(maxTicks = 400)
	public void spawnsACrowd(final GameTestHelper helper) throws IOException {
		Vec3 corner = arena(helper, 5900, 20);
		ApexBots mod = mod(helper);
		// The world is kept, so a run that was cut short leaves its crowd here
		mod.bodies().all().stream().filter(bot -> bot.player().position().distanceTo(corner) < 40.0).forEach(bot -> bot.despawn(Component.literal("Test")));
		FakeMojang mojang = new FakeMojang();
		List<BotBody> bots = new ArrayList<>();
		List<MassSpawner.Result> results = new ArrayList<>();
		// From above, as if flying
		Path file = Files.createTempDirectory("apexbot-crowd").resolve("known_accounts.json");
		MassSpawner.Accounts accounts = new MassSpawner.Accounts(mojang, new KnownAccounts(file));
		mod.massSpawner().spawn(COUNT, helper.getLevel(), corner.add(10.5, 12.0, 10.5), 0.0F, accounts, bots::add, results::add);
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(results.size() == 1, "not done"))
			.thenExecute(() -> {
				helper.assertTrue(bots.size() == COUNT && results.getFirst().spawned() == COUNT, "spawned " + bots.size());
				helper.assertTrue(results.getFirst().plain() > 0 && results.getFirst().more(), "nobody waits for a skin: " + results);
				helper.assertTrue(bots.stream().noneMatch(bot -> mojang.missing.contains(bot.name())), "took a name that nobody has");
				helper.assertValueEqual(bots.stream().filter(MassSpawnGameTest::hasOwnSkin).count(), (long)(COUNT - results.getFirst().plain()), "bots with their skins");
				Set<Vec3> places = new HashSet<>();
				for (BotBody bot : bots) {
					Vec3 position = bot.player().position();
					helper.assertTrue(bot.name().matches("[A-Za-z0-9]{3,16}"), "name " + bot.name());
					helper.assertTrue(position.y == corner.y, bot.name() + " is at " + position);
					helper.assertTrue(places.add(position.subtract(corner)), "two in one place");
				}

				// 5 x 5 blocks around the middle, except for the end of the last row
				Set<Vec3> square = new HashSet<>();
				for (int i = 0; i < COUNT; i++) {
					square.add(new Vec3(8.5 + i % 5, 0.0, 8.5 + i / 5));
				}

				helper.assertTrue(places.equals(square), "not a square: " + places);
			})
			.thenWaitUntil(() -> helper.assertTrue(bots.stream().allMatch(MassSpawnGameTest::hasOwnSkin), "still waiting for skins"))
			.thenExecute(() -> {
				helper.assertTrue(bots.stream().noneMatch(bot -> mod.nicknames().hasNickname(bot.player())), "a late skin is not a nickname");
				bots.forEach(bot -> bot.despawn(Component.literal("Test")));
				helper.assertTrue(bots.stream().noneMatch(bot -> mod.manager().hasSettings(bot.name())), "still remembers them");
			})
			.thenWaitUntil(() -> helper.assertTrue(Files.exists(file), "accounts not saved"))
			.thenExecute(() -> {
				// From the file, half of the next crowd is somebody known, and that needs no answer from Mojang
				List<BotBody> next = new ArrayList<>();
				MassSpawner.Accounts offline = new MassSpawner.Accounts(names -> names.stream().map(name -> new Lookup(new CompletableFuture<>(), new CompletableFuture<>())).toList(), new KnownAccounts(file));
				mod.massSpawner().spawn(COUNT, helper.getLevel(), corner.add(10.5, 0.0, 10.5), 0.0F, offline, next::add, results::add);
				// Several, because a busy computer gets fewer done in the time there is per tick
				for (int i = 0; i < COUNT; i++) {
					mod.massSpawner().tick();
				}

				mod.massSpawner().cancelAll();
				helper.assertTrue(next.size() >= COUNT / 3 && next.size() < COUNT && next.stream().allMatch(MassSpawnGameTest::hasOwnSkin), "known accounts used: " + next.size());
				next.forEach(bot -> bot.despawn(Component.literal("Test")));
			})
			.thenSucceed();
	}

	/** Bots are spawned without a list of all advancements, but commands for all players must still work with them. */
	@GameTest
	public void takesAdvancementsFromCommands(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 6750, 6);
		ApexBot bot = CombatGameTest.spawn(helper, "AdvancedBot", corner.add(3.5, 0, 3.5), "sword", "easy");
		AdvancementHolder advancement = helper.getLevel().getServer().getAdvancements().get(Identifier.withDefaultNamespace("story/mine_diamond"));
		helper.startSequence()
			.thenExecuteAfter(2, () -> {
				helper.assertTrue(!bot.body().player().getAdvancements().getOrStartProgress(advancement).isDone(), "has it already");
				run(helper, "advancement grant AdvancedBot everything");
				helper.assertTrue(bot.body().player().getAdvancements().getOrStartProgress(advancement).isDone(), "not granted");
			})
			.thenExecuteAfter(5, () -> {
				run(helper, "advancement revoke AdvancedBot everything");
				helper.assertTrue(bot.body().isSpawned() && !bot.body().player().getAdvancements().getOrStartProgress(advancement).isDone(), "not revoked");
				CombatGameTest.remove(bot);
			})
			.thenSucceed();
	}
	@GameTest(maxTicks = 200)
	public void setsUpWholeTeams(final GameTestHelper helper) throws IOException {
		Vec3 corner = arena(helper, 6000, 20);
		// Left by whoever died here in an earlier run
		helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(corner, corner.add(20.0, 5.0, 20.0)).inflate(3.0)).forEach(ItemEntity::discard);
		SavingGameTest.installKits();
		ApexBots mod = mod(helper);
		for (String name : List.of("crowdreds", "crowdblues")) {
			PlayerTeam old = mod.teams().get(name);
			if (old != null) {
				mod.teams().delete(old);
			}
		}

		PlayerTeam reds = mod.teams().create("CrowdReds");
		PlayerTeam blues = mod.teams().create("CrowdBlues");
		// Before there is anyone in it
		helper.assertValueEqual(run(helper, "apexbot team difficulty hard CrowdReds"), 1, "result for an empty team");
		helper.assertValueEqual(run(helper, "apexbot team difficulty impossible CrowdReds") + run(helper, "apexbot team mass_spawn 5 NoSuchTeam"), 0, "results of mistakes");

		List<BotBody> bots = new ArrayList<>();
		List<MassSpawner.Result> results = new ArrayList<>();
		mod.massSpawner().spawn(6, helper.getLevel(), corner.add(10.5, 0.0, 10.5), 0.0F, null, bot -> {
			bots.add(bot);
			run(helper, "apexbot team add " + (bots.size() <= 4 ? "CrowdReds " : "CrowdBlues ") + bot.name());
		}, results::add);
		Path file = Files.createTempDirectory("apexbot-crowd").resolve("teams.json");
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(results.size() == 1, "not done"))
			.thenExecute(() -> {
				List<ApexBot> red = bots.subList(0, 4).stream().map(mod.manager()::of).toList();
				List<ApexBot> blue = bots.subList(4, 6).stream().map(mod.manager()::of).toList();
				helper.assertTrue(red.stream().allMatch(bot -> bot.difficulty().equals("hard")) && blue.stream().allMatch(bot -> bot.difficulty().equals("medium")), "difficulties after joining");
				helper.assertValueEqual(run(helper, "apexbot team difficulty extreme crowdreds"), 4, "bots with a new difficulty");
				helper.assertTrue(red.stream().allMatch(bot -> bot.difficulty().equals("extreme")) && blue.stream().allMatch(bot -> bot.difficulty().equals("medium")), "difficulties");

				helper.assertValueEqual(run(helper, "apexbot team kit CPVP CrowdReds"), 4, "players with a kit");
				helper.assertTrue(red.stream().allMatch(bot -> bot.mode() == CombatMode.CPVP && bot.body().player().getInventory().contains(stack -> stack.is(Items.END_CRYSTAL))), "no crystals");
				helper.assertTrue(blue.stream().allMatch(bot -> bot.mode() == CombatMode.DEFAULT && bot.body().player().getInventory().isEmpty()), "the others: " + blue.stream().map(bot -> bot.name() + " " + bot.mode() + " " + bot.body().player().getInventory().getNonEquipmentItems().stream().filter(stack -> !stack.isEmpty()).toList()).toList());

				new TeamFile(mod.teams(), file).saveIfChanged();
				helper.assertValueEqual(new JsonFile(file).read().getAsJsonObject("pb_crowdreds").get("difficulty").getAsString(), "extreme", "saved difficulty");
				helper.assertTrue(!new JsonFile(file).read().getAsJsonObject("pb_crowdblues").has("difficulty"), "saved one nobody set");

				// Whoever dies is gone for good
				ServerPlayer victim = bots.getFirst().player();
				// Or its things lie around for the next run
				victim.getInventory().clearContent();
				victim.kill(helper.getLevel());
			})
			.thenExecuteAfter(30, () -> {
				String name = bots.getFirst().name();
				helper.assertTrue(!bots.getFirst().isSpawned() && !reds.getPlayers().contains(name) && reds.getPlayers().size() == 3 && !mod.manager().hasSettings(name), "still remembers " + name);
				bots.forEach(bot -> bot.despawn(Component.literal("Test")));
				helper.assertTrue(reds.getPlayers().isEmpty() && BotTeams.displayName(reds).equals("crowdreds"), "members left: " + reds.getPlayers());
				mod.teams().delete(reds);
				mod.teams().delete(blues);
			})
			.thenSucceed();
	}

	@GameTest(maxTicks = 1200)
	public void teamsAttackTeams(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 6200, 30);
		ApexBots mod = mod(helper);
		for (String name : List.of("WarReds", "WarBlues", "WarGreens", "WarWhites", "WarEmpty")) {
			PlayerTeam old = mod.teams().get(name);
			if (old != null) {
				mod.teams().delete(old);
			}

			mod.teams().create(name);
		}

		ApexBot redOne = CombatGameTest.spawn(helper, "WarRedOne", corner.add(8.5, 0, 13.5), "sword", "extreme");
		ApexBot redTwo = CombatGameTest.spawn(helper, "WarRedTwo", corner.add(8.5, 0, 17.5), "sword", "extreme");
		ApexBot blueOne = CombatGameTest.spawn(helper, "WarBlueOne", corner.add(18.5, 0, 13.5), "sword", "easy");
		ApexBot blueTwo = CombatGameTest.spawn(helper, "WarBlueTwo", corner.add(18.5, 0, 17.5), "sword", "easy");
		ApexBot green = CombatGameTest.spawn(helper, "WarGreen", corner.add(20.5, 0, 15.5), "sword", "easy");
		ApexBot white = CombatGameTest.spawn(helper, "WarWhite", corner.add(2.5, 0, 2.5), "sword", "easy");
		List<ApexBot> victims = List.of(blueOne, blueTwo, green);
		// Without armor and totems it does not take long
		victims.forEach(bot -> bot.body().player().getInventory().clearContent());
		run(helper, "apexbot team add WarReds WarRedOne WarRedTwo");
		run(helper, "apexbot team add WarBlues WarBlueOne WarBlueTwo");
		run(helper, "apexbot team add WarGreens WarGreen");
		run(helper, "apexbot team add WarWhites WarWhite");

		for (String mistake : List.of("WarReds WarReds", "WarReds WarBlues WarReds", "WarReds NoSuchTeam", "NoSuchTeam WarReds", "WarReds WarEmpty", "WarEmpty WarReds", "WarReds")) {
			helper.assertValueEqual(run(helper, "apexbot team start " + mistake), 0, "result of " + mistake);
		}

		helper.assertTrue(!redOne.isFighting() && !redTwo.isFighting(), "a mistake started a fight");
		helper.assertValueEqual(run(helper, "apexbot team start warreds WarBlues WarGreens WarBlues"), 2, "attackers");
		Set<UUID> everyVictim = Set.of(blueOne.body().uuid(), blueTwo.body().uuid(), green.body().uuid());
		helper.assertTrue(redOne.targets().equals(everyVictim) && redTwo.targets().equals(everyVictim), "targets");
		helper.assertTrue(victims.stream().noneMatch(ApexBot::isFighting), "the others were told to fight, too");

		boolean[] foughtBack = {false};
		helper.onEachTick(() -> foughtBack[0] |= victims.stream().anyMatch(bot -> bot.targets().contains(redOne.body().uuid()) || bot.targets().contains(redTwo.body().uuid())));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(victims.stream().noneMatch(bot -> bot.body().isSpawned()), "still going on"))
			.thenExecute(() -> {
				helper.assertTrue(foughtBack[0], "nobody fought back");
				helper.assertTrue(redOne.body().isSpawned() && redTwo.body().isSpawned(), "the attackers lost");
				helper.assertTrue(redOne.targets().isEmpty() && redTwo.targets().isEmpty(), "targets left");
				helper.assertTrue(white.body().player().getHealth() == 20.0F && !white.isFighting(), "a team that was not named got into it");
				CombatGameTest.remove(redOne, redTwo, white);
				List.of("WarReds", "WarBlues", "WarGreens", "WarWhites", "WarEmpty").forEach(name -> mod.teams().delete(mod.teams().get(name)));
			})
			.thenSucceed();
	}
}
