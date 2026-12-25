package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.remove;

import dev.apexbot.ai.ApexBot;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** {@code /heal}. */
public final class HealGameTest {
	private record Condition(ServerPlayer player, float health, int food, float saturation) {
		static Condition of(final ServerPlayer player) {
			return new Condition(player, player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel());
		}

		void restore() {
			this.player.setHealth(this.health);
			this.player.getFoodData().setFoodLevel(this.food);
			this.player.getFoodData().setSaturation(this.saturation);
		}
	}

	private static void weaken(final List<ServerPlayer> players) {
		for (ServerPlayer player : players) {
			player.setHealth(3.0F);
			player.getFoodData().setFoodLevel(5);
			player.getFoodData().setSaturation(0.0F);
		}
	}

	/** Runs it as the first player, and checks that exactly those are healed whose digit is 1. */
	private static void check(final GameTestHelper helper, final List<ServerPlayer> players, final String command, final String healed) {
		weaken(players);
		MinecraftServer server = helper.getLevel().getServer();
		CommandSourceStack source = server.createCommandSourceStack().withLevel(helper.getLevel()).withEntity(players.getFirst()).withPosition(players.getFirst().position());
		server.getCommands().performPrefixedCommand(source, command);
		for (int i = 0; i < players.size(); i++) {
			boolean expected = healed.charAt(i) == '1';
			Condition now = Condition.of(players.get(i));
			helper.assertValueEqual(now, new Condition(players.get(i), expected ? 20.0F : 3.0F, expected ? 20 : 5, expected ? 20.0F : 0.0F), "/" + command + ", player " + i);
		}
	}

	@GameTest
	public void healsWhoItShould(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5200, 10);
		ApexBot one = dummy(helper, "HealOne", corner.add(3.5, 0, 5.5), "sword");
		ApexBot two = dummy(helper, "HealTwo", corner.add(5.5, 0, 5.5), "sword");
		ApexBot three = dummy(helper, "HealThree", corner.add(7.5, 0, 5.5), "sword");
		List<ServerPlayer> players = List.of(one.body().player(), two.body().player(), three.body().player());
		// Some of these heal everybody, also in the tests next door. All in one tick, so they never notice
		List<Condition> before = helper.getLevel().getServer().getPlayerList().getPlayers().stream().map(Condition::of).toList();
		check(helper, players, "heal", "100");
		check(helper, players, "heal HealTwo", "010");
		check(helper, players, "heal healtwo HealThree", "011");
		check(helper, players, "heal @s", "100");
		check(helper, players, "heal @a[distance=..3]", "110");
		check(helper, players, "heal @a", "111");
		check(helper, players, "heal @a !HealTwo", "101");
		check(helper, players, "heal @a !HealTwo !HealOne", "001");
		check(helper, players, "heal !HealThree", "110");
		check(helper, players, "heal @a !Misspelled", "000");
		check(helper, players, "heal HealTwo !HealTwo", "000");
		before.forEach(Condition::restore);
		remove(one, two, three);
		helper.succeed();
	}
}
