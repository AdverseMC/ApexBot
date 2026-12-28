package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** A screen about one kit, team, move or build, opened from its {@link BoxesPage}. Goes back there once the server has done what was asked. */
abstract class MenuScreen extends SlidingScreen {
	static final int BUTTON_WIDTH = 200;
	private static final int TICK_BOX_GAP = 8;

	final BoxesPage page;
	private final Screen lastScreen;
	final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);

	MenuScreen(final BoxesPage page, final Screen lastScreen, final String title) {
		super(Component.literal(title));
		this.page = page;
		this.lastScreen = lastScreen;
	}

	/** Puts everything into the layout. */
	abstract void fill();

	@Override
	protected void init() {
		this.fill();
		this.layout.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.repositionElements();
	}

	@Override
	Screen parent() {
		return this.lastScreen;
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		widgets.run();
	}

	/** The title at the top, and at the bottom only the button to go back. */
	void addFrame() {
		this.layout.addTitleHeader(this.title, this.font);
		this.layout.addToFooter(this.backButton(CommonComponents.GUI_BACK));
	}

	Button backButton(final Component text) {
		return Button.builder(text, button -> this.onClose()).width(BUTTON_WIDTH / 2).build();
	}

	/**
	 * A box to tick, with one line of text.
	 *
	 * @param width with the text. If that does not fit, it is only there completely when the mouse is over it
	 */
	Checkbox tickBox(final String text, final int width, final boolean isTicked, final Consumer<Boolean> ticking) {
		String shown = Box.shorten(text, width - Checkbox.getBoxSize(this.font) - TICK_BOX_GAP);
		Checkbox.Builder box = Checkbox.builder(Component.literal(shown), this.font).selected(isTicked).maxWidth(width).onValueChange((clicked, isTickedNow) -> ticking.accept(isTickedNow));
		return (shown.equals(text) ? box : box.tooltip(Tooltip.create(Component.literal(text)))).build();
	}

	void addButton(final LinearLayout buttons, final String text, final String explanation, final Runnable action) {
		buttons.addChild(Button.builder(Component.literal(text), button -> action.run()).tooltip(Tooltip.create(Component.literal(explanation))).width(BUTTON_WIDTH).build());
	}

	/** For what cannot be undone. */
	void askFirst(final String question, final String warning, final Component yesText, final Runnable action) {
		this.minecraft.gui.setScreen(new ConfirmScreen(yes -> {
			// Back here first, because this is what gets the answer
			this.minecraft.gui.setScreen(this);
			if (yes) {
				action.run();
			}
		}, Component.literal(question), SettingText.warning(warning), yesText, CommonComponents.GUI_CANCEL));
	}

	/** Where to go after the message that something did not work. */
	Screen afterProblem() {
		return this;
	}

	void answered(final Answer answer) {
		if (answer.worked()) {
			this.page.tell(answer.text());
			this.minecraft.gui.setScreen(this.page.screen);
		} else {
			this.minecraft.gui.setScreen(new AlertScreen(() -> this.minecraft.gui.setScreen(this.afterProblem()), Component.literal("That did not work"), SettingText.warning(answer.text())));
		}
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.lastScreen);
	}

	/** See {@link MainScreen#isPauseScreen()}. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
