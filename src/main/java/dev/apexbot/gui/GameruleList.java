package dev.apexbot.gui;

import dev.apexbot.config.Gamerule;
import dev.apexbot.network.GamerulePackets.Action;
import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** The rules on the {@link GamerulesPage}, under their headings, each with a button to change it and one to reset it. */
final class GameruleList extends DrawnList {
	private static final int ROW_HEIGHT = 24;
	private static final int MAX_ROW_WIDTH = 400;
	private static final int MARGIN = 30;
	private static final int VALUE_WIDTH = 130;
	private static final int RESET_WIDTH = 40;
	private static final int GAP = 4;
	private static final int MAX_TOOLTIP_WIDTH = 230;
	private static final int MIN_TOOLTIP_WIDTH = 120;
	private static final int WHITE = -1;

	private final Font font = Minecraft.getInstance().font;
	private final Asker asker;
	private List<RuleState> rules = List.of();
	private Optional<Component> message = Optional.empty();

	/** Sends a request about one rule. */
	interface Asker {
		void ask(Action action, Gamerule rule, Optional<Boolean> value);
	}

	GameruleList(final Asker asker) {
		super(Minecraft.getInstance(), 0, 0, 0, ROW_HEIGHT);
		this.asker = asker;
	}

	/** Stays where it is scrolled to, as far as that is still possible. */
	void show(final List<RuleState> newRules, final Optional<Component> newMessage) {
		boolean hasSameRows = this.message.isEmpty() && newMessage.isEmpty() && newRules.stream().map(RuleState::rule).toList().equals(this.rules.stream().map(RuleState::rule).toList());
		this.rules = newRules;
		this.message = newMessage;
		if (hasSameRows) {
			// Keeps the button the player is on
			this.ruleRows().forEach(row -> row.show(newRules.stream().filter(entry -> entry.rule().equals(row.rule.id())).findFirst().orElseThrow()));
		} else {
			this.arrange();
		}
	}

	void place(final int width, final int height, final int y) {
		this.updateSizeAndPosition(width, height, y);
		this.arrange();
	}

	private void arrange() {
		double scroll = this.scrollAmount();
		this.setFocused(null);
		this.clearEntries();
		this.message.ifPresent(text -> this.addEntry(new TextRow(this.font, text, this.getRowWidth(), 4)));
		String group = "";
		for (RuleState entry : this.rules) {
			Gamerule rule = Gamerule.byId(entry.rule());
			// A server with a newer version may have more
			if (rule != null) {
				if (!rule.group().equals(group)) {
					group = rule.group();
					this.addEntry(new TextRow(this.font, Component.literal(group), this.getRowWidth(), 8));
				}

				this.addEntry(new RuleRow(rule, entry));
			}
		}

		this.setScrollAmount(scroll);
	}

	private Stream<RuleRow> ruleRows() {
		return this.children().stream().filter(RuleRow.class::isInstance).map(RuleRow.class::cast);
	}

	@Override
	public int getRowWidth() {
		return Math.min(this.width - MARGIN, MAX_ROW_WIDTH);
	}

	private int buttonsLeft() {
		return this.getRowRight() - 2 - RESET_WIDTH - GAP - VALUE_WIDTH;
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		if (this.getHovered() instanceof RuleRow row) {
			graphics.setTooltipForNextFrame(
				this.font, row.tooltip, (screenWidth, screenHeight, x, y, width, height) -> SettingList.besideButtons(this, this.buttonsLeft(), row.getY(), screenHeight, width, height), mouseX, mouseY, true
			);
		}
	}

	private static Component text(final Optional<Boolean> value) {
		return value.<Component>map(on -> on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF).orElse(Component.literal("Auto"));
	}

	private static @Nullable Boolean next(final Gamerule rule, final Optional<Boolean> value) {
		if (value.isEmpty()) {
			return true;
		}

		return value.get() ? Boolean.FALSE : rule.canBeAutomatic() ? null : Boolean.TRUE;
	}

	private final class RuleRow extends Row {
		private final Gamerule rule;
		private final Button valueButton;
		private final Button resetButton;
		private RuleState entry;
		private List<FormattedCharSequence> tooltip = List.of();

		private RuleRow(final Gamerule rule, final RuleState entry) {
			this.rule = rule;
			this.entry = entry;
			this.valueButton = Button.builder(CommonComponents.EMPTY, button -> this.change()).width(VALUE_WIDTH).build();
			this.resetButton = Button.builder(Component.translatable("controls.reset"), button -> GameruleList.this.asker.ask(Action.RESET, rule, Optional.empty())).width(RESET_WIDTH).build();
			this.show(entry);
		}

		private void change() {
			Optional<Boolean> value = Optional.ofNullable(next(this.rule, this.entry.value()));
			// At once, so that a second click goes on from there. The server's answer has the last word
			this.show(new RuleState(this.entry.rule(), value, true, "", this.entry.exceptions()));
			GameruleList.this.asker.ask(Action.SET, this.rule, value);
		}

		private void show(final RuleState newEntry) {
			this.entry = newEntry;
			Component value = text(newEntry.value());
			this.valueButton.setMessage(newEntry.origin().isEmpty() ? value : value.copy().append(" (" + newEntry.origin() + ")"));
			this.resetButton.active = newEntry.isOwn();
			int width = Math.clamp(GameruleList.this.buttonsLeft() - 20, MIN_TOOLTIP_WIDTH, MAX_TOOLTIP_WIDTH);
			this.tooltip = this.explain().stream().flatMap(line -> line.getString().isEmpty() ? Stream.of(FormattedCharSequence.EMPTY) : GameruleList.this.font.split(line, width).stream()).toList();
		}

		private List<Component> explain() {
			List<Component> lines = new ArrayList<>();
			lines.add(Component.literal(this.rule.explanation()).withStyle(ChatFormatting.GRAY));
			lines.add(Component.literal("Off: " + this.rule.whenOff()).withStyle(ChatFormatting.GRAY));
			lines.add(Component.empty());
			lines.add(Component.literal("Default: ").append(text(Optional.ofNullable(this.rule.defaultValue()))));
			lines.add(Component.literal("In commands: " + this.rule.id()));
			if (!this.entry.exceptions().isEmpty()) {
				lines.add(Component.literal("Set separately, not changed here: " + String.join(", ", this.entry.exceptions())));
			}

			return lines;
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> widgets) {
			int top = this.getContentY();
			graphics.text(GameruleList.this.font, this.rule.label(), this.getContentX(), top + 6, WHITE);
			this.valueButton.setPosition(GameruleList.this.buttonsLeft(), top);
			this.resetButton.setPosition(this.valueButton.getRight() + GAP, top);
			widgets.accept(this.valueButton);
			widgets.accept(this.resetButton);
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return List.of(this.valueButton, this.resetButton);
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return List.of(this.valueButton, this.resetButton);
		}
	}
}
