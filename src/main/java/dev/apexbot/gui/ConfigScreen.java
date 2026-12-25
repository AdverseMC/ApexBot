package dev.apexbot.gui;

import dev.apexbot.ApexBots;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Edits {@code config.json}, here or on a server. Made only of Minecraft's own widgets, without own textures, so that
 * resource packs change it like every other menu. The only color is red, for warnings.
 */
public final class ConfigScreen extends Screen {
	private static final String ALL = ConfigEditor.ALL;
	private static final int HEADER_HEIGHT = 65;
	private static final int FOOTER_HEIGHT = 33;
	private static final int FOOTER_BUTTON_WIDTH = 98;

	private final @Nullable Screen lastScreen;
	private final ConfigEditor editor;
	private final Consumer<ConfigScreen> saving;
	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, HEADER_HEIGHT, FOOTER_HEIGHT);
	private Place place = Place.EVERYWHERE;
	private String group = ALL;
	private String search = "";
	private @Nullable SettingList list;
	private @Nullable Button resetAllButton;
	private @Nullable Button saveButton;
	private @Nullable Button closeButton;
	private boolean isWaiting;

	private ConfigScreen(final @Nullable Screen lastScreen, final String title, final ConfigEditor editor, final Consumer<ConfigScreen> saving) {
		super(Component.literal(title));
		this.lastScreen = lastScreen;
		this.editor = editor;
		this.saving = saving;
	}

	/** For the file on this computer. */
	static Screen open(final Screen lastScreen) {
		return open(
			lastScreen,
			isOnOtherServer() ? "ApexBot settings for your own worlds, not this server" : "ApexBot settings",
			new ConfigEditor(FabricLoader.getInstance().getConfigDir().resolve("apexbot")),
			ConfigScreen::saveHere
		);
	}

	/**
	 * The config screen, or first a question if the file is damaged.
	 *
	 * @param saving what the save button does
	 */
	static Screen open(final @Nullable Screen lastScreen, final String title, final ConfigEditor editor, final Consumer<ConfigScreen> saving) {
		ConfigScreen screen = new ConfigScreen(lastScreen, title, editor, saving);
		if (editor.problem() == null) {
			return screen;
		}

		return new ConfirmScreen(
			yes -> Minecraft.getInstance().gui.setScreen(yes ? screen : lastScreen),
			Component.literal("The ApexBot settings cannot be read"),
			SettingText.warning(editor.problem() + "\n\nStart over with the defaults? If you save, the damaged file is kept as a copy next to the new one."),
			CommonComponents.GUI_CONTINUE,
			CommonComponents.GUI_CANCEL
		);
	}

	/** The file is on this computer, so it says nothing about a server somewhere else. */
	static boolean isOnOtherServer() {
		return Minecraft.getInstance().level != null && Minecraft.getInstance().getSingleplayerServer() == null;
	}

	@Override
	protected void init() {
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(4));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		LinearLayout places = header.addChild(LinearLayout.horizontal().spacing(8));
		places.addChild(this.modeButton());
		places.addChild(this.difficultyButton());
		LinearLayout filters = header.addChild(LinearLayout.horizontal().spacing(8));
		filters.addChild(this.groupButton());
		EditBox searchBox = filters.addChild(new EditBox(this.font, 150, 20, Component.literal("Search")));
		searchBox.setHint(Component.literal("Search...").withStyle(EditBox.SEARCH_HINT_STYLE));
		searchBox.setResponder(text -> {
			this.search = text.toLowerCase(Locale.ROOT).trim();
			this.showFromTheTop();
		});

		this.list = this.layout.addToContents(new SettingList(this, this.editor, this.width, this.layout));
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.resetAllButton = footer.addChild(Button.builder(Component.literal("Reset all"), button -> this.askToResetAll())
			.tooltip(Tooltip.create(Component.literal("Sets everything back to its default, for all modes and difficulties"))).width(FOOTER_BUTTON_WIDTH).build());
		this.saveButton = footer.addChild(Button.builder(Component.literal("Save"), button -> this.saving.accept(this))
			.tooltip(Tooltip.create(Component.literal("Bots in an open world use the new settings at once"))).width(FOOTER_BUTTON_WIDTH).build());
		this.closeButton = footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose()).width(FOOTER_BUTTON_WIDTH).build());
		this.layout.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.showSettings();
		this.repositionElements();
	}

	private CycleButton<String> modeButton() {
		return CycleButton.<String>builder(mode -> Component.literal(mode.equals(ALL) ? "All" : SettingText.name(mode)), this.place.mode())
			.withValues(Stream.concat(Stream.of(ALL), this.editor.modes().stream()).toList())
			.withTooltip(mode -> Tooltip.create(Component.literal(
				"The combat mode to change. Bots in mode auto use the settings of whichever mode they are fighting in.\n\nA value set for one mode wins over one set for all."
			)))
			.create(Component.literal("Mode"), (button, mode) -> {
				this.place = new Place(mode, this.place.difficulty());
				this.showSettings();
			});
	}

	private CycleButton<String> difficultyButton() {
		return CycleButton.<String>builder(level -> Component.literal(level.equals(ALL) ? "All" : SettingText.name(level)), this.place.difficulty())
			.withValues(Stream.concat(Stream.of(ALL), this.editor.difficulties().stream()).toList())
			.withTooltip(level -> Tooltip.create(Component.literal("The difficulty to change.\n\nA value set for one difficulty wins over one set for all, but one set for a mode wins over one set for all modes.")))
			.create(Component.literal("Difficulty"), (button, level) -> {
				this.place = new Place(this.place.mode(), level);
				this.showSettings();
			});
	}

	private CycleButton<String> groupButton() {
		return CycleButton.<String>builder(name -> Component.literal(name.equals(ALL) ? "All" : name), this.group)
			.withValues(Stream.concat(Stream.of(ALL), this.editor.groups().stream()).toList())
			.create(Component.literal("Category"), (button, name) -> {
				this.group = name;
				this.showFromTheTop();
			});
	}

	/** After looking for something else. */
	private void showFromTheTop() {
		this.showSettings();
		if (this.list != null) {
			this.list.setScrollAmount(0.0);
		}
	}

	/** Fills the list anew. */
	private void showSettings() {
		if (this.list != null) {
			List<SettingInfo> shown = this.editor.settings().stream().filter(this::isShown).toList();
			this.list.show(shown, this.place);
			this.updateButtons();
		}
	}

	private boolean isShown(final SettingInfo setting) {
		return setting.belongsTo(this.place)
			&& (this.group.equals(ALL) || this.group.equals(setting.group()))
			&& Stream.of(setting.label(), setting.name(), setting.group(), setting.explanation()).anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(this.search));
	}

	/** Call after every change. */
	void updateButtons() {
		if (this.saveButton != null && this.closeButton != null && this.resetAllButton != null && this.list != null) {
			boolean isUnsaved = this.editor.hasUnsavedChanges();
			this.saveButton.active = isUnsaved && !this.isWaiting && !this.list.hasMistakes();
			this.closeButton.setMessage(isUnsaved ? CommonComponents.GUI_CANCEL : CommonComponents.GUI_DONE);
			this.resetAllButton.active = this.editor.hasAnySet();
		}
	}

	private void askToResetAll() {
		this.minecraft.gui.setScreen(new ConfirmScreen(
			yes -> {
				if (yes) {
					this.editor.resetAll();
					this.showSettings();
				}

				this.minecraft.gui.setScreen(this);
			},
			Component.literal("Reset all settings?"),
			SettingText.warning("Everything goes back to its default, for all modes and difficulties. This only becomes final when you save.")
		));
	}

	private void saveHere() {
		if (!this.editor.save()) {
			this.minecraft.gui.setScreen(new AlertScreen(
				() -> this.minecraft.gui.setScreen(this), Component.literal("The settings could not be saved"), SettingText.warning("The reason is in the game's log.")
			));
			return;
		}

		IntegratedServer server = this.minecraft.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> ApexBots.of(server).reloadConfig());
		}

		this.updateButtons();
	}

	/** While a server has not answered yet, nothing more can be saved. */
	void setWaiting(final boolean isWaiting) {
		this.isWaiting = isWaiting;
		this.updateButtons();
	}

	/** Otherwise a world of your own would stand still, and never answer. */
	@Override
	public boolean isPauseScreen() {
		return this.lastScreen != null;
	}

	ConfigEditor editor() {
		return this.editor;
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
		if (this.list != null) {
			this.list.updateSize(this.width, this.layout);
			this.list.fitTexts();
		}
	}

	@Override
	public void onClose() {
		if (!this.editor.hasUnsavedChanges()) {
			this.minecraft.gui.setScreen(this.lastScreen);
			return;
		}

		this.minecraft.gui.setScreen(new ConfirmScreen(
			yes -> this.minecraft.gui.setScreen(yes ? this.lastScreen : this),
			Component.literal("Leave without saving?"),
			SettingText.warning("Your changes will be lost.")
		));
	}
}
