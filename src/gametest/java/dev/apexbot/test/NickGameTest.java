package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.remove;

import com.mojang.authlib.properties.Property;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.JsonFile;
import dev.apexbot.network.SkinLookup.Account;
import dev.apexbot.nick.Nicknames;
import dev.apexbot.team.TeamFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/** Nicknames, without asking Mojang. The whole command, and what clients see, is checked by {@link InGameTest}. */
public final class NickGameTest {
	private static Account account(final String name) {
		return new Account(name, Optional.of(new Property("textures", "skin of " + name, "signature")));
	}

	private static ServerPlayer player(final ApexBot bot) {
		return bot.body().player();
	}

	private static void run(final GameTestHelper helper, final String command) {
		MinecraftServer server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(helper.getLevel()), command);
	}

	private static int score(final GameTestHelper helper, final Objective objective, final String name) {
		var score = helper.getLevel().getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(name), objective);
		return score == null ? -1 : score.value();
	}

	@GameTest
	public void changesNameAndSkinAndBack(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5300, 10);
		ApexBot bot = dummy(helper, "NickOne", corner.add(3.5, 0, 5.5), "sword");
		Nicknames nicknames = ApexBots.of(helper.getLevel().getServer()).nicknames();
		ServerPlayer player = player(bot);
		UUID id = player.getUUID();
		nicknames.set(player, account("Famous1"));
		helper.assertValueEqual(player.getName().getString(), "Famous1", "name");
		helper.assertTrue(player.getGameProfile().properties().get("textures").iterator().next().value().equals("skin of Famous1"), "wrong skin");
		helper.assertTrue(player.getUUID().equals(id) && player.getGameProfile().id().equals(id), "UUID changed");
		helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayerByName("famous1") == player, "vanilla does not find it");
		helper.assertTrue(bot.name().equals("NickOne") && bot.body().label().equals("Famous1 (NickOne)"), "label: " + bot.body().label());

		// Commands take both names
		for (String name : List.of("famous1", "nickone")) {
			player.setHealth(3.0F);
			run(helper, "heal " + name);
			helper.assertValueEqual(player.getHealth(), 20.0F, "health after /heal " + name);
		}

		// Another nickname replaces it, and the real name survives that
		nicknames.set(player, account("Famous2"));
		run(helper, "unnick Famous2");
		helper.assertValueEqual(player.getName().getString(), "NickOne", "name after /unnick");
		helper.assertTrue(player.getGameProfile().properties().isEmpty() && !nicknames.hasNickname(player), "still wears the skin");
		remove(bot);
		helper.succeed();
	}

	@GameTest
	public void takesTeamsAndScoresAlong(final GameTestHelper helper) throws IOException {
		Vec3 corner = arena(helper, 5400, 10);
		ApexBots mod = ApexBots.of(helper.getLevel().getServer());
		Nicknames nicknames = mod.nicknames();
		ServerScoreboard scoreboard = helper.getLevel().getScoreboard();
		ServerPlayer one = player(dummy(helper, "NickRed1", corner.add(3.5, 0, 5.5), "sword"));
		ServerPlayer two = player(dummy(helper, "NickRed2", corner.add(5.5, 0, 5.5), "sword"));
		ServerPlayer other = player(dummy(helper, "NickBlue", corner.add(7.5, 0, 5.5), "sword"));
		PlayerTeam red = mod.teams().create("NickReds");
		PlayerTeam blue = mod.teams().create("NickBlues");
		mod.teams().add(red, one);
		mod.teams().add(red, two);
		mod.teams().add(blue, other);
		Objective kills = scoreboard.addObjective("nick_kills", ObjectiveCriteria.DUMMY, Component.literal("Kills"), ObjectiveCriteria.RenderType.INTEGER, false, null);
		scoreboard.getOrCreatePlayerScore(one, kills).set(7);

		helper.assertTrue(nicknames.problem(List.of(one, two), "Shared") == null, "teammates may share a name");
		helper.assertTrue(nicknames.problem(List.of(one, other), "Shared") != null, "enemies must not share a name");
		nicknames.set(one, account("Shared"));
		nicknames.set(two, account("Shared"));
		helper.assertTrue(nicknames.problem(List.of(other), "Shared") != null, "an enemy must not take the name");
		helper.assertTrue(one.getTeam() == red && two.getTeam() == red && red.getPlayers().equals(Set.of("Shared")), "members: " + red.getPlayers());
		helper.assertValueEqual(score(helper, kills, "Shared") + " " + score(helper, kills, "NickRed1"), "7 -1", "scores with a nickname");
		helper.assertValueEqual(nicknames.named("shared").size(), 2, "players of that name");

		// The file has the real names, because nicknames of players end when they leave
		Path file = Files.createTempDirectory("apexbot-nick").resolve("teams.json");
		new TeamFile(mod.teams(), file, nicknames::realNames).saveIfChanged();
		String saved = new JsonFile(file).read().getAsJsonObject("pb_nickreds").toString();
		helper.assertTrue(saved.contains("NickRed1") && saved.contains("NickRed2") && !saved.contains("Shared"), "saved as " + saved);

		nicknames.remove(one);
		helper.assertTrue(one.getTeam() == red && two.getTeam() == red, "lost the team");
		helper.assertValueEqual(score(helper, kills, "NickRed1"), 7, "score afterwards");
		nicknames.remove(two);
		helper.assertTrue(red.getPlayers().equals(Set.of("NickRed1", "NickRed2")), "members afterwards: " + red.getPlayers());

		// The real owner of the name is a member, but not online
		scoreboard.addPlayerToTeam("RealOwner", red);
		scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly("RealOwner"), kills).set(3);
		nicknames.set(one, account("RealOwner"));
		helper.assertTrue(nicknames.realNames("RealOwner").containsAll(List.of("RealOwner", "NickRed1")), "forgot the real one");
		nicknames.remove(one);
		helper.assertTrue(red.getPlayers().contains("RealOwner") && red.getPlayers().contains("NickRed1"), "took the real one out: " + red.getPlayers());
		helper.assertValueEqual(score(helper, kills, "RealOwner") + " " + score(helper, kills, "NickRed1"), "3 7", "scores of both");

		// Leaving ends it, too
		nicknames.set(two, account("Shared"));
		((BotBody)two).despawn(Component.literal("Test"));
		helper.assertTrue(!nicknames.hasNickname(two) && red.getPlayers().contains("NickRed2") && !red.getPlayers().contains("Shared"), "after leaving: " + red.getPlayers());

		scoreboard.removeObjective(kills);
		mod.teams().delete(red);
		mod.teams().delete(blue);
		((BotBody)one).despawn(Component.literal("Test"));
		((BotBody)other).despawn(Component.literal("Test"));
		helper.succeed();
	}

	/** Names that no account can have, so Mojang is not asked. */
	@GameTest
	public void takesAnyNameAndAnyTarget(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5600, 10);
		ApexBot one = dummy(helper, "NickAny1", corner.add(3.5, 0, 5.5), "sword");
		ApexBot two = dummy(helper, "NickAny2", corner.add(5.5, 0, 5.5), "sword");
		run(helper, "nick NickAny1 Cool Guy #1!");
		run(helper, "nick @a[name=NickAny2] Cool Guy #1!");
		helper.startSequence()
			.thenExecuteAfter(3, () -> {
				helper.assertValueEqual(one.body().label(), "Cool Guy #1! (NickAny1)", "first name");
				helper.assertValueEqual(two.body().label(), "Cool Guy #1! (NickAny2)", "second name");
				helper.assertTrue(player(one).getGameProfile().properties().isEmpty(), "has a skin");
				run(helper, "nick NickAny1 this-one-is-too-long");
				run(helper, "nick nickany1 ünï-1");
			})
			.thenExecuteAfter(3, () -> {
				helper.assertValueEqual(one.body().label(), "ünï-1 (NickAny1)", "by its real name");
				// Everyone of that name
				run(helper, "nick NickAny1 Cool Guy #1!");
			})
			.thenExecuteAfter(3, () -> {
				run(helper, "unnick \"cool guy #1!\"");
				helper.assertValueEqual(one.body().label() + two.body().label(), "NickAny1NickAny2", "after /unnick");
				remove(one, two);
			})
			.thenSucceed();
	}

	@GameTest
	public void changesOnlyTheSkin(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5700, 10);
		ApexBot bot = dummy(helper, "SkinOne", corner.add(3.5, 0, 5.5), "sword");
		Nicknames nicknames = ApexBots.of(helper.getLevel().getServer()).nicknames();
		ServerPlayer player = player(bot);
		nicknames.setSkin(player, account("Other").skin().orElseThrow());
		helper.assertValueEqual(player.getName().getString() + ", " + skin(player), "SkinOne, skin of Other", "with another skin");

		// It can be put on over a nickname, and a new nickname brings its own
		nicknames.set(player, account("Famous3"));
		helper.assertValueEqual(player.getName().getString() + ", " + skin(player), "Famous3, skin of Famous3", "with a nickname");
		nicknames.setSkin(player, account("Other").skin().orElseThrow());
		helper.assertValueEqual(player.getName().getString() + ", " + skin(player), "Famous3, skin of Other", "with both");

		run(helper, "unnick SkinOne");
		helper.assertTrue(player.getName().getString().equals("SkinOne") && player.getGameProfile().properties().isEmpty(), "after /unnick: " + player.getGameProfile());
		remove(bot);
		helper.succeed();
	}

	private static String skin(final ServerPlayer player) {
		return player.getGameProfile().properties().get("textures").iterator().next().value();
	}

	/** All in one tick, because there is only one scoreboard for all tests. */
	@GameTest
	public void showsHealthBelowNames(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5800, 10);
		ApexBots mod = ApexBots.of(helper.getLevel().getServer());
		ServerScoreboard scoreboard = helper.getLevel().getServer().getScoreboard();
		ServerPlayer one = player(dummy(helper, "Healthy1", corner.add(3.5, 0, 5.5), "sword"));
		ServerPlayer two = player(dummy(helper, "Healthy2", corner.add(5.5, 0, 5.5), "sword"));
		one.setHealth(6.5F);
		run(helper, "healthdisplay false");
		helper.assertTrue(scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME) == null && !mod.healthDisplay().isOn(), "still shown");
		run(helper, "healthdisplay true");
		Objective health = scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME);
		helper.assertTrue(health != null && health.getCriteria() == ObjectiveCriteria.HEALTH && health.getDisplayName().getString().equals("\u2764"), "shows " + health);
		helper.assertValueEqual(score(helper, health, "Healthy1") + " " + score(helper, health, "Healthy2"), "7 20", "health right away");

		// Two of the same name, and then none
		mod.nicknames().set(one, account("HealthyBoth"));
		helper.assertValueEqual(score(helper, health, "HealthyBoth") + " " + score(helper, health, "Healthy1"), "7 -1", "health with a nickname");
		mod.nicknames().set(two, account("HealthyBoth"));
		mod.nicknames().remove(one);
		mod.nicknames().remove(two);
		helper.assertValueEqual(score(helper, health, "Healthy1") + " " + score(helper, health, "Healthy2") + " " + score(helper, health, "HealthyBoth"), "7 20 -1", "health afterwards");

		// Another map's scoreboard stays when the server starts, but not when somebody asks for the health
		Objective other = scoreboard.addObjective("health_test", ObjectiveCriteria.DUMMY, Component.literal("Other"), ObjectiveCriteria.RenderType.INTEGER, false, null);
		scoreboard.setDisplayObjective(DisplaySlot.BELOW_NAME, other);
		mod.healthDisplay().start();
		helper.assertTrue(scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME) == other, "replaced the scoreboard of a map");
		run(helper, "healthdisplay true");
		helper.assertTrue(scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME).getCriteria() == ObjectiveCriteria.HEALTH, "did not come back");
		scoreboard.removeObjective(other);

		// Made with vanilla's commands
		run(helper, "healthdisplay false");
		run(helper, "scoreboard objectives add health_hp health");
		run(helper, "scoreboard objectives setdisplay below_name health_hp");
		run(helper, "healthdisplay true");
		helper.assertTrue(scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME) == scoreboard.getObjective("health_hp"), "does not use the one that is there");
		run(helper, "healthdisplay false");
		helper.assertTrue(scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME) == null && scoreboard.getObjective("health_hp") != null, "not turned off, or deleted what is not ours");
		scoreboard.removeObjective(scoreboard.getObjective("health_hp"));
		run(helper, "healthdisplay true");
		((BotBody)one).despawn(Component.literal("Test"));
		((BotBody)two).despawn(Component.literal("Test"));
		helper.succeed();
	}
}
