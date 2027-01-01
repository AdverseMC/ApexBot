package dev.apexbot.gui;

import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** The settings in the {@link ConfigPart}, under their headings. */
final class SettingList extends PageList {
	private static final int ROW_HEIGHT = 36;
	private static final int BOX_WIDTH = 46;
	private static final int RESET_WIDTH = 38;
	private static final int GAP = 4;
	private static final int MARGIN = 6;
	private static final int RED = 0xFFFF5555;
	private static final Component MIXED = Component.literal("Mixed");

	private final Runnable changing;
	private final Font font = Minecraft.getInstance().font;
	private final RowTooltip tooltip = new RowTooltip();
	/** Null until it is known. */
	private @Nullable ConfigEditor editor;
	private Place place = Place.EVERYWHERE;
	/** From top to bottom, with headings in between. */
	private List<Row> rows = List.of();
	/** How far down each setting is. */
	private Map<String, Integer> tops = Map.of();
	private String emptyText = "";

	/** @param changing called after every change */
	SettingList(final Runnable changing) {
		super(ROW_HEIGHT + WidgetRow.GAP);
		this.changing = changing;
	}

	/** Stays where it is, even if there are now more or fewer settings further up. */
	void show(final @Nullable ConfigEditor newEditor, final List<SettingInfo> settings, final Place where) {
		double scroll = this.scrollAmount();
		Map<String, Integer> before = this.tops;
		this.editor = newEditor;
		this.place = where;
		this.rows = new ArrayList<>();
		this.tops = new LinkedHashMap<>();
		this.emptyText = newEditor == null ? "The server has not sent its settings." : "Nothing here for this mode, difficulty and search";
		String group = "";
		int top = 0;
		for (SettingInfo setting : settings) {
			if (!setting.group().equals(group)) {
				group = setting.group();
				TextRow heading = new TextRow(this.font, Component.literal(group).withColor(Style.GOLD), Integer.MAX_VALUE, this.rows.isEmpty() ? 0 : 4);
				this.rows.add(heading);
				top += heading.height();
			}

			this.rows.add(new SettingRow(setting));
			this.tops.put(setting.name(), top);
			top += this.defaultEntryHeight;
		}

		this.arrange();
		// The first one in view that is still there keeps its place
		for (Map.Entry<String, Integer> old : before.entrySet()) {
			Integer now = this.tops.get(old.getKey());
			if (now != null && old.getValue() >= scroll) {
				this.setScrollAmount(scroll + now - old.getValue());
				return;
			}
		}

		// With nothing in common, such as another mode, there is no place to keep
		if (before.keySet().stream().noneMatch(this.tops::containsKey)) {
			this.setScrollAmount(0.0);
		}
	}

	@Override
	void fill() {
		this.rows.forEach(row -> this.addEntry(row, row instanceof TextRow heading ? heading.height() : this.defaultEntryHeight));
		if (this.rows.isEmpty()) {
			this.addText(Component.literal(this.emptyText));
		}
	}

	/** Whether something is typed in that cannot be used. */
	boolean hasMistakes() {
		return this.rows.stream().anyMatch(row -> row instanceof SettingRow setting && setting.isWrong);
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		SettingRow row = this.active && this.getHovered() instanceof SettingRow hovered ? hovered : null;
		ScreenRectangle where = row == null ? ScreenRectangle.empty() : new ScreenRectangle(this.getX(), row.getContentY(), this.rowWidth(), ROW_HEIGHT);
		this.tooltip.draw(graphics, row, where, () -> row.explain(), mouseX, mouseY);
	}

	/** One setting: its name and value, then a slider and a box for a number, or a toggle for a switch, and a button to reset it. */
	private final class SettingRow extends Row {
		private final SettingInfo setting;
		private final @Nullable ValueSlider slider;
		private final @Nullable EditBox box;
		private final @Nullable Switch switchButton;
		private final MenuButton resetButton = new MenuButton("Reset", RESET_WIDTH, this::reset);
		/** The value in words. */
		private Component shown = CommonComponents.EMPTY;
		private boolean isWrong;
		/** While the widgets are being changed from here, and not by the player. */
		private boolean isUpdating;

		private SettingRow(final SettingInfo setting) {
			this.setting = setting;
			boolean isSwitch = setting.isSwitch();
			this.slider = isSwitch ? null : new ValueSlider(this, setting.slider(SettingList.this.editor.defaults(setting, Place.EVERYWHERE).values()));
			this.box = isSwitch ? null : new DrawnTextBox(BOX_WIDTH, Component.literal(setting.label()));
			this.switchButton = isSwitch ? new Switch(this) : null;
			if (this.box != null) {
				this.box.setResponder(this::typed);
			}

			this.update(true);
		}

		private void flip() {
			Map<Place, String> values = this.values();
			this.change(SettingText.isMixed(values) || values.containsValue("false") ? "true" : "false");
			this.update(true);
		}

		private void reset() {
			SettingList.this.editor.reset(this.setting, SettingList.this.place);
			this.isWrong = false;
			this.update(true);
			SettingList.this.changing.run();
		}

		private void typed(final String text) {
			if (this.isUpdating) {
				return;
			}

			if (text.isBlank()) {
				SettingList.this.editor.reset(this.setting, SettingList.this.place);
				this.isWrong = false;
			} else {
				this.change(text);
			}

			// Leave the box alone, or it would interfere with typing
			this.update(false);
			SettingList.this.changing.run();
		}

		private void slidTo(final String value) {
			this.change(value);
			this.update(true);
		}

		private void change(final String text) {
			try {
				SettingList.this.editor.set(this.setting, SettingList.this.place, text);
				this.isWrong = false;
			} catch (IllegalArgumentException e) {
				this.isWrong = true;
			}

			SettingList.this.changing.run();
		}

