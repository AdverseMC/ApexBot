package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * A window with a title, something below it, and buttons at the bottom, such as one to go back. It is only as big as what is in it,
 * unless something takes all the room there is, see {@link #fillWith}.
 */
abstract class LayoutScreen extends SlidingScreen {
	static final int BUTTON_WIDTH = 200;
	/** With the two lines below the title. */
	private static final int HEADER_HEIGHT = 24;
	private static final int TITLE_TOP = 7;
	private static final int PADDING = 10;
	private static final int MIN_WIDTH = 224;
	private static final int TEXT_WIDTH = 270;

	private final @Nullable Screen lastScreen;
	/** Above the contents, for a box to search or type in. */
	final LinearLayout top = LinearLayout.vertical().spacing(4);
	/** Below each other. */
	final LinearLayout contents = LinearLayout.vertical().spacing(4);
	/** Next to each other at the bottom. */
	final LinearLayout footer = LinearLayout.horizontal().spacing(Page.GAP);
	/** Puts something into the room that is left. Null if the window is as small as possible. */
	private @Nullable Consumer<ScreenRectangle> filling;
	private ScreenRectangle window = ScreenRectangle.empty();

	LayoutScreen(final @Nullable Screen lastScreen, final String title) {
		super(Component.literal(title));
		this.lastScreen = lastScreen;
		this.top.defaultCellSetting().alignHorizontallyCenter();
		this.contents.defaultCellSetting().alignHorizontallyCenter();
	}

	/** Puts everything into the layouts. */
	abstract void fill();

	/** Makes the window as big as the menu. @param placing gets the room between the top and the bottom */
	final void fillWith(final Consumer<ScreenRectangle> placing) {
		this.filling = placing;
	}

	@Override
	protected void init() {
		this.fill();
		this.top.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.contents.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.footer.visitWidgets(widget -> this.addRenderableWidget(widget));
		this.repositionElements();
	}

	@Override
	final @Nullable Screen parent() {
		return this.lastScreen;
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		Style.window(graphics, this.window, HEADER_HEIGHT);
		graphics.centeredText(this.font, this.title, this.window.left() + this.window.width() / 2, this.window.top() + TITLE_TOP, Style.GOLD);
		widgets.run();
		this.drawMore(graphics, drawing);
		Style.corners(graphics, this.window);
	}

	/** For what is not added as renderable. */
	void drawMore(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
	}

	final MenuButton backButton(final String text) {
		return new MenuButton(text, BUTTON_WIDTH / 2, this::onClose);
	}

	final MenuButton addButton(final String text, final String explanation, final Runnable action) {
		return this.contents.addChild(new MenuButton(text, BUTTON_WIDTH, action).explain(explanation));
	}

	/** Some lines in the middle. */
	final MultiLineTextWidget addText(final Component text) {
		return this.contents.addChild(new MultiLineTextWidget(text, this.font).setMaxWidth(TEXT_WIDTH).setCentered(true));
	}

	final void addLabel(final LinearLayout layout, final String text) {
		layout.addChild(new StringWidget(Component.literal(text).withColor(Style.LILAC), this.font));
	}

	/** @param hint what it says as long as it is empty */
	final DrawnTextBox addBox(final String name, final String hint, final Consumer<String> typing) {
		DrawnTextBox box = this.top.addChild(new DrawnTextBox(BUTTON_WIDTH, Component.literal(name)));
		box.setHint(Component.literal(hint).withColor(Style.DULL));
		box.setResponder(typing);
		return box;
	}

	@Override
	protected void repositionElements() {
		this.top.arrangeElements();
		this.contents.arrangeElements();
		this.footer.arrangeElements();
		int topHeight = this.top.getHeight() == 0 ? 0 : this.top.getHeight() + Page.FOOTER_GAP;
		if (this.filling == null) {
			int needed = Math.max(Math.max(this.contents.getWidth(), this.top.getWidth()), Math.max(this.footer.getWidth(), this.font.width(this.title)));
			int width = Math.min(Math.max(needed + 2 * PADDING, MIN_WIDTH), this.width - 2 * SMALL_MARGIN);
			int height = HEADER_HEIGHT + topHeight + this.contents.getHeight() + 3 * PADDING + this.footer.getHeight();
			this.window = new ScreenRectangle((this.width - width) / 2, (this.height - height) / 2, width, height);
		} else {
			this.window = this.largeWindow();
		}

		int middle = this.window.left() + this.window.width() / 2;
		int topEdge = this.window.top() + HEADER_HEIGHT + (this.filling == null ? PADDING : Page.FOOTER_GAP);
		this.top.setPosition(middle - this.top.getWidth() / 2, topEdge);
		this.contents.setPosition(middle - this.contents.getWidth() / 2, topEdge + topHeight);
		if (this.filling == null) {
			this.footer.setPosition(middle - this.footer.getWidth() / 2, this.window.bottom() - PADDING - this.footer.getHeight());
		} else {
			ScreenRectangle area = this.areaBelow(this.window, topEdge + topHeight);
			this.footer.setPosition(middle - this.footer.getWidth() / 2, area.bottom() + Page.FOOTER_GAP);
			this.filling.accept(area);
		}
	}

	/** Minecraft only passes this on for the left mouse button. */
	@Override
	public boolean mouseDragged(final MouseButtonEvent event, final double x, final double y) {
		return event.button() == InputConstants.MOUSE_BUTTON_RIGHT && this.getFocused() instanceof ModelView view ? view.mouseDragged(event, x, y) : super.mouseDragged(event, x, y);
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
