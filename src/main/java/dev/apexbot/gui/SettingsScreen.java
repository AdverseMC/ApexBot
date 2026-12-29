package dev.apexbot.gui;

import dev.apexbot.ApexBots;
import dev.apexbot.config.ConfigEditor;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Turns the mod on and off, and leads to all other settings. To add more of them, put another button into {@link #fill}. */
final class SettingsScreen extends LayoutScreen {
	private static final int HEADER_HEIGHT = 56;
	private static final String FOR_OWN_WORLDS = " for your own worlds, not this server";
	private static final String OF_SERVER = " of this server";

	/** Whose settings these are, behind a title. Empty if that is clear. */
	private final String whose;
	/** Null until the server has sent what is in its file. */
	private @Nullable ConfigEditor editor;
	private Consumer<ConfigEditor> saving = this::saveHere;
	private boolean isWaiting;
	private @Nullable ConfigScreen config;
	private final Button enableButton = Button.builder(CommonComponents.EMPTY, button -> this.unlessDamaged(this::askToSwitch)).width(BUTTON_WIDTH).build();
	private final Button configButton = Button.builder(Component.literal("Bot config"), button -> this.unlessDamaged(this::openConfig)).width(BUTTON_WIDTH).build();

	private SettingsScreen(final @Nullable Screen lastScreen, final String whose, final @Nullable ConfigEditor editor) {
		super(lastScreen, "ApexBot settings" + whose);
		this.whose = whose;
		this.editor = editor;
	}

	/** For the file on this computer. */
	static SettingsScreen ofThisComputer(final Screen lastScreen) {
		return new SettingsScreen(lastScreen, isOnOtherServer() ? FOR_OWN_WORLDS : "", new ConfigEditor(FabricLoader.getInstance().getConfigDir().resolve("apexbot")));
	}

	/** For the file of the server. Asks for it, and needs {@link #receive} once it is there. */
	static SettingsScreen ofServer(final @Nullable Screen lastScreen) {
		return new SettingsScreen(lastScreen, isOnOtherServer() ? OF_SERVER : "", null);
	}

	/** The file is on this computer, so it says nothing about a server somewhere else. */
	static boolean isOnOtherServer() {
		return Minecraft.getInstance().level != null && Minecraft.getInstance().getSingleplayerServer() == null;
	}

	/** @param newSaving sends it to the server, which has to call {@link #setWaiting} */
	void receive(final ConfigEditor newEditor, final Consumer<ConfigEditor> newSaving) {
		this.editor = newEditor;
		this.saving = newSaving;
		this.update();
	}

	@Override
	public void added() {
		super.added();
		if (this.editor == null) {
			this.minecraft.player.connection.sendCommand("apexbot config");
		} else if (!this.isWaiting) {
			// Without what was changed on the config screen but not saved
			this.editor = this.editor.reopened();
		}

		this.update();
	}

	@Override
	void fill() {
		this.layout.setHeaderHeight(HEADER_HEIGHT);
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(8));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		header.addChild(this.enableButton);
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		this.addButton(buttons, "Customize", "How this menu looks, what you see on your screen, and which item you select builds with", () -> this.minecraft.gui.setScreen(new CustomizeScreen(this)));
		buttons.addChild(this.configButton);
		this.addButton(buttons, "Apprentice config", "What the Apprentice is like, your opponent while you record a move", () -> this.minecraft.gui.setScreen(new ApprenticeScreen(this)));
		this.layout.addToFooter(this.backButton(CommonComponents.GUI_DONE));
	}

	private void update() {
		boolean isKnown = this.editor != null;
		boolean isEnabled = isKnown && this.editor.isModEnabled();
		this.enableButton.active = isKnown && !this.isWaiting;
		this.configButton.active = this.enableButton.active;
		this.enableButton.setMessage(!isKnown ? Component.literal("ApexBot: ...")
			: Component.literal(isEnabled ? "ApexBot: Enabled" : "ApexBot: Disabled").withStyle(isEnabled ? ChatFormatting.GREEN : ChatFormatting.RED));
		String missing = "The server has not sent its settings. If ApexBot is turned off there, it can only be turned on again in the server's config.json.";
		this.enableButton.setTooltip(Tooltip.create(Component.literal(!isKnown ? missing
			: "Turns the whole mod off or on again.\n\nWhile it is off, there are no bots and none of its commands. All bots, teams and settings are kept, and come back when you turn it on.")));
		this.configButton.setTooltip(Tooltip.create(Component.literal(!isKnown ? missing : "How bots fight, and limits for the whole mod. This is what is in config.json")));
		if (this.config != null) {
			this.config.updateButtons();
		}
	}

	/** Asks first if the file cannot be read, because saving replaces it. */
	private void unlessDamaged(final Runnable action) {
		if (this.editor.problem() == null) {
			action.run();
			return;
		}

		this.ask(
			"The ApexBot settings cannot be read",
			this.editor.problem() + "\n\nStart over with the defaults? Once you apply something, the damaged file is kept as a copy next to the new one.",
			CommonComponents.GUI_CONTINUE, action
		);
	}

	private void ask(final String question, final String warning, final Component yesText, final Runnable action) {
		this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
			this.minecraft.gui.setScreen(this);
			if (yes) {
				action.run();
			}
		}, Component.literal(question), SettingText.warning(warning), yesText, CommonComponents.GUI_CANCEL));
	}

	private void askToSwitch() {
		// Without a world, there is nothing to lose
		if (this.minecraft.level == null || !this.editor.isModEnabled()) {
			this.switchMod();
			return;
		}

		this.ask(
			"Turn ApexBot off?",
			"All bots leave, and the commands of ApexBot are gone until you turn it on again. Bots, teams and settings are kept."
				+ (isOnOtherServer() && this.whose.equals(OF_SERVER) ? "\n\nOn this server, it can only be turned on again in its config.json." : ""),
			Component.literal("Turn off"), this::switchMod
		);
	}

	private void switchMod() {
		this.editor.enableMod(!this.editor.isModEnabled());
		this.save(this.editor);
	}

	private void openConfig() {
		this.config = new ConfigScreen(this, "Bot config" + this.whose, this.editor);
		this.minecraft.gui.setScreen(this.config);
	}

	void save(final ConfigEditor changed) {
		this.saving.accept(changed);
		this.update();
	}

	private void saveHere(final ConfigEditor changed) {
		Screen current = this.minecraft.gui.screen();
		if (!changed.save()) {
			this.minecraft.gui.setScreen(new AlertScreen(
				() -> this.minecraft.gui.setScreen(current), Component.literal("The settings could not be saved"), SettingText.warning("The reason is in the game's log.")
			));
			return;
		}

		IntegratedServer server = this.minecraft.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> ApexBots.configSaved(server));
		}
	}

	/** While a server has not answered yet, nothing more can be saved. */
	void setWaiting(final boolean isWaitingNow) {
		this.isWaiting = isWaitingNow;
		this.update();
	}

	boolean isWaiting() {
		return this.isWaiting;
	}
}
