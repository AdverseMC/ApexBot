package dev.apexbot.gui;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Players, bots or teams with a tick for each, which counts at once. With a search box, and buttons for all it finds. */
abstract class TickListScreen<T> extends MenuScreen {
	static final int CELL_WIDTH = 110;

	private final Texts texts;
	private final WidgetGrid grid = new WidgetGrid(CELL_WIDTH, TickBox.HEIGHT, true);
	private List<T> everyone = List.of();
	/** Whether a box still says something that is no longer so. */
	private boolean isOutdated;
	private @Nullable EditBox search;
	private @Nullable MenuButton tickButton;
	private @Nullable MenuButton untickButton;

	/**
	 * @param tickAll on the button that ticks everyone the search finds
	 * @param untickAll on the one that does the opposite
	 * @param nobody shown if there is nobody at all
	 */
	record Texts(String tickAll, String tickAllTooltip, String untickAll, String untickAllTooltip, String nobody) {
	}

	TickListScreen(final BoxesPage page, final String title, final Texts texts) {
		super(page, page.screen, title);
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
		this.search = this.addBox("Search", "Search...", text -> {
			this.showBoxes();
			this.grid.setScrollAmount(0.0);
		});
		this.contents.addChild(this.grid);
		this.fillWith(this.grid::place);
		this.tickButton = this.footer.addChild(this.button(this.texts.tickAll, this.texts.tickAllTooltip, true));
		this.untickButton = this.footer.addChild(this.button(this.texts.untickAll, this.texts.untickAllTooltip, false));
		this.footer.addChild(this.backButton("Back"));
		this.updateButtons();
		this.isOutdated = true;
		this.refresh();
	}

	private MenuButton button(final String text, final String explanation, final boolean isTicking) {
		return new MenuButton(text, BUTTON_WIDTH / 2 - Page.GAP, () -> {
			this.change(this.shown().stream().filter(one -> this.isTicked(one) != isTicking).toList(), isTicking);
			this.showBoxes();
		}).explain(explanation);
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
			this.shown().stream().map(one -> new TickBox(this.text(one), this.isTicked(one), isTicked -> this.change(List.of(one), isTicked))).toList(),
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
}
