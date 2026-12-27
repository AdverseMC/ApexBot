package dev.apexbot.gui;

import dev.apexbot.network.DifficultyPackets.Ask;
import dev.apexbot.network.DifficultyPackets.Chosen;
import java.util.LinkedHashMap;
import java.util.Map;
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
	private static final int ROW_HEIGHT = 26;
	private static final int GAP = 4;

	private final WhoseBar bar;
	/** By the names of the difficulties in commands. */
	private final Map<String, ChoiceButton> buttons = new LinkedHashMap<>();
	private final MultiLineTextWidget message = new MultiLineTextWidget(CommonComponents.EMPTY, Minecraft.getInstance().font).setCentered(true);
	private ScreenRectangle area = ScreenRectangle.empty();
	private boolean isAllowed;
	private boolean isCovered;

	DifficultiesPage(final MainScreen screen) {
		super("Difficulties");
		this.bar = new WhoseBar(screen, this::refresh, this::opened);
		this.addButton("easy", "Hits slowly, misses often, and reacts late.");
		this.addButton("medium", "Makes some mistakes. New bots start with this, unless you choose another one for all bots.");
		this.addButton("hard", "Hits fast, rarely misses, and goes on fighting after a totem saved it.");
		this.addButton("extreme", "As good as a bot can be: hits at full charge, hardly ever misses, and reacts at once.");
		this.bar.addTo(this.layout, () -> {
			this.buttons.values().forEach(this.layout::addChild);
			this.layout.addChild(this.message);
		});
		this.updateButtons();
	}

	private void addButton(final String level, final String explanation) {
		this.buttons.put(level, new ChoiceButton(SettingText.name(level), explanation, () -> {
			// At once. The server's answer has the last word
			this.mark(Optional.of(level));
			this.ask(Optional.of(level));
		}));
	}

	/** Asks the server, which calls {@link #show}. */
	void refresh() {
		this.ask(Optional.empty());
	}

	private void ask(final Optional<String> level) {
		if (!MainMenu.ask(new Ask(this.bar.whose(), level))) {
			this.tell(SettingText.warning("Difficulties are kept on the server, and this one does not have the same version of ApexBot."));
		}
	}

	void show(final Chosen chosen) {
		if (this.bar.show(chosen.choices(), chosen.problem().isPresent())) {
			this.isAllowed = chosen.isAllowed();
			this.updateButtons();
			this.mark(chosen.difficulty());
			this.tell(chosen.problem().<Component>map(SettingText::warning).orElse(Component.literal(chosen.mixture().isEmpty() ? "" : "Now mixed: " + chosen.mixture())));
		}
	}

	/** If none is chosen, none is gray, unless there is nothing to choose. */
	private void mark(final Optional<String> chosen) {
		this.buttons.forEach((level, button) -> button.setGray(!this.isAllowed || chosen.isPresent() && !chosen.get().equals(level)));
	}

	private void tell(final Component text) {
		this.message.setMessage(text);
		this.placeMessage();
	}

	private void updateButtons() {
		this.buttons.values().forEach(button -> button.setUsable(this.isAllowed && !this.isCovered));
	}

	private void opened(final boolean isOpen) {
		this.isCovered = isOpen;
		this.updateButtons();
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
	public void doLayout(final ScreenRectangle newArea) {
		this.area = newArea;
		int buttonWidth = (Math.min(newArea.width() - 2 * MARGIN, MAX_WIDTH) - (this.buttons.size() - 1) * GAP) / this.buttons.size();
		int width = buttonWidth * this.buttons.size() + (this.buttons.size() - 1) * GAP;
		int left = newArea.left() + (newArea.width() - width) / 2;
		int top = newArea.top() + TOP;
		this.bar.place(left, top, width, newArea.bottom());
		int x = left;
		for (ChoiceButton button : this.buttons.values()) {
			button.setWidth(buttonWidth);
			button.setPosition(x, top + ROW_HEIGHT);
			x += buttonWidth + GAP;
		}

		this.placeMessage();
	}

	private void placeMessage() {
		this.message.setMaxWidth(Math.max(Math.min(this.area.width() - 2 * MARGIN, MAX_WIDTH), 1));
		this.message.setPosition(this.area.left() + (this.area.width() - this.message.getWidth()) / 2, this.area.top() + TOP + 2 * ROW_HEIGHT);
	}
}
