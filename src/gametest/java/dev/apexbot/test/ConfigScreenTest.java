package dev.apexbot.test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.terraformersmc.modmenu.ModMenu;
import com.terraformersmc.modmenu.gui.ModsScreen;
import dev.apexbot.ApexBots;
import dev.apexbot.gui.ConfigScreen;
import dev.apexbot.network.ConfigPackets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Uses the config screen with mouse and keyboard, as it opens from Mod Menu. Alone: APEXBOT_ONLY=config-screen, or only the button that turns the mod off and on: APEXBOT_ONLY=config-on-off */
public final class ConfigScreenTest implements FabricClientGameTest {
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("apexbot/config.json");

	private static final String ONLY = System.getenv().getOrDefault("APEXBOT_ONLY", "");
	private static final boolean ONLY_ON_AND_OFF = ONLY.equals("config-on-off");

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (!System.getenv().getOrDefault("APEXBOT_PART", "1/1").startsWith("1/") || !ONLY_ON_AND_OFF && !"config-screen".startsWith(ONLY)) {
			return;
		}

		try {
			Files.deleteIfExists(FILE);
			if (ONLY_ON_AND_OFF) {
				this.whileBotsAreThere(context);
				Files.deleteIfExists(FILE);
				System.out.println("[config-on-off] all checks passed");
				return;
			}

			this.fromTheTitleScreen(context);
			this.whileBotsAreThere(context);
			Files.writeString(FILE, "{ broken");
			context.runOnClient(client -> client.gui.setScreen(ModMenu.getConfigScreen("apexbot", new TitleScreen())));
			context.waitTicks(3);
			context.takeScreenshot("config-broken");
			check(context.computeOnClient(client -> client.gui.screen() instanceof ConfirmScreen), "a broken file is not mentioned");
			this.click(context, this.button(context, "Continue"));
			this.click(context, this.button(context, "Save"));
			check(JsonParser.parseString(Files.readString(FILE)).getAsJsonObject().has("tuning"), "the broken file is still there");
			Files.deleteIfExists(FILE);
		} catch (IOException e) {
			throw new AssertionError(e);
		} finally {
			context.runOnClient(client -> client.gui.setScreen(new TitleScreen()));
		}

