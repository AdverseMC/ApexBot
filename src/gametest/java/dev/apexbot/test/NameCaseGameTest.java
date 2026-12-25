package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.mod;
import static dev.apexbot.test.CombatGameTest.run;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.minecraft.SessionService;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.config.JsonFile;
import dev.apexbot.entity.FakePlayerManager;
import dev.apexbot.network.SkinLookup;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Services;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** Upper and lower case in names: bots get the one of the account, and commands do not care. */
public final class NameCaseGameTest {
	private static final Component DONE = Component.literal("Test finished");

	/** Knows that the account is called "CamelCase", but does not tell its skin. */
	private static SkinLookup mojang() {
		GameProfileRepository names = (GameProfileRepository)Proxy.newProxyInstance(NameCaseGameTest.class.getClassLoader(), new Class<?>[] {GameProfileRepository.class}, (proxy, method, args) -> {
			((ProfileLookupCallback)args[1]).onProfileLookupSucceeded("CamelCase", UUID.randomUUID());
			return null;
		});
		SessionService skins = (SessionService)Proxy.newProxyInstance(NameCaseGameTest.class.getClassLoader(), new Class<?>[] {SessionService.class}, (proxy, method, args) -> null);
		return new SkinLookup(new Services(skins, null, names, null, null));
	}

	@GameTest(maxTicks = 200)
	public void takesTheNameOfTheAccount(final GameTestHelper helper) {
		Vec3 spot = arena(helper, 6400, 6).add(3, 0, 3);
		ApexBots mod = mod(helper);
		PlayerTeam team = mod.teams().create("casing");
		helper.getLevel().getServer().getScoreboard().addPlayerToTeam("camelcase", team);
		SkinLookup lookup = mojang();
		FakePlayerManager bodies = new FakePlayerManager(helper.getLevel().getServer(), lookup, () -> true);
		CompletableFuture<BotBody> spawned = bodies.spawnWithSkin(BotSpawnRequest.of("camelcase", helper.getLevel(), spot, 0.0F, 0.0F));
		helper.startSequence()
			.thenWaitUntil(() -> helper.assertTrue(spawned.isDone(), "not there"))
			.thenExecute(() -> {
				BotBody bot = spawned.join();
				helper.assertValueEqual(bot.name(), "CamelCase", "name");
				helper.assertTrue(bot.uuid().equals(BotSpawnRequest.of("CamelCase", helper.getLevel(), spot, 0.0F, 0.0F).uuid()), "not the UUID of that name");
				helper.assertTrue(bodies.get("CAMELcase") == bot, "not found by name");
				helper.assertTrue(bot.player().getTeam() == team && team.getPlayers().size() == 1, "in the team: " + team.getPlayers());
				bot.despawn(DONE);
				lookup.close();
				mod.teams().delete(team);
			})
			.thenSucceed();
	}

	@GameTest
	public void commandsIgnoreCase(final GameTestHelper helper) throws Exception {
		Vec3 corner = arena(helper, 6420, 6);
		ApexBots mod = mod(helper);
		BotBody one = mod.bodies().spawn(BotSpawnRequest.of("MixedOne", helper.getLevel(), corner.add(2, 0, 2), 0.0F, 0.0F));
		BotBody two = mod.bodies().spawn(BotSpawnRequest.of("MixedTwo", helper.getLevel(), corner.add(4, 0, 4), 0.0F, 0.0F));
		helper.assertValueEqual(run(helper, "apexbot difficulty hard @a[name=MixedOne] MIXEDTWO !mixedone"), 1, "bots changed");
		helper.assertTrue(mod.manager().of(two).difficulty().equals("hard") && !mod.manager().of(one).difficulty().equals("hard"), "the wrong one");
		helper.assertValueEqual(run(helper, "apexbot start mixedone mixedone MIXEDTWO"), 1, "bots started");
		helper.assertTrue(mod.manager().of(one).targets().size() == 1, "targets");
		helper.assertValueEqual(run(helper, "apexbot kill MIXEDone mixedTWO"), 2, "bots removed");
		helper.succeed();
	}

	/** Settings from when the bot was still called "savedone". */
	@GameTest(maxTicks = 600)
	public void savesTheNewName(final GameTestHelper helper) throws Exception {
		Vec3 corner = arena(helper, 6440, 6);
		ApexBots mod = mod(helper);
		mod.manager().loadSettings("savedone", JsonParser.parseString("{\"difficulty\": \"hard\"}").getAsJsonObject());
		BotBody bot = mod.bodies().spawn(BotSpawnRequest.of("SavedOne", helper.getLevel(), corner.add(3, 0, 3), 0.0F, 0.0F));
		helper.assertValueEqual(mod.manager().of(bot).difficulty(), "hard", "difficulty");
		run(helper, "apexbot difficulty extreme savedONE");
		Path file = helper.getLevel().getServer().getWorldPath(LevelResource.ROOT).resolve("apexbot/bots.json");
		helper.startSequence()
			.thenWaitUntil(() -> {
				JsonObject json = new JsonFile(file).read();
				JsonObject bots = json == null ? new JsonObject() : json.getAsJsonObject("bots");
				helper.assertTrue(bots.has("SavedOne") && bots.getAsJsonObject("SavedOne").has("in_world") && !bots.has("savedone"), "not saved as SavedOne");
				helper.assertValueEqual(bots.getAsJsonObject("SavedOne").get("difficulty").getAsString(), "extreme", "saved difficulty");
			})
			.thenExecute(() -> run(helper, "apexbot kill savedone"))
			.thenSucceed();
	}
}