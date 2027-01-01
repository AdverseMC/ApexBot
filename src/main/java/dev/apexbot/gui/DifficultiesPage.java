package dev.apexbot.gui;

import dev.apexbot.network.DifficultyPackets.Ask;
import dev.apexbot.network.DifficultyPackets.Chosen;
import dev.apexbot.network.Whose;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** How well bots fight: all of them, those of a team, or a single one. What a difficulty means is in the {@link ConfigPart}. The server only hears of a change once it is applied. */
final class DifficultiesPage extends Page {
	private static final int PANEL_WIDTH = 260;
	/** Of the lines of text on it. */
	private static final int TEXT_WIDTH = 236;
	private static final int BAR_WIDTH = 176;
	private static final int BAR_HEIGHT = 24;
	private static final int WHEEL_WIDTH = 160;
	private static final int WHEEL_HEIGHT = 106;
	private static final int WHEEL_STEP = 23;
	/** From the top of the wheel. */
	private static final int TEXT_TOP = 109;
	/** Of the wheel and two lines of text. */
	private static final int CONTENT_HEIGHT = TEXT_TOP + 22;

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
	private final Shape panel = new Shape(Style::panel);
	/** The new difficulty for whom. */
	private final Map<Whose, String> edits = new LinkedHashMap<>();
	private final MenuButton applyButton = this.applyButton();
	/** What the server says. Null until it has answered. */
	private @Nullable Chosen known;
	private ScreenRectangle area = ScreenRectangle.empty();

	DifficultiesPage(final MainScreen screen) {
		super("Difficulties", Items.BLAZE_POWDER);
		this.wheel.setBoxSize(120, 22);
		this.bar = new WhoseBar(screen, this::chosen, this::opened);
		this.bar.addTo(this.layout, () -> {
			this.layout.addChild(this.panel);
			this.layout.addChild(this.wheel);
			this.layout.addChild(this.message);
			this.layout.addChild(this.applyButton);
		});
		GuiParts.setVisible(this.wheel, false);
	}

	private void choose(final int level) {
		if (this.known == null) {
			return;
		}

		String id = LEVELS.get(level).id;
		if (this.known.difficulty().filter(id::equals).isPresent()) {
			this.edits.remove(this.bar.whose());
		} else {
			this.edits.put(this.bar.whose(), id);
		}

		this.display();
	}

	private void chosen() {
		// Until the answer comes, it still shows the difficulty of somebody else
		this.known = null;
		this.refresh();
	}

	/** Asks the server, which calls {@link #show}. */
	void refresh() {
		this.bar.forgetQuestions();
		this.ask(this.bar.whose(), Optional.empty());
	}

	private void ask(final Whose whose, final Optional<String> level) {
		if (MainMenu.ask(new Ask(whose, level))) {
			this.bar.asked();
		} else {
			this.tell(SettingText.warning("Difficulties are kept on the server, and this one does not have the same version of ApexBot."));
		}
	}

	void show(final Chosen chosen) {
		if (this.bar.show(chosen.choices(), chosen.problem().isPresent())) {
			this.known = chosen;
			// Some may be gone
			this.edits.keySet().removeIf(whose -> !this.bar.has(whose));
			this.display();
		}
	}

	/** What the server says, unless it was changed since. */
	private void display() {
		if (this.known != null) {
			String edited = this.edits.get(this.bar.whose());
			String mixture = edited == null ? this.known.mixture() : "";
			GuiParts.setVisible(this.wheel, this.known.isAllowed());
			int level = LEVELS.stream().map(Level::id).toList().indexOf(edited == null ? this.known.difficulty().orElse("") : edited);
			if (level == ScrollWheel.NONE) {
				this.wheel.showNone(mixture.isEmpty() ? "Not chosen" : "Mixed");
			} else {
				this.wheel.show(level);
			}

			String text = !mixture.isEmpty() ? "Now mixed: " + mixture : level == ScrollWheel.NONE ? "This team has no difficulty yet. Bots that join keep their own." : LEVELS.get(level).explanation;
			this.tell(this.known.problem().filter(problem -> edited == null).<Component>map(SettingText::warning).orElse(Component.literal(text).withColor(Style.PALE)));
		}

		this.updateApplyButton(this.applyButton);
	}

	@Override
	public List<String> edits() {
		return this.edits.entrySet().stream().map(entry -> WhoseBar.name(entry.getKey()) + ": " + SettingText.name(entry.getValue())).toList();
	}

	@Override
	public void applyEdits() {
		this.edits.forEach((whose, level) -> this.ask(whose, Optional.of(level)));
		this.edits.clear();
		this.updateApplyButton(this.applyButton);
		// Until the last answer comes, it is not known what a click would change. The ones above may be about others
		this.known = null;
		this.ask(this.bar.whose(), Optional.empty());
	}

	@Override
	public void discardEdits() {
		this.edits.clear();
		this.display();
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
		this.bar.place(middle - BAR_WIDTH / 2, newArea.top(), BAR_WIDTH);
		this.panel.place(middle - PANEL_WIDTH / 2, newArea.top() + BAR_HEIGHT, PANEL_WIDTH, newArea.height() - BAR_HEIGHT);
		this.wheel.setPosition(middle - WHEEL_WIDTH / 2, this.panel.getY() + 1 + Math.max((this.panel.getHeight() - 1 - CONTENT_HEIGHT) / 2, 0));
		this.placeMessage();
		placeApplyButton(this.applyButton, newArea);
	}

	private void placeMessage() {
		this.message.setMaxWidth(TEXT_WIDTH);
		this.message.setPosition(this.area.left() + (this.area.width() - this.message.getWidth()) / 2, this.wheel.getY() + TEXT_TOP);
	}
}
