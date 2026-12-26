package dev.apexbot.test;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import dev.apexbot.FakePlayersMod;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotBody;
import dev.apexbot.config.Gamerule;
import dev.apexbot.teach.Act;
import dev.apexbot.team.BotTeams;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ScoreHolder;

/** Uses the commands as a player would, and closes the world while bots are still in it. */
public final class InGameTest implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		if (!System.getenv().getOrDefault("APEXBOT_PART", "1/1").startsWith("1/") || !"in-game".startsWith(System.getenv().getOrDefault("APEXBOT_ONLY", ""))) {
			return;
		}

		try {
			Files.deleteIfExists(SavingGameTest.KITS_FILE);
		} catch (IOException e) {
			throw new AssertionError(e);
		}

		List<String> chat = new CopyOnWriteArrayList<>();
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> chat.add(message.getString()));
		if (System.getenv("APEXBOT_CROWD") != null) {
			SavingGameTest.installKits();
			this.crowds(context, chat);
			return;
		}

		if (System.getenv("APEXBOT_TEACH") != null) {
			this.teaching(context, chat);
			return;
		}

		List<BotBody> leftBehind;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "bot verify");
			context.waitTicks(20);
			context.getInput().lookAt(0.0F, 0.0F);
			context.getInput().holdKeyFor(options -> options.keyJump, 1);
			context.waitTicks(20);
			context.getInput().holdKey(options -> options.keyUp);
			context.getInput().holdKeyFor(options -> options.keySprint, 60);
			context.getInput().releaseKey(options -> options.keyUp);
			context.waitTicks(10);
			context.getInput().holdKeyFor(options -> options.keyShift, 20);
			context.waitTicks(200);

			List<String> results = chat.stream().filter(line -> line.contains(": you ")).toList();
			results.forEach(line -> System.out.println("[verify] " + line));
			check(results.size() == 6 && results.stream().allMatch(line -> line.endsWith("match")), "/bot verify reported: " + results);

			// Needs the internet: a well-known account's skin, and its name with the capital letter
			this.command(context, "apexbot spawn notch");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Spawned Notch")), 400);
			context.waitTicks(20);
			String skin = context.computeOnClient(
				client -> client.getConnection().getOnlinePlayers().stream().filter(player -> player.getProfile().name().equals("Notch"))
					.map(player -> player.getProfile().properties().containsKey("textures") + ", drawn as " + player.getSkin().body().texturePath())
					.findFirst().orElse("missing")
			);
			System.out.println("[skin] Notch has a skin: " + skin);
			context.takeScreenshot("skin");
			this.command(context, "kit list");
			context.waitTicks(5);
			check(chat.stream().anyMatch(line -> line.startsWith("There are no kits yet")) && Files.notExists(SavingGameTest.KITS_FILE), "there are kits nobody made: " + chat);
			SavingGameTest.installKits();
			this.command(context, "kit give diamond_smp Notch");
			this.command(context, "kit equip diamond_smp");
			this.command(context, "kit create Mine");
			this.command(context, "apexbot start NOTCH @a !notch");
			context.waitTicks(100);
			context.takeScreenshot("fight");
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).manager().get("Notch").isFighting()), "Notch does not fight");
			this.command(context, "apexbot kill");

			this.command(context, "bot spawn Alpha");
			this.command(context, "bot spawn Beta ~3 ~ ~");
			this.command(context, "bot spawn Gamma ~-3 ~ ~");
			context.waitFor(client -> chat.stream().filter(line -> line.matches("Spawned (Alpha|Beta|Gamma)")).count() == 3, 600);
			this.command(context, "bot keys Beta forward sprint jump");
			context.waitTicks(20);
			this.command(context, "list");
			this.command(context, "bot list");
			context.waitTicks(5);
			check(chat.stream().anyMatch(line -> line.contains("4 of a max") && line.contains("Alpha") && line.contains("Gamma")), "/list does not show the bots: " + chat);
			check(chat.stream().anyMatch(line -> line.startsWith("3 bots: ") && line.contains("Alpha") && line.contains("Beta") && line.contains("Gamma")), "/bot list: " + chat);
			check(context.computeOnClient(client -> client.getConnection().getOnlinePlayers().size()) == 4, "bots missing from the Tab list");
			check(context.computeOnClient(client -> client.level.players().size()) == 4, "the client cannot see the bots");
			this.orders(context, world, chat);
			context.takeScreenshot("bots");
			leftBehind = world.getServer().computeOnServer(server -> List.copyOf(FakePlayersMod.bodies(server).all()));
		}

		this.pauseGame(context);
		// Not isSpawned: vanilla may take them out before the mod does, and then they never disconnect
		check(leftBehind.size() == 3 && leftBehind.stream().allMatch(bot -> bot.player().isRemoved()), "bots survived closing the world");
		this.reopenWorld(context, chat);
		this.nicknames(context, chat);
		this.completions(context, chat);
		this.skinsAndHealth(context, chat);
		this.crowds(context, chat);
		this.invsee(context, chat);
		this.teaching(context, chat);
		System.out.println("[in-game] all checks passed");
	}

	/** {@code /bot} without names means every bot. */
	private void orders(final ClientGameTestContext context, final TestSingleplayerContext world, final List<String> chat) {
		this.command(context, "bot keys Beta");
		this.command(context, "bot sneak");
		context.waitTicks(5);
		check(world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().all().stream().allMatch(bot -> bot.player().isCrouching())), "/bot sneak: not all are sneaking");
		check(chat.stream().anyMatch(line -> line.startsWith("Sneaking: ") && line.contains("Gamma")), "/bot sneak said: " + chat);
		this.command(context, "bot unsneak");
		this.command(context, "bot go ~8 ~ ~ Beta");
		context.waitFor(client -> chat.contains("Beta has arrived"), 400);
		this.command(context, "bot follow @p");
		context.waitTicks(100);
		check(world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().all().stream()
			.allMatch(bot -> bot.player().distanceTo(server.getPlayerList().getPlayerByName("Player0")) < 5.0F)), "/bot follow: not all are here");
		this.command(context, "bot stop");
		context.waitTicks(3);
		check(world.getServer().computeOnServer(server -> ApexBots.of(server).manager().all().stream().noneMatch(bot -> bot.orders().isTravelling())), "/bot stop: still following");
		List<String> offered = complete(context, "bot attack ");
		check(offered.containsAll(List.of("once", "continuous", "interval", "Alpha", "Beta")), "/bot attack offers " + offered);
		check(complete(context, "bot follow ").contains("Alpha"), "/bot follow offers " + complete(context, "bot follow "));
	}

	/** What a bot in the server tests cannot show: that a real client's clicks and keys arrive as the recorder expects them. */
	private void teaching(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			world.getServer().runCommand("execute at @p run tp @p ~ ~ ~ 0 0");
			for (String item : List.of("hotbar.0 with wooden_axe", "hotbar.1 with stick", "hotbar.2 with mace", "hotbar.3 with wind_charge 64")) {
				world.getServer().runCommand("item replace entity @p " + item);
			}

			context.waitTicks(10);
			// Something in front of the player, selected with real clicks
			var input = context.getInput();
			var low = world.getServer().computeOnServer(server -> server.getPlayerList().getPlayerByName("Player0").blockPosition()).offset(-1, 0, 3);
			for (String block : List.of("~-1 ~ ~3 oak_stairs[facing=east]", "~ ~ ~3 chest", "~1 ~ ~3 stone", "~1 ~1 ~3 oak_log[axis=x]")) {
				world.getServer().runCommand("execute at @p run setblock " + block);
			}

			context.waitTicks(10);
			this.click(context, low, true);
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("First corner: " + low.toShortString())), 100);
			// Changes nothing else, not even in creative mode
			world.getServer().runCommand("gamemode creative @a");
			input.holdKeyFor(options -> options.keyHotbarSlots[1], 1);
			context.waitTicks(5);
			this.click(context, low.offset(1, 0, 0), true);
			this.click(context, low.offset(1, 0, 0), false);
			context.waitTicks(10);
			check(context.computeOnClient(client -> client.gui.screen() == null), "the chest was opened");
			check(world.getServer().computeOnServer(server -> server.overworld().getBlockState(low.offset(1, 0, 0)).is(Blocks.CHEST)), "the chest is gone");
			List<String> items = complete(context, "bot build tool_item set ");
			check(items.size() >= BuiltInRegistries.ITEM.size() - 1, "Tab offers " + items.size() + " of " + BuiltInRegistries.ITEM.size() + " items");
			this.command(context, "bot build tool_item set mace");
			context.waitTicks(5);
			int before = chat.size();
			this.click(context, low, false);
			context.waitTicks(5);
			check(chat.size() == before, "the stick still selects: " + chat.getLast());
			input.holdKeyFor(options -> options.keyHotbarSlots[2], 1);
			context.waitTicks(5);
			this.click(context, low, true);
			this.click(context, low.offset(2, 1, 0), false);
			context.waitFor(client -> chat.stream().anyMatch(line -> line.endsWith("Selected 3 x 2 x 1")), 100);
			this.command(context, "bot build tool_item set wooden_axe");
			context.waitTicks(15);
			context.takeScreenshot("selection");
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "bot build save Hut");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Saved build Hut: 4 blocks")), 100);
			this.command(context, "bot build info Hut");
			this.command(context, "bot spawn Mimic ~12 ~ ~");
			context.waitFor(client -> chat.contains("Spawned Mimic"), 600);
			// It suggests the block the player looks at
			var looked = low.offset(1, 0, 0);
			this.lookAt(context, looked);
			context.waitTicks(3);
			check(complete(context, "bot build start Hut ").stream().anyMatch(text -> text.startsWith(String.valueOf(looked.getX()))), "/bot build start offers " + complete(context, "bot build start Hut "));
			check(complete(context, "bot build start Hut ~ ~ ~ ").equals(List.of("creative", "survival")), "/bot build start offers the modes " + complete(context, "bot build start Hut ~ ~ ~ "));
			var center = low.offset(1, 0, 6);
			this.command(context, "bot build start Hut " + center.getX() + " " + center.getY() + " " + center.getZ() + " creative 2");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Finished Hut")), 1200);
			System.out.println("[in-game] " + chat.stream().filter(line -> line.contains("Hut")).toList());
			context.takeScreenshot("hut");
			world.getServer().runOnServer(server -> {
				for (BlockPos cell : BlockPos.betweenClosed(-1, 0, 0, 1, 1, 0)) {
					var wanted = server.overworld().getBlockState(low.offset(1, 0, 0).offset(cell));
					var built = server.overworld().getBlockState(center.offset(cell));
					check(wanted == built, "the copy has " + built + " at " + cell.toShortString() + " instead of " + wanted);
				}
			});
			// A flick of the mouse down to the feet and up again, which no tick has seen
			input.lookAt(-90.0F, 20.0F);
			input.holdKeyFor(options -> options.keyHotbarSlots[3], 1);
			this.command(context, "apexbot move record Flick");
			// Only a skin with a valid signature gets there. Otherwise it stays one of the default skins
			context.waitFor(client -> client.level.players().stream().anyMatch(player -> player.getName().getString().equals("Apprentice") && player.getSkin().body().texturePath().getPath().startsWith("skins/")), 400);
			context.waitTicks(10);
			context.takeScreenshot("apprentice");
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().get("Apprentice") != null), "no Apprentice");
			input.lookAt(-90.0F, 90.0F);
			input.holdKey(options -> options.keyJump);
			input.holdKeyFor(options -> options.keyUse, 1);
			input.releaseKey(options -> options.keyJump);
			input.lookAt(-90.0F, 20.0F);
			input.holdKeyFor(options -> options.keyHotbarSlots[2], 1);
			input.holdKeyFor(options -> options.keyUp, 20);
			context.waitTicks(30);
			this.command(context, "apexbot move record stop");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Saved move Flick")), 100);
			world.getServer().runOnServer(server -> {
				var recording = ApexBots.of(server).moves().get("flick");
				var act = recording.acts().stream().filter(one -> one.kind() == Act.Kind.USE).findFirst().orElseThrow();
				double rise = recording.frames().stream().mapToDouble(frame -> frame.pos().y).max().orElseThrow() - recording.frames().getFirst().pos().y;
				System.out.println("[in-game] wind charge at pitch " + act.pitch() + ", rose " + rise + " blocks");
				check(act.item().is(Items.WIND_CHARGE) && act.pitch() > 85.0F && rise > 3.0, "recorded " + act + ", rose " + rise);
			});
			this.command(context, "apexbot spawn Pupil");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Spawned Pupil")), 600);
			List<String> offered = complete(context, "apexbot move teach ");
			check(offered.contains("Flick"), "/apexbot move teach offers " + offered);
			check(complete(context, "apexbot move forget Flick ").isEmpty(), "nobody knows it yet, but /apexbot move forget offers " + complete(context, "apexbot move forget Flick "));
			this.command(context, "apexbot move teach Flick Pupil");
			context.waitTicks(5);
			List<String> pupils = complete(context, "apexbot move forget Flick ");
			check(pupils.equals(List.of("Pupil")), "/apexbot move forget offers " + pupils);
			check(!complete(context, "apexbot move teach Flick ").contains("Mimic"), "/apexbot move teach offers bots that cannot fight");
			this.command(context, "apexbot gamerule combo auto Pupil");
			this.command(context, "apexbot gamerule xbow false Pupil");
			this.command(context, "apexbot move info Flick");
			this.command(context, "apexbot stats Pupil");
			context.waitTicks(5);
			context.takeScreenshot("colors");
			this.command(context, "apexbot move delete Flick");
			this.command(context, "bot build delete Hut");
			context.waitTicks(5);
			check(chat.stream().anyMatch(line -> line.startsWith("Taught Flick to Pupil")) && chat.contains("Deleted build Hut"), "commands said " + chat);
		}

		System.out.println("[in-game] bots build and repeat what a real player selected and did");
	}

	private void lookAt(final ClientGameTestContext context, final BlockPos block) {
		Vec3 way = context.computeOnClient(client -> Vec3.atCenterOf(block).subtract(client.player.getEyePosition()));
		context.getInput().lookAt((float)Math.toDegrees(Math.atan2(-way.x, way.z)), (float)-Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
	}

	private void click(final ClientGameTestContext context, final BlockPos block, final boolean left) {
		this.lookAt(context, block);
		context.waitTicks(2);
		context.getInput().holdKeyFor(options -> left ? options.keyAttack : options.keyUse, 1);
		context.waitTicks(6);
	}

	/** Pausing singleplayer in the middle of a fall and a fight: everybody stays where they are, and then carries on. */
	private void pauseGame(final ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "apexbot spawn Faller");
			this.command(context, "apexbot spawn Fighter");
			context.waitFor(client -> client.level.players().size() == 3, 600);
			world.getServer().runCommand("effect give @a resistance infinite 4 true");
			this.command(context, "apexbot start Fighter @p");
			world.getServer().runCommand("execute at Player0 run tp Faller ~20 ~30 ~");
			context.waitTicks(15);
			context.setScreen(() -> new PauseScreen(true));
			context.waitTicks(3);
			List<Vec3> before = world.getServer().computeOnServer(InGameTest::motion);
			check(world.getServer().computeOnServer(MinecraftServer::isPaused), "the game is not paused");
			context.waitTicks(40);
			List<Vec3> after = world.getServer().computeOnServer(InGameTest::motion);
			check(before.equals(after), "bots moved while the game was paused: " + before + " -> " + after);
			check(before.get(1).y < -0.5, "was not falling: " + before);
			context.setScreen(() -> null);
			context.waitTicks(4);
			List<Vec3> resumed = world.getServer().computeOnServer(InGameTest::motion);
			double fallen = before.getFirst().y - resumed.getFirst().y;
			check(fallen > 1.0 && fallen < 8.0 && resumed.get(1).y < before.get(1).y, "did not fall on from there: " + before + " -> " + resumed);
			context.waitTicks(60);
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().get("Faller").player().onGround()), "never landed");
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).manager().get("Fighter").isFighting()), "stopped fighting");
		}

		System.out.println("[in-game] bots pause with the game");
	}

	/** Position and velocity of both bots. */
	private static List<Vec3> motion(final MinecraftServer server) {
		return Stream.of("Faller", "Fighter").map(name -> ApexBots.of(server).bodies().get(name).player())
			.flatMap(player -> Stream.of(player.position(), player.getDeltaMovement())).toList();
	}

	/** Everything has to be as it was after closing a world, in the middle of a fight, and opening it again. */
	private void reopenWorld(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		TestWorldSave save;
		Vec3 position;
		String skin;
		float health;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "apexbot spawn Notch");
			this.command(context, "apexbot spawn Leaver");
			context.waitFor(client -> chat.stream().filter(line -> line.startsWith("Spawned ")).count() == 2, 600);
			for (String command : List.of(
				"kit Mine Notch", "difficulty extreme Notch", "gamerule pearling false Notch", "gamerule combo auto Notch", "gamerule strafing false",
				"team create Reds", "team add Reds Notch Leaver", "gamerule friendly_fire true", "gamerule friendly_fire false Reds", "team create Greens", "difficulty easy Leaver", "combat_mode diamond_smp Notch", "start Notch @p"
			)) {
				this.command(context, "apexbot " + command);
			}

			this.command(context, "team add blues");
			this.command(context, "bot spawn Walker ~20 ~ ~");
			context.waitFor(client -> chat.contains("Spawned Walker"), 600);
			this.command(context, "team join blues Walker");
			this.command(context, "apexbot kill Leaver");
			world.getServer().runCommand("effect give Player0 resistance infinite 4 true");
			world.getServer().runOnServer(server -> ApexBots.of(server).manager().get("Notch").body().player().setHealth(15.0F));
			// Settings must not wait for the world to be closed: it might crash
			context.waitTicks(110);
			Path folder = world.getServer().computeOnServer(server -> server.getWorldPath(LevelResource.ROOT).resolve("apexbot"));
			check(read(folder.resolve("bots.json")).contains("extreme"), "settings not saved while playing");
			check(read(folder.resolve("teams.json")).contains("Leaver"), "teams not saved while playing");
			this.command(context, "apexbot stop");
			context.waitTicks(20);
			position = world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().get("Notch").player().position());
			health = world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().get("Notch").player().getHealth());
			skin = world.getServer().computeOnServer(server -> skin(ApexBots.of(server).bodies().get("Notch")));
			this.command(context, "apexbot start NOTCH @a !notch");
		}

		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksDownload();
			context.waitTicks(10);
			world.getServer().runOnServer(server -> {
				ApexBots mod = ApexBots.of(server);
				check(mod.bodies().all().size() == 2 && mod.bodies().get("Leaver") == null, "wrong bots: " + mod.bodies().all());
				ApexBot bot = mod.manager().get("Notch");
				check(bot != null, "Notch did not come back");
				ServerPlayer player = bot.body().player();
				check(bot.difficulty().equals("extreme") && bot.mode().id().equals("diamond_smp"), "is " + bot.difficulty() + ", " + bot.mode());
				check(Boolean.FALSE.equals(bot.rules().get(Gamerule.PEARLING)) && bot.rules().isSet(Gamerule.COMBO) && bot.rules().get(Gamerule.COMBO) == null, "lost its gamerules");
				check(Boolean.FALSE.equals(mod.manager().globalRules().get(Gamerule.STRAFING)), "lost the gamerules for all bots");
				check(!bot.isFighting(), "is still fighting");
				check(player.position().distanceTo(position) < 4.0, "is at " + player.position() + ", was at " + position);
				check(player.getInventory().getItem(0).is(Items.DIAMOND_SWORD) && player.getInventory().getItem(38).is(Items.DIAMOND_CHESTPLATE), "lost its items");
				check(player.getHealth() >= Math.min(health, 14.0F) - 8.0F && player.getHealth() <= 20.0F, "health " + player.getHealth());
				check(skin(bot.body()).equals(skin), "looks different");
				check(BotTeams.of(player) != null && BotTeams.displayName(BotTeams.of(player)).equals("reds"), "not in its team");
				check(!mod.teams().get("reds").isAllowFriendlyFire() && mod.teams().get("greens").isAllowFriendlyFire(), "friendly fire is different");
				check(Boolean.FALSE.equals(mod.teams().ownFriendlyFire(mod.teams().get("reds"))) && mod.teams().ownFriendlyFire(mod.teams().get("greens")) == null, "friendly fire is set for the wrong team");
				check(mod.teams().get("reds").getPlayers().contains("Leaver"), "the team forgot a member who is not there");
				check(mod.bodies().get("Walker").player().getTeam() != null && mod.bodies().get("Walker").player().getTeam().getName().equals("blues"), "lost its vanilla team");
				check(mod.kits().names().contains("Mine"), "lost a kit");
			});
			check(context.computeOnClient(client -> client.getConnection().getOnlinePlayers().size()) == 3, "bots missing from the Tab list");
			this.command(context, "apexbot start NOTCH @a !notch");
			context.waitTicks(20);
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).manager().get("Notch").isFighting()), "does not fight after coming back");
			this.command(context, "apexbot debug Notch");
			context.waitTicks(5);
			check(chat.stream().anyMatch(line -> line.contains("Notch: ") && line.contains("Melee: ")), "no answer to /apexbot debug");
			context.takeScreenshot("debug");
			this.command(context, "apexbot team remove Reds Leaver");
			context.takeScreenshot("reopened");
		}

		System.out.println("[in-game] everything came back after reopening the world");
	}

	/** Names and skins as the client shows them. Needs the internet, like the skin above. */
	private void nicknames(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "bot spawn Alpha ~ ~ ~3");
			this.command(context, "bot spawn Beta ~2 ~ ~3");
			context.waitFor(client -> chat.contains("Spawned Alpha") && chat.contains("Spawned Beta"), 600);
			this.command(context, "give @s diamond 5");
			this.command(context, "experience set @s 7 levels");
			this.command(context, "effect give @s speed infinite 1");
			this.command(context, "tp @s ~0.3 ~ ~0.2 20 10");
			context.waitTicks(20);
			String realName = context.computeOnClient(client -> client.player.getGameProfile().name());
			Vec3 before = context.computeOnClient(client -> client.player.position());

			this.command(context, "nick Alpha nOTCh");
			context.waitFor(client -> chat.contains("Alpha is now Notch"), 600);
			context.waitTicks(10);
			String seen = context.computeOnClient(client -> client.level.players().stream().map(player -> player.getName().getString() + "=" + player.getSkin().body().texturePath()).sorted().toList().toString());
			System.out.println("[in-game] players in the world: " + seen);
			check(seen.contains("Notch=") && !seen.contains("Alpha="), "the client still sees " + seen);

			// Everyone at once, the player included
			this.command(context, "nick @a[name=!Beta] jeb_");
			context.waitFor(client -> chat.contains("2 players are now jeb_"), 600);
			context.waitTicks(40);
			List<String> tabList = context.computeOnClient(client -> client.getConnection().getOnlinePlayers().stream().map(info -> info.getProfile().name()).sorted().toList());
			check(tabList.equals(List.of("Beta", "jeb_", "jeb_")), "Tab list: " + tabList);
			String own = context.computeOnClient(client -> client.player.getSkin().body().texturePath().toString());
			String bot = context.computeOnClient(
				client -> client.level.players().stream().filter(player -> player != client.player && player.getName().getString().equals("jeb_")).findFirst().orElseThrow().getSkin().body().texturePath().toString()
			);
			check(own.equals(bot), "own skin is " + own + ", the bot's is " + bot);
			Vec3 after = context.computeOnClient(client -> client.player.position());
			check(before.distanceTo(after) < 0.01, "moved from " + before + " to " + after);
			String state = context.computeOnClient(client -> client.player.getInventory().getItem(0) + ", level " + client.player.experienceLevel
				+ ", effects " + client.player.getActiveEffects().size() + ", yaw " + Math.round(client.player.getYRot()) + ", screen " + client.gui.screen());
			check(state.equals("5 minecraft:diamond, level 7, effects 1, yaw 20, screen null"), "after the change: " + state);
			context.getInput().holdKeyFor(options -> options.keyUp, 20);
			context.waitTicks(10);
			Vec3 walked = context.computeOnClient(client -> client.player.position());
			Vec3 onServer = world.getServer().computeOnServer(server -> server.getPlayerList().getPlayers().stream().filter(player -> !(player instanceof BotBody)).findFirst().orElseThrow().position());
			check(walked.distanceTo(after) > 2.0 && walked.distanceTo(onServer) < 0.1, "cannot walk: " + after + " -> " + walked + ", server " + onServer);
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(5);
			context.takeScreenshot("nicknames");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));

			// Still the owner, with commands. A bot of the same name leaving must not close the world
			this.command(context, "nick Beta jeb_");
			context.waitFor(client -> chat.contains("Beta is now jeb_"), 600);
			this.command(context, "bot remove Beta");
			context.waitTicks(20);
			check(chat.contains("Removed jeb_ (Beta)") && world.getServer().computeOnServer(MinecraftServer::isRunning), "the world closed, or no answer: " + chat);
			this.command(context, "nick Alpha This_Is_Nobody_");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("jeb_ is now This_Is_Nobody_, with a default skin")), 600);
			context.waitTicks(10);
			String unknown = context.computeOnClient(
				client -> client.level.players().stream().filter(player -> player.getName().getString().equals("This_Is_Nobody_")).findFirst().orElseThrow().getSkin().body().texturePath().toString()
			);
			check(unknown.startsWith("minecraft:textures/entity/player/"), "skin of an account that does not exist: " + unknown);
			this.command(context, "nick Alpha Cool Guy #1!");
			context.waitTicks(10);
			check(context.computeOnClient(client -> client.level.players().stream().anyMatch(player -> player.getName().getString().equals("Cool Guy #1!"))), "no name with spaces: " + chat);
			this.command(context, "nick Alpha jeb_");
			context.waitFor(client -> chat.contains("Cool Guy #1! is now jeb_"), 600);
			this.command(context, "unnick");
			context.waitTicks(30);
			check(chat.contains("jeb_ is " + realName + " again"), "/unnick: " + chat);
			check(context.computeOnClient(client -> client.getConnection().getOnlinePlayers().stream().anyMatch(info -> info.getProfile().name().equals(realName))), "not back in the Tab list");

			// A player's nickname ends with the visit, a bot's does not
			this.command(context, "nick @s Notch");
			context.waitFor(client -> chat.contains(realName + " is now Notch"), 600);
		}

		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksDownload();
			context.waitTicks(10);
			List<String> names = context.computeOnClient(client -> client.getConnection().getOnlinePlayers().stream().map(info -> info.getProfile().name()).sorted().toList());
			check(names.size() == 2 && names.contains("jeb_") && !names.contains("Notch") && !names.contains("Alpha"), "after reopening: " + names);
			this.command(context, "unnick Alpha");
			context.waitTicks(5);
			check(chat.contains("jeb_ is Alpha again"), "/unnick after reopening: " + chat);
			check(context.computeOnClient(client -> client.player.getInventory().getItem(0).is(Items.DIAMOND)), "lost the inventory");
		}

		System.out.println("[in-game] nicknames work");
	}

	/** The screen of {@code /invsee}: what it shows, clicks, changes while it is open, and closing by itself. */
	private void invsee(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "bot spawn Alpha ~ ~ ~3");
			context.waitFor(client -> chat.contains("Spawned Alpha"), 600);
			this.command(context, "kit give diamond_smp Alpha");
			this.command(context, "give @s diamond 5");
			this.command(context, "invsee Alpha");
			context.waitFor(client -> client.player.containerMenu.slots.size() == 90, 100);
			context.waitTicks(5);
			String title = context.computeOnClient(client -> client.gui.screen().getTitle().getString());
			check(title.equals("Alpha's inventory"), "title: " + title);
			sameOnBothSides(context, world);
			context.takeScreenshot("invsee");

			// Shift-click the sword out and the diamonds in, and take the helmet
			click(context, 27, 0, ContainerInput.QUICK_MOVE);
			click(context, 81, 0, ContainerInput.QUICK_MOVE);
			click(context, 36, 0, ContainerInput.PICKUP);
			context.waitTicks(5);
			sameOnBothSides(context, world);
			check(context.computeOnClient(client -> client.player.containerMenu.getCarried().is(Items.DIAMOND_HELMET)), "no helmet on the cursor");
			check(world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().get("Alpha").player().getInventory().getItem(39).isEmpty()), "still wears the helmet");
			// Glass: the client may think it can be taken, and has to be corrected
			click(context, 81, 0, ContainerInput.PICKUP);
			click(context, 53, 0, ContainerInput.PICKUP);
			click(context, 50, 0, ContainerInput.QUICK_MOVE);
			context.waitTicks(5);
			sameOnBothSides(context, world);
			check(context.computeOnClient(client -> client.player.containerMenu.getSlot(53).hasItem()), "the glass is gone");

			world.getServer().runCommand("item replace entity Alpha hotbar.0 with minecraft:golden_apple 7");
			context.waitTicks(5);
			sameOnBothSides(context, world);
			// The bot may put it into another slot
			List<String> shown = context.computeOnClient(client -> client.player.containerMenu.getItems().subList(0, 54).stream().map(Object::toString).toList());
			check(shown.contains("7 minecraft:golden_apple"), "does not show changes: " + shown);
			world.getServer().runCommand("bot remove Alpha");
			context.waitTicks(10);
			check(context.computeOnClient(client -> client.gui.screen() == null), "still open although the bot has left");
			this.command(context, "invsee @s");
			context.waitTicks(5);
			check(context.computeOnClient(client -> client.gui.screen() == null) && chat.stream().anyMatch(line -> line.startsWith("That is you")), "/invsee @s: " + chat);
		}

		System.out.println("[in-game] /invsee works");
	}

	/** What Tab offers. After a respawn, vanilla goes on asking on behalf of the player object from before. */
	private void completions(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamerule immediate_respawn true");
			this.command(context, "bot spawn Alpha ~ ~ ~3");
			context.waitFor(client -> chat.contains("Spawned Alpha"), 600);
			String name = context.computeOnClient(client -> client.player.getGameProfile().name());
			checkCompletions(context, name, "at first");
			this.command(context, "nick @s Notch");
			context.waitFor(client -> chat.contains(name + " is now Notch"), 600);
			checkCompletions(context, "Notch", "with a nickname");
			this.command(context, "kill @s");
			context.waitTicks(40);
			checkCompletions(context, "Notch", "after dying");
			this.command(context, "unnick");
			context.waitTicks(20);
			checkCompletions(context, name, "after /unnick");
			this.command(context, "nick @s jeb_");
			context.waitFor(client -> chat.contains(name + " is now jeb_"), 600);
			checkCompletions(context, "jeb_", "with another nickname");
		}

		System.out.println("[in-game] completions work");
	}

	private static void checkCompletions(final ClientGameTestContext context, final String name, final String when) {
		List<String> targets = complete(context, "nick ");
		check(targets.containsAll(List.of("@s", "@a", "@p", name, "Alpha")), when + ", /nick offers " + targets);
		check(complete(context, "nick " + name.substring(0, 2)).equals(List.of(name)), when + ", a name is not completed");
		check(complete(context, "nick @a[na").contains("name="), when + ", options of selectors are not completed");
		check(complete(context, "skin ").containsAll(List.of("@s", "@a", "@p", name, "Alpha")), when + ", /skin does not offer everyone");
		for (String command : List.of("nick @s ", "nick @s Al", "skin @s ", "skin @s Al")) {
			check(complete(context, command).isEmpty(), when + ", /" + command + " offers " + complete(context, command));
		}

		check(complete(context, "healthdisplay ").equals(List.of("false", "true")), when + ", /healthdisplay offers " + complete(context, "healthdisplay "));
		List<String> healed = complete(context, "heal ");
		check(healed.containsAll(List.of("@s", "@a", name, "Alpha")), when + ", /heal offers " + healed);
	}

	/** {@code /skin} and the health below names, as the client has them. Needs the internet. */
	private void skinsAndHealth(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode survival @a");
			this.command(context, "tp @s ~ ~ ~ 0 0");
			this.command(context, "bot spawn Alpha ~1 ~ ~4");
			this.command(context, "bot spawn Beta ~-1 ~ ~4");
			context.waitFor(client -> chat.contains("Spawned Alpha") && chat.contains("Spawned Beta"), 600);
			context.waitTicks(5);
			String name = context.computeOnClient(client -> client.player.getGameProfile().name());
			check(healthShown(context, name).equals("\u2764 20") && healthShown(context, "Alpha").equals("\u2764 20"), "health at first: " + healthShown(context, "Alpha"));

			this.command(context, "skin @a sTEVE");
			context.waitFor(client -> chat.contains("3 players now have the skin of Steve"), 600);
			context.waitTicks(40);
			String steve = skinShown(context, "Alpha");
			check(steve.startsWith("minecraft:skins/") && steve.equals(skinShown(context, "Beta")) && steve.equals(skinShown(context, name)), "not all the same: " + steve);
			this.command(context, "skin Alpha Wemmbu");
			context.waitFor(client -> chat.contains("Alpha now has the skin of Wemmbu"), 600);
			context.waitTicks(40);
			String wemmbu = skinShown(context, "Alpha");
			check(wemmbu.startsWith("minecraft:skins/") && !wemmbu.equals(steve) && steve.equals(skinShown(context, "Beta")), "Alpha wears " + wemmbu);
			this.command(context, "skin Alpha This_Is_Nobody_");
			context.waitFor(client -> chat.contains("There is no Minecraft account named This_Is_Nobody_"), 600);
			check(skinShown(context, "Alpha").equals(wemmbu), "lost the skin");

			world.getServer().runOnServer(server -> ApexBots.of(server).bodies().get("Alpha").player().setHealth(12.5F));
			context.waitTicks(5);
			check(healthShown(context, "Alpha").equals("\u2764 13"), "health after damage: " + healthShown(context, "Alpha"));
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			context.takeScreenshot("skins-and-health");
			this.command(context, "healthdisplay false");
			context.waitTicks(5);
			check(healthShown(context, "Alpha").equals("nothing"), "still shows " + healthShown(context, "Alpha"));
			this.command(context, "unnick");
			context.waitTicks(10);
			check(chat.contains(name + " has the real skin again") && !skinShown(context, name).equals(steve), "/unnick: " + chat);
		}

		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksDownload();
			context.waitTicks(40);
			check(healthShown(context, "Alpha").equals("nothing"), "came back by itself");
			check(!skinShown(context, "Alpha").equals(skinShown(context, "Beta")) && skinShown(context, "Alpha").startsWith("minecraft:skins/"), "bots lost their skins");
			this.command(context, "healthdisplay true");
			context.waitTicks(5);
			check(healthShown(context, "Beta").equals("\u2764 20"), "not turned on again: " + healthShown(context, "Beta"));
		}

		System.out.println("[in-game] skins and health work");
	}

	/** {@code /apexbot mass_spawn} and the commands for whole teams, with real accounts. Set APEXBOT_CROWD for a larger crowd. */
	private void crowds(final ClientGameTestContext context, final List<String> chat) {
		chat.clear();
		int size = System.getenv("APEXBOT_CROWD") == null ? 15 : Integer.parseInt(System.getenv("APEXBOT_CROWD"));
		TestWorldSave save;
		List<String> before;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			save = world.getWorldSave();
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("gamemode creative @a");
			this.command(context, "apexbot team create Reds");
			this.command(context, "apexbot team create Blues");
			this.command(context, "apexbot team difficulty hard reds");
			long start = System.nanoTime();
			this.command(context, "apexbot team mass_spawn " + size + " reds");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Spawned " + size + " bots in team reds")), 2400);
			long skins = world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().all().stream().filter(bot -> !bot.player().getGameProfile().properties().isEmpty()).count());
			System.out.printf("[in-game] %d bots in %.1f s, %d with skins, %.1f ms per tick: %s%n", size, (System.nanoTime() - start) / 1.0E9, skins,
				world.getServer().computeOnServer(server -> server.getAverageTickTimeNanos() / 1.0E6), chat.getLast());
			if (size > 100) {
				for (int i = 0; i < 4; i++) {
					context.waitTicks(300);
					System.out.println("[in-game] skins 15 s later: " + world.getServer().computeOnServer(server -> ApexBots.of(server).bodies().all().stream().filter(bot -> !bot.player().getGameProfile().properties().isEmpty()).count())
						+ world.getServer().computeOnServer(server -> String.format(", %.1f ms per tick", server.getAverageTickTimeNanos() / 1.0E6)));
				}
			}

			check(skins >= Math.min(size, 15) * 2 / 3, "only " + skins + " have skins: " + chat.getLast());
			this.command(context, "apexbot mass_spawn 3");
			context.waitFor(client -> chat.stream().anyMatch(line -> line.startsWith("Spawned 3 bots")), 1200);
			this.command(context, "apexbot team kit mace reds");
			this.command(context, "apexbot team difficulty list");
			context.waitTicks(5);
			check(chat.contains("Gave kit mace to team reds, " + size + " players. Combat mode: auto (mace)"), "/apexbot team kit: " + chat);
			check(chat.contains("reds: hard\nblues: not set (no bots)") || chat.contains("blues: not set (no bots)\nreds: hard"), "/apexbot team difficulty list: " + chat);
			check(complete(context, "apexbot team difficulty ").equals(List.of("easy", "extreme", "hard", "list", "medium")), "completions: " + complete(context, "apexbot team difficulty "));
			check(complete(context, "apexbot team mass_spawn 5 ").equals(List.of("blues", "reds")) && complete(context, "apexbot team kit mace ").equals(List.of("blues", "reds")) && complete(context, "apexbot team start reds blues ").equals(List.of("blues", "reds")), "no teams offered");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			this.command(context, "tp @s ~ ~9 ~-10 0 35");
			context.waitTicks(40);
			context.takeScreenshot("crowd");
			before = world.getServer().computeOnServer(InGameTest::crowd);
		}

		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksDownload();
			context.waitTicks(20);
			List<String> after = world.getServer().computeOnServer(InGameTest::crowd);
			check(chat.stream().noneMatch(line -> line.contains(" has completed the ") || line.contains(" has reached the ") || line.contains(" has made the ")), "advancements of bots: " + chat);
			check(after.equals(before) && after.size() == size + 3, "came back as " + after + ", were " + before);
			// Without a team: the only one
			this.command(context, "apexbot team delete Blues");
			this.command(context, "apexbot team difficulty easy");
			this.command(context, "apexbot kill");
			this.command(context, "apexbot team list");
			context.waitTicks(5);
			check(chat.contains("Difficulty of team reds is now easy, for " + size + " bots"), "without a team: " + chat);
			check(chat.stream().anyMatch(line -> line.startsWith("reds (0)")), "members left: " + chat.getLast());
		}

		System.out.println("[in-game] crowds and teams work");
	}

	/** Without skins, because those may still be arriving. */
	private static List<String> crowd(final MinecraftServer server) {
		return ApexBots.of(server).manager().all().stream().map(bot -> bot.name() + " " + bot.difficulty() + " " + bot.mode().id() + " " + BotTeams.of(bot.body().player())).map(
			line -> line.replaceAll("@.*", "")).sorted().toList();
	}

	private static String skinShown(final ClientGameTestContext context, final String name) {
		return context.computeOnClient(
			client -> client.level.players().stream().filter(player -> player.getName().getString().equals(name)).findFirst().orElseThrow().getSkin().body().texturePath().toString()
		);
	}

	private static String healthShown(final ClientGameTestContext context, final String name) {
		return context.computeOnClient(client -> {
			Objective objective = client.level.getScoreboard().getDisplayObjective(DisplaySlot.BELOW_NAME);
			if (objective == null) {
				return "nothing";
			}

			var score = client.level.getScoreboard().getPlayerScoreInfo(ScoreHolder.forNameOnly(name), objective);
			return objective.getDisplayName().getString() + " " + (score == null ? "no score" : score.value());
		});
	}

	/** Types a command into the chat, and reads what the screen would show above it. */
	static List<String> complete(final ClientGameTestContext context, final String command) {
		context.setScreen(() -> new ChatScreen("/" + command, false));
		context.waitTicks(6);
		List<String> result = context.computeOnClient(client -> {
			try {
				Field helper = ChatScreen.class.getDeclaredField("commandSuggestions");
				Field pending = CommandSuggestions.class.getDeclaredField("pendingSuggestions");
				helper.setAccessible(true);
				pending.setAccessible(true);
				return pending.get(helper.get(client.gui.screen())) instanceof CompletableFuture<?> future && future.getNow(null) instanceof Suggestions suggestions
					? suggestions.getList().stream().map(Suggestion::getText).toList()
					: List.of();
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
		context.setScreen(() -> null);
		return result;
	}

	private static void click(final ClientGameTestContext context, final int slot, final int button, final ContainerInput input) {
		context.runOnClient(client -> client.gameMode.handleContainerInput(client.player.containerMenu.containerId, slot, button, input, client.player));
		context.waitTicks(3);
	}

	/** The client shows exactly what the server has, on the cursor too. */
	private static void sameOnBothSides(final ClientGameTestContext context, final TestSingleplayerContext world) {
		String client = context.computeOnClient(game -> game.player.containerMenu.getItems() + " " + game.player.containerMenu.getCarried());
		String server = world.getServer().computeOnServer(running -> {
			ServerPlayer player = running.getPlayerList().getPlayers().stream().filter(someone -> !(someone instanceof BotBody)).findFirst().orElseThrow();
			return player.containerMenu.getItems() + " " + player.containerMenu.getCarried();
		});
		check(client.equals(server), "client shows " + client + ", server has " + server);
	}

	private static String skin(final BotBody bot) {
		return bot.player().getGameProfile().properties().get("textures").toString();
	}

	private static String read(final Path file) {
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new AssertionError(e);
		}
	}

	private void command(final ClientGameTestContext context, final String command) {
		context.runOnClient(client -> client.player.connection.sendCommand(command));
		context.waitTicks(2);
	}

	private static void check(final boolean condition, final String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
