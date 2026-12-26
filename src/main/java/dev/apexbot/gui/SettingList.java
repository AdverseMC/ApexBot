package dev.apexbot.gui;

import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Vector2i;
import org.joml.Vector2ic;
import org.jspecify.annotations.Nullable;

/** The settings on the {@link ConfigScreen}, under their headings. */
final class SettingList extends DrawnList {
	private static final int ROW_HEIGHT = 24;
	private static final int MAX_ROW_WIDTH = 400;
	private static final int TOOLTIP_WIDTH = 230;
	private static final int MIN_TOOLTIP_WIDTH = 150;
	/** Around the text, and to whatever is next to it. */
	private static final int TOOLTIP_MARGIN = 6;
	private static final int SLIDER_WIDTH = 90;
	private static final int BOX_WIDTH = 46;
	private static final int RESET_WIDTH = 40;
	private static final int GAP = 4;
	private static final int WHITE = -1;
	/** The same as for wrong numbers on Minecraft's own game rules screen. */
	private static final int RED = -65536;
	private static final Component MIXED = Component.literal("Mixed");

	private final ConfigScreen screen;
	private final ConfigEditor editor;
	private final Font font = Minecraft.getInstance().font;
	private Place place = Place.EVERYWHERE;

	SettingList(final ConfigScreen screen, final ConfigEditor editor, final int width, final HeaderAndFooterLayout layout) {
		super(Minecraft.getInstance(), width, layout.getContentHeight(), layout.getHeaderHeight(), ROW_HEIGHT);
		this.screen = screen;
		this.editor = editor;
	}

	/** Stays where it is, even if there are now more or fewer settings further up. */
	void show(final List<SettingInfo> settings, final Place where) {
		double scroll = this.scrollAmount();
		List<Row> before = List.copyOf(this.children());
		this.place = where;
		this.setFocused(null);
		this.clearEntries();
		String group = "";
		for (SettingInfo setting : settings) {
			if (!setting.group().equals(group)) {
				group = setting.group();
				this.addEntry(new TextRow(Component.literal(group)));
			}

			this.addEntry(new SettingRow(setting));
		}

		if (settings.isEmpty()) {
			this.addEntry(new TextRow(Component.literal("Nothing here for this mode, difficulty and search")));
		}

		// The first one in view that is still there keeps its place
		for (int i = (int)Math.ceil(scroll / ROW_HEIGHT); i < before.size(); i++) {
			int now = before.get(i) instanceof SettingRow row ? this.indexOf(row.setting) : -1;
			if (now >= 0) {
				this.setScrollAmount(scroll + (now - i) * ROW_HEIGHT);
				return;
			}
		}

		// With nothing in common, such as another mode, there is no place to keep
		boolean isNew = before.stream().noneMatch(row -> row instanceof SettingRow setting && this.indexOf(setting.setting) >= 0);
		this.setScrollAmount(isNew ? 0.0 : scroll);
	}

	private int indexOf(final SettingInfo setting) {
		for (int i = 0; i < this.children().size(); i++) {
			if (this.children().get(i) instanceof SettingRow row && row.setting == setting) {
				return i;
			}
		}

		return -1;
	}

	/** Whether something is typed in that cannot be used. */
	boolean hasMistakes() {
		return this.children().stream().anyMatch(row -> row instanceof SettingRow setting && setting.isWrong);
	}

	@Override
	public int getRowWidth() {
		return Math.min(this.width - 30, MAX_ROW_WIDTH);
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		if (this.getHovered() instanceof SettingRow row) {
			graphics.setTooltipForNextFrame(this.font, row.tooltip, (screenWidth, screenHeight, x, y, width, height) -> this.besideTheControls(row, screenHeight, width, height), mouseX, mouseY, true);
		}
	}

	/** Not at the mouse, where it would cover the slider that is being moved. */
	private Vector2ic besideTheControls(final SettingRow row, final int screenHeight, final int width, final int height) {
		int left = this.getRowLeft() - width - TOOLTIP_MARGIN;
		// Over the names if there is no room next to the list
		int x = left >= TOOLTIP_MARGIN ? left : Math.max(this.controlsLeft() - width - TOOLTIP_MARGIN, TOOLTIP_MARGIN);
		int y = Math.max(Math.min(row.getY() + TOOLTIP_MARGIN, screenHeight - height - TOOLTIP_MARGIN), TOOLTIP_MARGIN);
		return new Vector2i(x, y);
	}

	private int controlsLeft() {
		return this.getRowRight() - 2 - RESET_WIDTH - BOX_WIDTH - SLIDER_WIDTH - 2 * GAP;
	}

