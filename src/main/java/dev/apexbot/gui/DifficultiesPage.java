package dev.apexbot.gui;

import dev.apexbot.network.DifficultyPackets.Ask;
import dev.apexbot.network.DifficultyPackets.Chosen;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** How well bots fight: all of them, those of a team, or a single one. What a difficulty means is on the {@link ConfigScreen}. */
final class DifficultiesPage extends Page {
	private static final int MAX_WIDTH = 268;
	private static final int MARGIN = 15;
	private static final int TOP = 5;
	private static final int BAR_WIDTH = 206;
	private static final int BAR_HEIGHT = 24;
	private static final int WHEEL_WIDTH = 160;
	private static final int WHEEL_HEIGHT = 108;
	private static final int WHEEL_STEP = 24;

	/** @param id its name in commands */
	private record Level(String id, String explanation) {
	}

	private static final List<Level> LEVELS = List.of(
		new Level("easy", "Hits slowly, misses often, and reacts late."),
		new Level("medium", "Makes some mistakes. New bots start with this, unless you choose another one for all bots."),
		new Level("hard", "Hits fast, rarely misses, and goes on fighting after a totem saved it."),
		new Level("extreme", "As good as a bot can be: hits at full charge, hardly ever misses, and reacts at once.")
	);

	private final WhoseBar bar;
	private final ScrollWheel wheel = new ScrollWheel(
		"Difficulty", LEVELS.stream().map(level -> SettingText.name(level.id)).toList(), true, WHEEL_WIDTH, WHEEL_HEIGHT, WHEEL_STEP, 2.0F, this::choose
	);
	/** What the chosen one means, or why there is none. */
	private final MultiLineTextWidget message = new MultiLineTextWidget(CommonComponents.EMPTY, Minecraft.getInstance().font).setCentered(true);
	private ScreenRectangle area = ScreenRectangle.empty();

	DifficultiesPage(final MainScreen screen) {
		super("Difficulties");
		this.wheel.setBoxSize(120, 24);
		this.bar = new WhoseBar(screen, this::refresh, this::opened);
		this.bar.addTo(this.layout, () -> {
			this.layout.addChild(this.wheel);
			this.layout.addChild(this.message);
		});
		GuiParts.setVisible(this.wheel, false);
	}

	private void choose(final int level) {
		// At once. The server's answer has the last word
		this.tell(Component.literal(LEVELS.get(level).explanation));
		this.ask(Optional.of(LEVELS.get(level).id));
	}

	/** Asks the server, which calls {@link #show}. */
	void refresh() {
		this.bar.forgetQuestions();
		this.ask(Optional.empty());
	}

	private void ask(final Optional<String> level) {
		if (MainMenu.ask(new Ask(this.bar.whose(), level))) {
			this.bar.asked();
		} else {
			this.tell(SettingText.warning("Difficulties are kept on the server, and this one does not have the same version of ApexBot."));
		}
	}

	void show(final Chosen chosen) {
		if (this.bar.show(chosen.choices(), chosen.problem().isPresent())) {
			GuiParts.setVisible(this.wheel, chosen.isAllowed());
			int level = LEVELS.stream().map(Level::id).toList().indexOf(chosen.difficulty().orElse(""));
			if (level == ScrollWheel.NONE) {
				this.wheel.showNone(chosen.mixture().isEmpty() ? "Not chosen" : "Mixed");
			} else {
				this.wheel.show(level);
			}

			String text = !chosen.mixture().isEmpty() ? "Now mixed: " + chosen.mixture() : level == ScrollWheel.NONE ? "This team has no difficulty yet. Bots that join keep their own." : LEVELS.get(level).explanation;
			this.tell(chosen.problem().<Component>map(SettingText::warning).orElse(Component.literal(text)));
		}
	}

	private void tell(final Component text) {
		this.message.setMessage(text);
		this.placeMessage();
	}

	private void opened(final boolean isOpen) {
		// Otherwise it would get the clicks on what covers it
		this.wheel.active = !isOpen;
		if (isOpen) {
			// There may be new teams
			this.refresh();
		}
	}

	@Override
	boolean mouseClicked(final double x, final double y) {
		return this.bar.mouseClicked(x, y);
	}

	@Override
	boolean keyPressed(final KeyEvent event) {
		return this.bar.keyPressed(event);
	}

	@Override
	void doLayout(final ScreenRectangle newArea) {
		this.area = newArea;
		int middle = newArea.left() + newArea.width() / 2;
		int top = newArea.top() + TOP;
		this.bar.place(middle - BAR_WIDTH / 2, top, BAR_WIDTH, newArea.bottom());
		this.wheel.setPosition(middle - WHEEL_WIDTH / 2, top + BAR_HEIGHT);
		this.placeMessage();
	}

	private void placeMessage() {
		this.message.setMaxWidth(Math.max(Math.min(this.area.width() - 2 * MARGIN, MAX_WIDTH), 1));
		this.message.setPosition(this.area.left() + (this.area.width() - this.message.getWidth()) / 2, this.area.top() + TOP + BAR_HEIGHT + WHEEL_HEIGHT + 4);
	}
}
