package dev.apexbot.gui;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Players, bots or teams with a tick for each, which counts at once. With a search box, and buttons for all it finds. */
abstract class TickListScreen<T> extends MenuScreen {
	private static final int HEADER_HEIGHT = 52;
	private static final int CELL_WIDTH = 130;
	private static final int CELL_HEIGHT = 18;
	private static final int MAX_COLUMNS = 3;

	private final Texts texts;
	private final WidgetGrid grid = new WidgetGrid(CELL_WIDTH, CELL_HEIGHT, MAX_COLUMNS);
	private List<T> everyone = List.of();
	/** Whether a box still says something that is no longer so. */
	private boolean isOutdated;
	private @Nullable EditBox search;
	private @Nullable Button tickButton;
	private @Nullable Button untickButton;

	/**
	 * @param tickAll on the button that ticks everyone the search finds
	 * @param untickAll on the one that does the opposite
	 * @param nobody shown if there is nobody at all
	 */
	record Texts(String tickAll, String tickAllTooltip, String untickAll, String untickAllTooltip, String nobody) {
	}

	TickListScreen(final MenuScreen lastScreen, final String title, final Texts texts) {
		super(lastScreen.page, lastScreen, title);
		this.texts = texts;
	}

	/** Asks the server, which calls {@link #show} with everyone. */
	abstract void refresh();

	abstract String text(T one);

	abstract boolean isTicked(T one);

	/** Tells the server. Until it answers, {@link #expect} says how it will be. */
	abstract void change(List<T> which, boolean isTicked);

	@Override
	void fill() {
		this.layout.setHeaderHeight(HEADER_HEIGHT);
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(6));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		this.search = header.addChild(new EditBox(this.font, BUTTON_WIDTH, 20, Component.literal("Search")));
		this.search.setHint(Component.literal("Search...").withStyle(EditBox.SEARCH_HINT_STYLE));
		this.search.setResponder(text -> {
			this.showBoxes();
			this.grid.setScrollAmount(0.0);
		});
		this.layout.addToContents(this.grid);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.tickButton = footer.addChild(this.button(this.texts.tickAll, this.texts.tickAllTooltip, true));
		this.untickButton = footer.addChild(this.button(this.texts.untickAll, this.texts.untickAllTooltip, false));
		footer.addChild(this.backButton(CommonComponents.GUI_BACK));
		this.updateButtons();
		this.isOutdated = true;
		this.refresh();
	}

	private Button button(final String text, final String explanation, final boolean isTicking) {
		return Button.builder(Component.literal(text), button -> {
			this.change(this.shown().stream().filter(one -> this.isTicked(one) != isTicking).toList(), isTicking);
			this.showBoxes();
		}).tooltip(Tooltip.create(Component.literal(explanation))).width(BUTTON_WIDTH / 2).build();
	}

	List<T> everyone() {
		return this.everyone;
	}

	/** What the server says. It has the last word. */
	void show(final List<T> now) {
		if (this.isOutdated || !now.equals(this.everyone)) {
			this.everyone = now;
			this.showBoxes();
		}
	}

	/**
	 * How it will be once the server has answered.
	 *
	 * @param isTextChanging whether what is written next to a tick is about to change too
	 */
	void expect(final List<T> soon, final boolean isTextChanging) {
		this.everyone = soon;
		this.isOutdated |= isTextChanging;
		this.updateButtons();
	}

	private List<T> shown() {
		String typed = this.search == null ? "" : this.search.getValue().toLowerCase(Locale.ROOT).trim();
		return this.everyone.stream().filter(one -> this.text(one).toLowerCase(Locale.ROOT).contains(typed)).toList();
	}

	private void showBoxes() {
		this.isOutdated = false;
		this.grid.show(
			this.shown().stream().map(one -> this.tickBox(this.text(one), CELL_WIDTH, this.isTicked(one), isTicked -> this.change(List.of(one), isTicked))).toList(),
			Component.literal(this.everyone.isEmpty() ? this.texts.nobody : "Nobody is called that")
		);
		this.updateButtons();
	}

	private void updateButtons() {
		if (this.tickButton != null && this.untickButton != null) {
			this.tickButton.active = this.shown().stream().anyMatch(one -> !this.isTicked(one));
			this.untickButton.active = this.shown().stream().anyMatch(this::isTicked);
		}
	}

	@Override
	protected void setInitialFocus() {
		if (this.search != null) {
			this.setInitialFocus(this.search);
		}
	}

	@Override
	protected void repositionElements() {
		this.grid.place(this.width, this.layout.getContentHeight(), HEADER_HEIGHT);
		super.repositionElements();
	}
}