		System.out.println("[config-screen] all checks passed");
	}

	private void fromTheTitleScreen(final ClientGameTestContext context) throws IOException {
		context.runOnClient(client -> client.gui.setScreen(new ModsScreen(new TitleScreen())));
		context.waitTicks(10);
		context.takeScreenshot("mod-menu");
		this.open(context);
		context.takeScreenshot("config-all");
		check(!this.button(context, "Save").active() && !this.button(context, "Reset all").active(), "nothing to save or reset yet");

		// Far too high for the server: can be saved, but the slider keeps its range
		String budget = "Pathfinding budget per tick";
		this.type(context, this.row(context, budget, EditBox.class), "100000");
		context.takeScreenshot("config-too-high");
		check(this.button(context, "Save").active(), "cannot save a high number");
		this.click(context, this.row(context, budget, Button.class));
		check(this.row(context, budget, EditBox.class).text().equals("6000") && !this.button(context, "Save").active(), "did not reset");

		// A mode, a difficulty, a number typed in
		this.click(context, this.button(context, "Mode: All"));
		context.takeScreenshot("config-global");
		check(labels(context).contains("Retreat below") && !labels(context).contains("Crystal speed"), "global shows " + labels(context));
		this.click(context, this.button(context, "Mode: Global"));
		this.click(context, this.button(context, "Difficulty: All"));
		String mode = this.button(context, "Mode: ").text();
		String difficulty = this.button(context, "Difficulty: ").text();
		check(!mode.endsWith("All") && difficulty.endsWith("Easy"), "chose " + mode + ", " + difficulty);
		Spot box = this.row(context, "Repot speed", EditBox.class);
		check(box.text().equals("25"), "shows " + box.text() + " for easy");
		this.type(context, box, "30");
		context.takeScreenshot("config-typed");
		check(this.button(context, "Save").active(), "cannot save");
		this.type(context, box, "2.5");
		context.takeScreenshot("config-mistake");
		check(!this.button(context, "Save").active(), "can save a mistake");
		this.type(context, box, "101");
		check(!this.button(context, "Save").active(), "can save more than 100 %");
		this.click(context, this.row(context, "Repot speed", Button.class));
		check(this.row(context, "Repot speed", EditBox.class).text().equals("25"), "did not reset");
		Spot whole = this.row(context, "Repot speed", AbstractSliderButton.class);
		this.click(context, new Spot(whole.x() + whole.width() / 2.0 - 1, whole.y(), whole.width(), "", true));
		check(this.row(context, "Repot speed", EditBox.class).text().equals("100"), "the slider ends at " + this.row(context, "Repot speed", EditBox.class).text());
		this.type(context, box, "30");

		// A slider, all the way to the left, and single steps with the arrow keys
		Spot slider = this.row(context, "Critical hits", AbstractSliderButton.class);
		context.getInput().setCursorPos(slider.left() * scale(context), slider.y() * scale(context));
		context.waitTicks(2);
		Spot target = new Spot(slider.left() + slider.width() * 0.75, slider.y(), slider.width(), "", true);
		this.moveTo(context, slider);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		this.moveTo(context, target);
		context.waitTicks(2);
		context.takeScreenshot("config-slider");
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		double dragged = Double.parseDouble(this.row(context, "Critical hits", EditBox.class).text());
		check(dragged > 60 && dragged < 90, "the slider went to " + dragged);
		context.getInput().pressKey(InputConstants.KEY_RIGHT);
		context.waitTick();
		double stepped = Double.parseDouble(this.row(context, "Critical hits", EditBox.class).text());
		check(stepped - dragged == 1.0, "one step went from " + dragged + " to " + stepped);

		// Leaving asks first, and saving writes only what was changed
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
		check(context.computeOnClient(client -> client.gui.screen() instanceof ConfirmScreen), "left without a question");
		this.click(context, this.button(context, "No"));
		check(this.row(context, "Repot speed", EditBox.class).text().equals("30"), "lost the changes");
		this.click(context, this.button(context, "Save"));
		check(context.computeOnClient(client -> client.gui.screen() instanceof ConfigScreen) && !this.button(context, "Save").active(), "closed, or not saved");
		this.click(context, this.button(context, "Done"));
		check(context.computeOnClient(client -> client.gui.screen() instanceof TitleScreen), "did not close");
		JsonObject level = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject().getAsJsonObject("tuning")
			.entrySet().stream().filter(entry -> !entry.getKey().equals("all")).map(entry -> entry.getValue().getAsJsonObject().getAsJsonObject("easy")).filter(easy -> easy.size() > 0).findFirst().orElseThrow();
		check(level.size() == 2 && level.get("repot_speed").getAsInt() == 30 && level.get("critical_hits").getAsDouble() == stepped, "saved " + level);

		// All modes at once, with the exception made above
		this.open(context);
		Spot mixed = this.row(context, "Repot speed", EditBox.class);
		check(mixed.text().isEmpty(), "shows " + mixed.text() + " although it differs");
		this.moveTo(context, new Spot(20 + context.computeOnClient(client -> client.gui.screen().width) * 0.1, mixed.y(), 0, "", true));
		context.waitTicks(3);
		context.takeScreenshot("config-tooltip");
		this.click(context, this.button(context, "Reset all"));
		context.takeScreenshot("config-reset");
		this.click(context, this.button(context, "Yes"));
		check(!this.button(context, "Reset all").active(), "something is left");
		this.click(context, this.button(context, "Save"));
		check(!Files.readString(FILE).contains("repot_speed"), "still in the file");

		// The list stays where it is, although the server settings at the top come and go
		this.open(context);
		Spot before = this.row(context, "Retreat frequency", EditBox.class);
		for (String next : List.of("Difficulty: All", "Difficulty: Easy", "Difficulty: Medium", "Mode: All", "Difficulty: Hard")) {
			this.click(context, this.button(context, next));
			Spot after = this.spot(context, "Retreat frequency", EditBox.class);
			check(after.y() == before.y(), "after " + next + " the list moved from " + before.y() + " to " + after.y());
		}

		while (!this.button(context, "Mode: ").text().endsWith("Crystal")) {
			this.click(context, this.button(context, "Mode: "));
		}

		context.takeScreenshot("config-crystal");
		check(labels(context).equals(List.of("Totem speed", "Safe distance from explosions", "Crystal speed", "Anchor speed", "Slow falling arrows")), "crystal shows " + labels(context));

		// One difficulty of all modes
		this.open(context);
		check(this.row(context, "Style change speed", EditBox.class).text().isEmpty(), "not mixed for all difficulties");
		this.click(context, this.button(context, "Difficulty: All"));
		Spot styles = this.row(context, "Style change speed", EditBox.class);
		check(styles.text().equals("25"), "shows " + styles.text() + " for easy");
		context.takeScreenshot("config-difficulty");
		this.type(context, styles, "30");
		this.click(context, this.button(context, "Save"));
		JsonObject all = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject().getAsJsonObject("tuning").getAsJsonObject("all");
		check(all.getAsJsonObject("easy").get("style_speed").getAsInt() == 30, "saved " + all);
		this.open(context);
		this.click(context, this.button(context, "Reset all"));
		this.click(context, this.button(context, "Yes"));
		this.click(context, this.button(context, "Save"));
	}

	private void whileBotsAreThere(final ClientGameTestContext context) throws IOException {
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			world.getConnection().waitForChunksDownload();
			world.getServer().runCommand("apexbot spawn Tuned");
			context.waitFor(client -> client.level.players().size() == 2, 600);
			this.open(context);
			context.takeScreenshot("config-in-world");
			this.type(context, this.row(context, "Safe distance from explosions", EditBox.class), "2.2");
			this.click(context, this.button(context, "Save"));
			context.waitTicks(5);
			check(safeDistance(world) == 2.2, "the bot does not use it");
			context.runOnClient(client -> client.gui.setScreen(null));
			this.onAndOff(context, world);
			if (!ONLY_ON_AND_OFF) {
				this.withTheCommand(context, world);
			}
		}
	}

	/** Without the mod, the world is as if it was not installed. With it, everybody is back. */
	private void onAndOff(final ClientGameTestContext context, final TestSingleplayerContext world) throws IOException {
		for (boolean on : List.of(false, true, false, true)) {
			this.open(context);
			this.checkSwitch(context, !on);
			this.click(context, this.button(context, "ApexBot: "));
			context.takeScreenshot("config-" + (on ? "on" : "off"));
			this.checkSwitch(context, on);
			check(this.button(context, "Save").active(), "the button does nothing");
			this.click(context, this.button(context, "Save"));
			context.waitFor(client -> client.level.players().size() == (on ? 2 : 1), 200);
			context.waitTicks(10);
			for (String command : List.of("apexbot", "bot", "kit", "heal", "nick", "invsee")) {
				check(!InGameTest.complete(context, command + " ").isEmpty() == on, "/" + command + (on ? " is missing" : " is still there"));
			}

			boolean hearts = context.computeOnClient(client -> client.level.getScoreboard().getDisplayObjective(DisplaySlot.BELOW_NAME) != null);
			check(hearts == on, "health below the names: " + hearts);
			check(Files.readString(FILE).contains("\"enabled\": false") != on, "the file: " + Files.readString(FILE));
		}

		check(safeDistance(world) == 2.2, "lost the settings");
		context.runOnClient(client -> client.gui.setScreen(null));
	}

	/** The button says whether the mod is on, in green or red. */
	private void checkSwitch(final ClientGameTestContext context, final boolean on) {
		Component text = context.computeOnClient(client -> client.gui.screen().children().stream()
			.filter(child -> child instanceof Button button && button.getMessage().getString().startsWith("ApexBot: ")).map(child -> ((Button)child).getMessage()).findFirst().orElseThrow());
		check(text.getString().equals(on ? "ApexBot: Enabled" : "ApexBot: Disabled"), "the button says " + text.getString());
		check(text.getStyle().equals(Style.EMPTY.withColor(on ? ChatFormatting.GREEN : ChatFormatting.RED)), "the button is " + text.getStyle());
	}

	/** {@code /apexbot config}, where the settings come from the server and go back there. */
	private void withTheCommand(final ClientGameTestContext context, final TestSingleplayerContext world) throws IOException {
		this.runCommand(context);
		context.waitFor(client -> client.gui.screen() instanceof ConfigScreen);
		context.takeScreenshot("config-command");
		Spot box = this.row(context, "Safe distance from explosions", EditBox.class);
		check(box.text().equals("2.2"), "the server sent " + box.text());
		// Twice, because the screen stays open
		for (String value : List.of("2.3", "2.4")) {
			this.type(context, box, value);
			this.click(context, this.button(context, "Save"));
			context.waitTicks(10);
			check(context.computeOnClient(client -> client.gui.screen() instanceof ConfigScreen) && !this.button(context, "Save").active(), "closed, or not saved: " + value);
			check(safeDistance(world) == Double.parseDouble(value), "the bot does not use what was sent: " + value);
		}

		this.click(context, this.button(context, "Done"));
		check(context.computeOnClient(client -> client.gui.screen() == null), "did not close");

		// Changed by somebody else meanwhile: refuses, and keeps what was typed
		this.runCommand(context);
		context.waitFor(client -> client.gui.screen() instanceof ConfigScreen);
		Files.writeString(FILE, Files.readString(FILE).replace("2.4", "2.5"));
		this.type(context, this.row(context, "Safe distance from explosions", EditBox.class), "2.6");
		this.click(context, this.button(context, "Save"));
		context.waitFor(client -> client.gui.screen() instanceof AlertScreen);
		context.waitTicks(3);
		context.takeScreenshot("config-refused");
		check(Files.readString(FILE).contains("2.5") && safeDistance(world) == 2.4, "overwrote it");
		this.click(context, this.button(context, "Back"));
		check(this.row(context, "Safe distance from explosions", EditBox.class).text().equals("2.6"), "lost what was typed");
		context.runOnClient(client -> client.gui.setScreen(null));

		// As for somebody without the mod
		context.runOnClient(client -> ClientPlayNetworking.unregisterReceiver(ConfigPackets.Open.TYPE.id()));
		context.waitTicks(5);
		this.runCommand(context);
		context.waitTicks(10);
		context.takeScreenshot("config-without-the-mod");
		check(context.computeOnClient(client -> client.gui.screen() == null), "sent it to somebody without the mod");
	}

	private void runCommand(final ClientGameTestContext context) {
		context.runOnClient(client -> client.player.connection.sendCommand("apexbot config"));
	}

	private static double safeDistance(final TestSingleplayerContext world) {
		return world.getServer().computeOnServer(server -> ApexBots.of(server).manager().get("Tuned").tuning().cpMinSelf);
	}

	private void open(final ClientGameTestContext context) {
		context.runOnClient(client -> client.gui.setScreen(ModMenu.getConfigScreen("apexbot", new TitleScreen())));
		this.moveTo(context, new Spot(1, 1, 0, "", true));
		context.waitTicks(3);
		check(context.computeOnClient(client -> client.gui.screen().getTitle().getString()).startsWith("ApexBot settings"), "Mod Menu does not open the screen");
	}

	/** A widget, by its middle in the coordinates of the screen. */
	private record Spot(double x, double y, int width, String text, boolean active) {
		double left() {
			return this.x - this.width / 2.0;
		}

		static Spot of(final AbstractWidget widget) {
			return new Spot(widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0, widget.getWidth(),
				widget instanceof EditBox box ? box.getValue() : widget.getMessage().getString(), widget.active);
		}
	}

	private Spot button(final ClientGameTestContext context, final String text) {
		return context.computeOnClient(client -> client.gui.screen().children().stream()
			.filter(child -> child instanceof AbstractWidget widget && !(widget instanceof EditBox) && widget.getMessage().getString().startsWith(text)).map(child -> Spot.of((AbstractWidget)child))
			.findFirst().orElseThrow(() -> new AssertionError("no button " + text)));
	}

	/** Scrolls to a setting, and finds its slider or box. */
	private Spot row(final ClientGameTestContext context, final String label, final Class<? extends AbstractWidget> type) {
		context.runOnClient(client -> {
			ContainerObjectSelectionList<?> list = list(client.gui.screen());
			int index = 0;
			while (find(list.children().get(index), EditBox.class) == null || !find(list.children().get(index), EditBox.class).getMessage().getString().equals(label)) {
				index++;
			}

			list.setScrollAmount(index * 24 - 48);
		});
		context.waitTicks(2);
		return this.spot(context, label, type);
	}

	/** Of all settings in the list. */
	private static List<String> labels(final ClientGameTestContext context) {
		return context.computeOnClient(client -> list(client.gui.screen()).children().stream()
			.map(row -> find(row, EditBox.class)).filter(Objects::nonNull).map(box -> box.getMessage().getString()).toList());
	}

	/** The same without scrolling. */
	private Spot spot(final ClientGameTestContext context, final String label, final Class<? extends AbstractWidget> type) {
		return context.computeOnClient(client -> list(client.gui.screen()).children().stream()
			.filter(row -> find(row, EditBox.class) instanceof AbstractWidget box && box.getMessage().getString().equals(label)).map(row -> Spot.of(find(row, type))).findFirst().orElseThrow());
	}

	private static ContainerObjectSelectionList<?> list(final Screen screen) {
		return screen.children().stream().filter(ContainerObjectSelectionList.class::isInstance).map(child -> (ContainerObjectSelectionList<?>)child).findFirst().orElseThrow();
	}

	private static AbstractWidget find(final ContainerEventHandler row, final Class<? extends AbstractWidget> type) {
		for (GuiEventListener child : List.copyOf(row.children())) {
			if (type.isInstance(child)) {
				return type.cast(child);
			}
		}

		return null;
	}

	private static double scale(final ClientGameTestContext context) {
		return context.computeOnClient(client -> (double)Minecraft.getInstance().getWindow().getGuiScale());
	}

	private void moveTo(final ClientGameTestContext context, final Spot spot) {
		context.getInput().setCursorPos(spot.x() * scale(context), spot.y() * scale(context));
		context.waitTick();
	}

	private void click(final ClientGameTestContext context, final Spot spot) {
		this.moveTo(context, spot);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private void type(final ClientGameTestContext context, final Spot box, final String text) {
		this.click(context, box);
		context.getInput().pressKey(InputConstants.KEY_END);
		for (int i = 0; i < 8; i++) {
			context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		}

		context.getInput().typeChars(text);
		context.waitTicks(2);
	}

	private static void check(final boolean condition, final String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
