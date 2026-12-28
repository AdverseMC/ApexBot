package dev.apexbot.gui;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A small screen with a title, something below it, and a way back. */
abstract class LayoutScreen extends SlidingScreen {
	static final int BUTTON_WIDTH = 200;

	private final @Nullable Screen lastScreen;
	final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);

	LayoutScreen(final @Nullable Screen lastScreen, final String title) {
		super(Component.literal(title));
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
	final @Nullable Screen parent() {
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

	void addButton(final LinearLayout buttons, final String text, final String explanation, final Runnable action) {
		buttons.addChild(Button.builder(Component.literal(text), button -> action.run()).tooltip(Tooltip.create(Component.literal(explanation))).width(BUTTON_WIDTH).build());
	}

	@Override
	protected void repositionElements() {
		this.layout.arrangeElements();
	}

	@Override
	public void onClose() {
		this.leaveTo(this.lastScreen);
	}

	/** As where it was opened from. See {@link MainScreen#isPauseScreen()}. */
	@Override
	public boolean isPauseScreen() {
		return this.lastScreen != null && this.lastScreen.isPauseScreen();
	}
}