		private Map<Place, String> values() {
			return SettingList.this.editor.values(this.setting, SettingList.this.place);
		}

		/** What is set here, or else what applies here. Null if that is not the same for all. */
		private @Nullable String value() {
			String own = SettingList.this.editor.own(this.setting, SettingList.this.place);
			Map<Place, String> values = this.values();
			return own != null ? own : SettingText.isMixed(values) ? null : values.values().iterator().next();
		}

		/** Shows the current value everywhere in this row. */
		private void update(final boolean withBox) {
			this.isUpdating = true;
			String value = this.value();
			boolean isBeyond = value != null && this.setting.isBeyondSlider(value);
			if (this.switchButton != null) {
				this.shown = value == null ? MIXED : value.equals("true") ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
				this.switchButton.show(value, this.shown);
			}

			if (this.slider != null && !this.isWrong) {
				String text = value == null ? "" : this.setting.unit().describeBriefly(value);
				this.shown = value == null ? MIXED : isBeyond ? SettingText.warning(text) : Component.literal(text);
				this.slider.show(value, this.shown);
			}

			if (this.box != null) {
				if (withBox) {
					this.box.setValue(value == null ? "" : value);
				}

				this.box.setHint(Component.literal(value == null ? MIXED.getString() : value).withColor(Style.DULL));
				this.box.setTextColor(this.isWrong || isBeyond ? RED : Style.WHITE);
			}

			this.resetButton.active = this.isWrong || SettingList.this.editor.own(this.setting, SettingList.this.place) != null;
			this.isUpdating = false;
		}

		private List<FormattedCharSequence> explain() {
			return SettingText.tooltip(SettingList.this.editor, this.setting, SettingList.this.place, this.isWrong).stream()
				.flatMap(line -> line.getString().isEmpty() ? Stream.of(FormattedCharSequence.EMPTY) : SettingList.this.font.split(line, RowTooltip.WIDTH).stream()).toList();
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			int x = this.getContentX();
			int y = this.getContentY();
			int right = this.getContentRight();
			Style.panel(graphics, x, y, right - x, ROW_HEIGHT);
			int valueLeft = right - MARGIN - SettingList.this.font.width(this.shown);
			graphics.text(SettingList.this.font, Box.shorten(this.setting.label(), valueLeft - GAP - x - MARGIN), x + MARGIN, y + 4, Style.WHITE);
			graphics.text(SettingList.this.font, this.shown, valueLeft, y + 4, Style.GOLD);
			int top = y + 15;
			this.resetButton.setPosition(right - 3 - RESET_WIDTH, top);
			if (this.box != null && this.slider != null) {
				this.box.setPosition(this.resetButton.getX() - GAP / 2 - BOX_WIDTH, top);
				this.slider.setPosition(x + MARGIN, top);
				this.slider.setWidth(this.box.getX() - GAP - x - MARGIN);
			} else if (this.switchButton != null) {
				this.switchButton.setPosition(x + MARGIN, top + 2);
			}

			this.widgets().forEach(widgets);
		}

		private List<AbstractWidget> widgets() {
			return this.switchButton != null ? List.of(this.switchButton, this.resetButton) : List.of(this.slider, this.box, this.resetButton);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return this.widgets();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return this.widgets();
		}
	}

	private static final class Switch extends DrawnButton {
		private final SettingRow row;
		/** In the middle if it is not the same for all modes and difficulties. */
		private final Glide knob = new Glide();
		private boolean isShown;
		private boolean isOn;

		private Switch(final SettingRow row) {
			super(Style.TOGGLE_WIDTH, Style.TOGGLE_HEIGHT, CommonComponents.EMPTY);
			this.row = row;
		}

		private void show(final @Nullable String value, final Component text) {
			double target = value == null ? 0.5 : value.equals("true") ? 1.0 : 0.0;
			if (!this.isShown) {
				this.knob.jump(target);
			} else if (target != this.knob.target()) {
				this.knob.go(target);
			}

			this.isShown = true;
			this.isOn = target == 1.0;
			this.setMessage(text);
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			this.row.flip();
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.toggle(graphics, this.getX(), this.getY(), this.isOn, this.knob.now());
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			if (this.isLit()) {
				graphics.outline(this.getX() - 1, this.getY() - 1, this.getWidth() + 2, this.getHeight() + 2, Style.DARK_GOLD);
			}
		}
	}

	private static final class ValueSlider extends DrawnSlider {
		private final SettingRow row;
		private final SettingInfo.Slider range;
		/** Null if it is not the same for all modes and difficulties. */
		private @Nullable String shown;

		private ValueSlider(final SettingRow row, final SettingInfo.Slider range) {
			super(0, MenuButton.HEIGHT, CommonComponents.EMPTY, 0.0);
			this.row = row;
			this.range = range;
		}

		private void show(final @Nullable String newValue, final Component text) {
			this.shown = newValue;
			if (newValue == null) {
				this.value = 0.5;
			} else if (!this.range.value(this.value).equals(newValue)) {
				// Otherwise stay under the mouse, which is close enough
				this.value = this.range.position(newValue);
			}

			this.setMessage(text);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics) {
			Style.slider(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.value, this.isLit());
		}

		/** The arrow keys go in single steps, not in pixels. */
		@Override
		public boolean keyPressed(final KeyEvent event) {
			if (this.canChangeValue && (event.isLeft() || event.isRight())) {
				String from = this.shown != null ? this.shown : this.range.value(this.value);
				this.row.slidTo(this.range.next(from, event.isRight()));
				return true;
			}

			return super.keyPressed(event);
		}

		@Override
		protected void updateMessage() {
			// SettingRow.update does it
		}

		@Override
		protected void applyValue() {
			this.row.slidTo(this.range.value(this.value));
		}
	}
}
