package dev.apexbot.gui;

import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Edits {@code config.json}, here or on a server. Made only of Minecraft's own widgets, without own textures, so that
 * resource packs change it like every other menu. The only color is red, for warnings.
 */
public final class ConfigScreen extends SlidingScreen implements Edits {
	private static final String ALL = ConfigEditor.ALL;
	/** Instead of a mode: only what matters in all of them. */
	private static final String GLOBAL = "global";
	private static final int HEADER_HEIGHT = 65;
	private static final int FOOTER_HEIGHT = 33;
	private static final int FOOTER_BUTTON_WIDTH = 98;
	/** As wide as the two buttons above it. */
	private static final int SEARCH_WIDTH = 308;

	private final SettingsScreen settings;
	private final ConfigEditor editor;
	private final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this, HEADER_HEIGHT, FOOTER_HEIGHT);
	/** A combat mode, {@link #ALL} or {@link #GLOBAL}. */
	private String mode = ALL;
	private String difficulty = ALL;
	private String search = "";
	private @Nullable SettingList list;
	private @Nullable Button resetAllButton;
	private final Button applyButton = Edits.applyButton(this);
	private @Nullable Button closeButton;

	ConfigScreen(final SettingsScreen settings, final String title, final ConfigEditor editor) {
		super(Component.literal(title));
		this.settings = settings;
		this.editor = editor;
	}

	@Override
	Screen parent() {
		return this.settings;
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		widgets.run();
	}

	@Override
	protected void init() {
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(4));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		LinearLayout places = header.addChild(LinearLayout.horizontal().spacing(8));
		places.addChild(this.modeButton());
		places.addChild(this.difficultyButton());
		EditBox searchBox = header.addChild(new EditBox(this.font, SEARCH_WIDTH, 20, Component.literal("Search")));
		searchBox.setHint(Component.literal("Search...").withStyle(EditBox.SEARCH_HINT_STYLE));
		searchBox.setResponder(text -> {
			this.search = text.toLowerCase(Locale.ROOT).trim();
			this.showSettings();
			if (this.list != null) {
				this.list.setScrollAmount(0.0);
			}
		});

		this.list = this.layout.addToContents(new SettingList(this, this.editor, this.width, this.layout));
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.resetAllButton = footer.addChild(Button.builder(Component.literal("Reset all"), button -> this.askToResetAll())
			.tooltip(Tooltip.create(Component.literal("Sets everything back to its default, for all modes and difficulties"))).width(FOOTER_BUTTON_WIDTH).build());
		this.applyButton.setTooltip(Tooltip.create(Component.literal("Bots in an open world use the new settings at once")));
		footer.addChild(this.applyButton);
		this.closeButton = footer.addChild(Button.builder(CommonComponents.GUI_CANCEL, button -> this.onClose()).width(FOOTER_BUTTON_WIDTH).build());
		this.layout.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.showSettings();
		this.repositionElements();
	}

	private CycleButton<String> modeButton() {
		return CycleButton.<String>builder(mode -> Component.literal(mode.equals(ALL) ? "All" : SettingText.name(mode)), this.mode)
			.withValues(Stream.concat(Stream.of(ALL, GLOBAL), this.editor.modes().stream()).toList())
			.withTooltip(mode -> Tooltip.create(Component.literal(
				"All: every setting there is.\nGlobal: what matters in every combat mode.\nThe others: only what matters in that mode. Bots in mode auto use the settings of whichever mode they are fighting in.\n\nA value set for one mode wins over one set for all."
			)))
			.create(Component.literal("Mode"), (button, mode) -> {
				this.mode = mode;
				this.showSettings();
			});
	}

	private CycleButton<String> difficultyButton() {
		return CycleButton.<String>builder(level -> Component.literal(level.equals(ALL) ? "All" : SettingText.name(level)), this.difficulty)
			.withValues(Stream.concat(Stream.of(ALL), this.editor.difficulties().stream()).toList())
			.withTooltip(level -> Tooltip.create(Component.literal("The difficulty to change.\n\nA value set for one difficulty wins over one set for all, but one set for a mode wins over one set for all modes.")))
			.create(Component.literal("Difficulty"), (button, level) -> {
				this.difficulty = level;
				this.showSettings();
			});
	}

	/** Where changes apply. Global settings are for all modes. */
	private Place place() {
		return new Place(this.mode.equals(GLOBAL) ? ALL : this.mode, this.difficulty);
	}

	/** Fills the list anew. */
	private void showSettings() {
		if (this.list != null) {
			List<SettingInfo> shown = this.editor.settings().stream().filter(this::isShown).toList();
			this.list.show(shown, this.place());
			this.updateButtons();
		}
	}

	private boolean isShown(final SettingInfo setting) {
		return !setting.name().equals(ConfigEditor.ENABLED)
			&& setting.belongsTo(this.place())
			&& (!this.mode.equals(GLOBAL) || setting.isGlobal())
			&& Stream.of(setting.label(), setting.name(), setting.group(), setting.explanation()).anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(this.search));
	}

	/** Call after every change. */
	void updateButtons() {
		if (this.closeButton != null && this.resetAllButton != null) {
			Edits.update(this.applyButton, this);
			this.closeButton.setMessage(this.editor.hasUnsavedChanges() ? CommonComponents.GUI_CANCEL : CommonComponents.GUI_DONE);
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
			SettingText.warning("Everything goes back to its default, for all modes and difficulties. This only counts once you apply it.")
		));
	}

	/** As where it was opened from. */
	@Override
	public boolean isPauseScreen() {
		return this.settings.isPauseScreen();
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
	public List<String> edits() {
		List<String> all = new ArrayList<>();
		if (this.editor.problem() != null) {
			all.add("A new file instead of the damaged one");
		}

		this.editor.changes().forEach((key, value) -> all.add(SettingText.describe(this.editor, key, value)));
		return all;
	}

	@Override
	public boolean canApply() {
		return !this.settings.isWaiting() && this.list != null && !this.list.hasMistakes();
	}

	@Override
	public void applyEdits() {
		this.settings.save(this.editor);
	}

	/** Nothing to do, because the settings screen opens the file again. */
	@Override
	public void discardEdits() {
	}

	@Override
	public void onClose() {
		Edits.leave(this, this, () -> this.leaveTo(this.settings));
	}
}