	/** Breaks the texts into lines again, after the window has changed its size. */
	void fitTexts() {
		for (Row row : this.children()) {
			if (row instanceof SettingRow setting) {
				setting.fitTexts();
			}
		}
	}

	private final class TextRow extends Row {
		private final Component text;

		private TextRow(final Component text) {
			this.text = text;
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			graphics.text(SettingList.this.font, this.text, this.getContentXMiddle() - SettingList.this.font.width(this.text) / 2, this.getContentY() + 8, WHITE);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of();
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of();
		}
	}

	/** One setting: a slider and a box for a number, or a button for a switch, and a button to reset it. */
	private final class SettingRow extends Row {
		private final SettingInfo setting;
		private List<FormattedCharSequence> label = List.of();
		private final @Nullable ValueSlider slider;
		private final @Nullable EditBox box;
		private final @Nullable Button switchButton;
		private final Button resetButton;
		private List<FormattedCharSequence> tooltip = List.of();
		private boolean isWrong;
		/** While the widgets are being changed from here, and not by the player. */
		private boolean isUpdating;

		private SettingRow(final SettingInfo setting) {
			this.setting = setting;
			Component name = Component.literal(setting.label());
			boolean isSwitch = setting.isSwitch();
			this.slider = isSwitch ? null : new ValueSlider(this, setting.slider(SettingList.this.editor.defaults(setting, Place.EVERYWHERE).values()));
			this.box = isSwitch ? null : new EditBox(SettingList.this.font, BOX_WIDTH, 20, name);
			this.switchButton = isSwitch ? Button.builder(CommonComponents.OPTION_OFF, button -> this.flip()).width(SLIDER_WIDTH + GAP + BOX_WIDTH).build() : null;
			this.resetButton = Button.builder(Component.translatable("controls.reset"), button -> this.reset()).width(RESET_WIDTH).build();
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
			SettingList.this.screen.updateButtons();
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
			SettingList.this.screen.updateButtons();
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

			SettingList.this.screen.updateButtons();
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
				this.switchButton.setMessage(value == null ? MIXED : value.equals("true") ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
			}

			if (this.slider != null && !this.isWrong) {
				String text = value == null ? "" : this.setting.unit().describeBriefly(value);
				this.slider.show(value, value == null ? MIXED : isBeyond ? SettingText.warning(text) : Component.literal(text));
			}

			if (this.box != null) {
				if (withBox) {
					this.box.setValue(value == null ? "" : value);
				}

				this.box.setHint(value == null ? MIXED.copy().withStyle(EditBox.DEFAULT_HINT_STYLE) : Component.literal(value).withStyle(EditBox.DEFAULT_HINT_STYLE));
				this.box.setTextColor(this.isWrong || isBeyond ? RED : EditBox.DEFAULT_TEXT_COLOR);
			}

			this.resetButton.active = this.isWrong || SettingList.this.editor.own(this.setting, SettingList.this.place) != null;
			this.isUpdating = false;
			this.fitTexts();
		}

		private void fitTexts() {
			this.label = SettingList.this.font.split(Component.literal(this.setting.label()), SettingList.this.controlsLeft() - GAP - SettingList.this.getRowLeft() - 2);
			int width = Math.clamp(SettingList.this.controlsLeft() - 3 * TOOLTIP_MARGIN, MIN_TOOLTIP_WIDTH, TOOLTIP_WIDTH);
			this.tooltip = SettingText.tooltip(SettingList.this.editor, this.setting, SettingList.this.place, this.isWrong).stream()
				.flatMap(line -> line.getString().isEmpty() ? Stream.of(FormattedCharSequence.EMPTY) : SettingList.this.font.split(line, width).stream()).toList();
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			int top = this.getContentY();
			int lines = Math.min(this.label.size(), 2);
			for (int i = 0; i < lines; i++) {
				graphics.text(SettingList.this.font, this.label.get(i), this.getContentX(), top + (lines == 1 ? 6 : 1 + i * 10), WHITE);
			}

			int right = this.getContentRight();
			for (AbstractWidget widget : this.widgets().reversed()) {
				right -= widget.getWidth();
				widget.setPosition(right, top);
				widgets.accept(widget);
				right -= GAP;
			}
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

	private static final class ValueSlider extends AbstractSliderButton {
		private final SettingRow row;
		private final SettingInfo.Slider range;
		/** Null if it is not the same for all modes and difficulties. */
		private @Nullable String shown;

		private ValueSlider(final SettingRow row, final SettingInfo.Slider range) {
			super(0, 0, SLIDER_WIDTH, 20, CommonComponents.EMPTY, 0.0);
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
