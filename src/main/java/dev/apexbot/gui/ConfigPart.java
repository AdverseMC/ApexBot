package dev.apexbot.gui;

import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Edits {@code config.json}, here or on a server. */
final class ConfigPart extends SettingsPart {
	private static final String ALL = ConfigEditor.ALL;
	/** Instead of a mode: only what matters in all of them. */
	private static final String GLOBAL = "global";

	/** Null until the server has sent what is in its file. */
	private @Nullable ConfigEditor editor;
	/** A combat mode, {@link #ALL} or {@link #GLOBAL}. */
	private String mode = ALL;
	private String difficulty = ALL;
	private String search = "";
	private final SettingList list = new SettingList(this::changed);
	private final CycleMenuButton modeButton = new CycleMenuButton("Mode", SideList.WIDTH, ALL, ConfigPart::name, chosen -> {
		this.mode = chosen;
		this.showSettings();
	});
	private final CycleMenuButton difficultyButton = new CycleMenuButton("Difficulty", SideList.WIDTH, ALL, ConfigPart::name, chosen -> {
		this.difficulty = chosen;
		this.showSettings();
	});
	private final DrawnTextBox searchBox = new DrawnTextBox(SideList.WIDTH, Component.literal("Search"));
	private final MenuButton resetButton = new MenuButton("Reset all", SideList.WIDTH, this::askToResetAll).explain("Sets everything back to its default, for all modes and difficulties");

	ConfigPart(final SettingsScreen screen) {
		super(screen, "Bot config");
		this.modeButton.explain(
			"All: every setting there is.\nGlobal: what matters in every combat mode.\nThe others: only what matters in that mode. Bots in mode auto use the settings of whichever mode they are fighting in.\n\nA value set for one mode wins over one set for all."
		);
		this.difficultyButton.explain("The difficulty to change.\n\nA value set for one difficulty wins over one set for all, but one set for a mode wins over one set for all modes.");
		this.searchBox.setHint(Component.literal("Search...").withColor(Style.DULL));
		this.searchBox.setResponder(text -> {
			this.search = text.toLowerCase(Locale.ROOT).trim();
			this.showSettings();
			this.list.setScrollAmount(0.0);
		});
	}

	private static String name(final String id) {
		return id.equals(ALL) ? "All" : SettingText.name(id);
	}

	/** @param opened what is in the file, or null if that is not known yet */
	void show(final @Nullable ConfigEditor opened) {
		this.editor = opened;
		if (opened != null) {
			this.modeButton.setValues(Stream.concat(Stream.of(ALL, GLOBAL), opened.modes().stream()).toList());
			this.difficultyButton.setValues(Stream.concat(Stream.of(ALL), opened.difficulties().stream()).toList());
		}

		this.showSettings();
	}

	/** Where changes apply. Global settings are for all modes. */
	private Place place() {
		return new Place(this.mode.equals(GLOBAL) ? ALL : this.mode, this.difficulty);
	}

	/** Fills the list anew. */
	private void showSettings() {
		this.list.show(this.editor, this.editor == null ? List.of() : this.editor.settings().stream().filter(this::isShown).toList(), this.place());
		this.changed();
	}

	private boolean isShown(final SettingInfo setting) {
		return !setting.name().equals(ConfigEditor.ENABLED)
			&& setting.belongsTo(this.place())
			&& (!this.mode.equals(GLOBAL) || setting.isGlobal())
			&& Stream.of(setting.label(), setting.name(), setting.group(), setting.explanation()).anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(this.search));
	}

	/** Call after every change. */
	private void changed() {
		this.modeButton.active = this.editor != null;
		this.difficultyButton.active = this.editor != null;
		this.resetButton.active = this.editor != null && this.editor.hasAnySet();
		this.screen.changed();
	}

	private void askToResetAll() {
		QuestionScreen.ask(this.screen, "Reset all settings?", "Everything goes back to its default, for all modes and difficulties. This only counts once you apply it.", "Reset", () -> {
			this.editor.resetAll();
			this.showSettings();
		});
	}

	/** Whether something is typed in that cannot be used. */
	boolean hasMistakes() {
		return this.list.hasMistakes();
	}

	@Override
	DrawnList list() {
		return this.list;
	}

	/** The screen does it, because whether the mod is on is in the same file. */
	@Override
	void refresh() {
	}

	@Override
	void place(final ScreenRectangle area) {
		this.list.place(area);
	}

	@Override
	List<AbstractWidget> sideWidgets() {
		return List.of(this.modeButton, this.difficultyButton, this.searchBox, this.resetButton);
	}

	@Override
	void placeSide(final int x, final int y, final ScreenRectangle area) {
		this.modeButton.setPosition(x, y);
		this.difficultyButton.setPosition(x, y + MenuButton.HEIGHT + 2);
		this.searchBox.setPosition(x, y + 2 * (MenuButton.HEIGHT + 2));
		Page.placeInFooter(this.resetButton, area, 0);
	}

	@Override
	public List<String> edits() {
		List<String> all = new ArrayList<>();
		if (this.editor == null) {
			return all;
		} else if (this.editor.problem() != null) {
			all.add("A new file instead of the damaged one");
		}

		this.editor.changes().forEach((key, value) -> all.add(SettingText.describe(this.editor, key, value)));
		return all;
	}

	@Override
	public boolean canApply() {
		return !this.screen.isWaiting() && !this.hasMistakes();
	}

	@Override
	public void applyEdits() {
		this.screen.save();
	}

	@Override
	public void discardEdits() {
		this.screen.reopen();
	}
}
