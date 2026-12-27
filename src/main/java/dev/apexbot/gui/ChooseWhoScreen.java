package dev.apexbot.gui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Chooses players and bots, and maybe teams: tick them, or type what commands take. Both end up in the text box. */
final class ChooseWhoScreen extends MenuScreen {
	static final String EVERYONE = "@a";
	private static final int HEADER_HEIGHT = 52;
	private static final int CELL_WIDTH = 130;
	private static final int CELL_HEIGHT = 18;
	private static final int MAX_COLUMNS = 3;
	private static final int MAX_TEXT_LENGTH = 4000;

	private final String doneText;
	private final String doneTooltip;
	private final Supplier<Map<String, String>> choices;
	private final Consumer<String> done;
	private final WidgetGrid grid = new WidgetGrid(CELL_WIDTH, CELL_HEIGHT, MAX_COLUMNS);
	private @Nullable EditBox targets;
	private @Nullable Button doneButton;
	/** While the text comes from a tick, the boxes are already right. */
	private boolean isTicking;

	/**
	 * @param doneText on the button
	 * @param choices what to tick: the words for commands, and how they are shown
	 * @param done gets the words, with spaces in between
	 */
	ChooseWhoScreen(
		final MenuScreen lastScreen, final String title, final String doneText, final String doneTooltip, final Supplier<Map<String, String>> choices, final Consumer<String> done
	) {
		super(lastScreen.page, lastScreen, title);
		this.doneText = doneText;
		this.doneTooltip = doneTooltip;
		this.choices = choices;
		this.done = done;
	}

	/** Everyone at once, then each of those who are here now. */
	static Map<String, String> players(final Predicate<PlayerInfo> filter) {
		Map<String, String> result = new LinkedHashMap<>();
		result.put(EVERYONE, "Everyone");
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (connection != null) {
			connection.getOnlinePlayers().stream().filter(filter).map(player -> player.getProfile().name()).distinct().sorted(String.CASE_INSENSITIVE_ORDER).forEach(name -> result.put(name, name));
		}

		return result;
	}

	@Override
	void fill() {
		this.layout.setHeaderHeight(HEADER_HEIGHT);
		LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(6));
		header.defaultCellSetting().alignHorizontallyCenter();
		header.addChild(new StringWidget(this.title, this.font));
		this.targets = header.addChild(new EditBox(this.font, BUTTON_WIDTH, 20, Component.literal("Targets")));
		this.targets.setMaxLength(MAX_TEXT_LENGTH);
		this.targets.setHint(Component.literal("Tick below, or type...").withStyle(EditBox.SEARCH_HINT_STYLE));
		this.targets.setTooltip(Tooltip.create(Component.literal(
			"Names or selectors, with spaces between them.\n\nSteve Alex: those two\n@a: everyone\n@p: the nearest player\n@a !Steve: everyone but Steve"
		)));
		this.targets.setResponder(text -> this.changed());
		this.layout.addToContents(this.grid);
		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.doneButton = footer.addChild(Button.builder(Component.literal(this.doneText), button -> this.done.accept(String.join(" ", this.words())))
			.tooltip(Tooltip.create(Component.literal(this.doneTooltip))).width(BUTTON_WIDTH / 2).build());
		footer.addChild(this.backButton(CommonComponents.GUI_BACK));
		this.changed();
	}

	private List<String> words() {
		return this.targets == null ? List.of() : Stream.of(this.targets.getValue().split(" ")).filter(word -> !word.isEmpty()).toList();
	}

	private void changed() {
		if (this.doneButton != null) {
			this.doneButton.active = !this.words().isEmpty();
		}

		if (!this.isTicking) {
			List<Checkbox> boxes = new ArrayList<>();
			this.choices.get().forEach((word, text) -> boxes.add(this.tickBox(text, CELL_WIDTH, this.words().contains(word), isTicked -> this.tick(word, isTicked))));
			this.grid.show(boxes, CommonComponents.EMPTY);
		}
	}

	private void tick(final String target, final boolean isTicked) {
		List<String> words = new ArrayList<>(this.words());
		words.removeIf(target::equals);
		if (isTicked) {
			words.add(target);
		}

		if (this.targets != null) {
			this.isTicking = true;
			this.targets.setValue(String.join(" ", words));
			this.isTicking = false;
		}
	}

	@Override
	protected void repositionElements() {
		this.grid.place(this.width, this.layout.getContentHeight(), HEADER_HEIGHT);
		super.repositionElements();
	}
}
