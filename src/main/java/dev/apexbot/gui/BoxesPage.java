package dev.apexbot.gui;

import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Things such as kits as boxes in rows and columns. Clicking one shows what can be done with it. Above them is a button to create another. */
abstract class BoxesPage extends Page {
	private static final int TOOLBAR_HEIGHT = 30;
	private static final int BUTTON_WIDTH = 100;
	private static final int NEWS_GAP = 8;

	final MainScreen screen;
	private final Button createButton;
	/** What was done last, next to the button. */
	private final StringWidget news;
	private final WidgetGrid grid;

	BoxesPage(final MainScreen screen, final String title, final String createText, final String createTooltip, final int boxWidth, final int boxHeight, final int maxColumns) {
		super(title);
		this.screen = screen;
		this.grid = new WidgetGrid(boxWidth, boxHeight, maxColumns);
		this.createButton = this.layout.addChild(Button.builder(Component.literal(createText), button -> open(this.createScreen()))
			.tooltip(Tooltip.create(Component.literal(createTooltip))).width(BUTTON_WIDTH).build());
		// Until the server says that they may
		this.createButton.active = false;
		this.news = this.layout.addChild(new StringWidget(CommonComponents.EMPTY, Minecraft.getInstance().font));
		this.layout.addChild(this.grid);
	}

	/** What the button opens. */
	abstract Screen createScreen();

	static void open(final Screen screen) {
		Minecraft.getInstance().gui.setScreen(screen);
	}

	/**
	 * @param problem why there are none to show
	 * @param textIfEmpty shown if there are none, but no problem either
	 */
	void showBoxes(final Optional<String> problem, final List<? extends Box> boxes, final String textIfEmpty) {
		this.createButton.active = problem.isEmpty();
		this.grid.show(boxes, problem.map(SettingText::warning).orElse(Component.literal(textIfEmpty)));
	}

	/** Shows what was done next to the button. */
	void tell(final String text) {
		this.news.setMessage(Component.literal(text));
	}

	@Override
	void doLayout(final ScreenRectangle area) {
		this.grid.place(area.width(), area.height() - TOOLBAR_HEIGHT, area.top() + TOOLBAR_HEIGHT);
		int y = area.top() + (TOOLBAR_HEIGHT - this.createButton.getHeight()) / 2;
		this.createButton.setPosition(this.grid.left(), y);
		int x = this.createButton.getRight() + NEWS_GAP;
		this.news.setMaxWidth(area.width() - x - NEWS_GAP);
		this.news.setPosition(x, y + 6);
	}
}