package dev.apexbot.gui;

import dev.apexbot.config.Toggle;
import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.joml.Vector2i;
import org.jspecify.annotations.Nullable;

/** The rules on the {@link GamerulesPage} and the {@link ApprenticeScreen}, as boxes under their headings. */
final class GameruleList extends DrawnList {
	private static final int MAX_COLUMNS = 5;
	/** On both sides together, for the scrollbar. */
	private static final int MARGIN = 30;
	/** Minecraft leaves this free around what is in a row. */
	private static final int ROW_PADDING = 2;
	private static final int HEADING_HEIGHT = 18;
	private static final int MESSAGE_HEIGHT = 40;
	/** For this long after scrolling the page, it goes on, even if a wheel is under the mouse now. */
	private static final long SCROLLING_MILLIS = 350L;
	/** Explanations are big, so they wait until the mouse stays on a rule. */
	private static final long TOOLTIP_MILLIS = 500L;
	private static final int TOOLTIP_WIDTH = 240;
	private static final int TOOLTIP_GAP = 6;

	private final Function<String, ? extends @Nullable Toggle> byId;
	private final BiConsumer<String, Optional<Boolean>> changing;
	private List<RuleBox> boxes = List.of();
	private Optional<Component> message = Optional.empty();
	private long lastScroll;
	/** The one the mouse or the keyboard is on, and since when. */
	private @Nullable RuleBox current;
	private long currentSince;

	/**
	 * @param byId finds a rule by its name, or null
	 * @param changing gets the name of a rule and its new value after every click
	 */
	GameruleList(final Function<String, ? extends @Nullable Toggle> byId, final BiConsumer<String, Optional<Boolean>> changing) {
		super(Minecraft.getInstance(), 0, 0, 0, RuleBox.HEIGHT + WidgetRow.GAP);
		this.byId = byId;
		this.changing = changing;
	}

	/** Stays where it is scrolled to, as far as that is still possible. @param edited the names of those that are not applied yet */
	void show(final List<RuleState> rules, final Set<String> edited, final Optional<Component> newMessage) {
		// A server with a newer version may have more
		List<RuleState> known = rules.stream().filter(state -> this.byId.apply(state.rule()) != null).toList();
		boolean hasSameBoxes = this.message.isEmpty() && newMessage.isEmpty() && known.stream().map(RuleState::rule).toList().equals(this.boxes.stream().map(box -> box.rule.id()).toList());
		this.message = newMessage;
		if (hasSameBoxes) {
			// Keeps the one the player is on
			for (int i = 0; i < known.size(); i++) {
				this.boxes.get(i).show(known.get(i), edited.contains(known.get(i).rule()));
			}
		} else {
			this.boxes = known.stream().map(state -> {
				RuleBox box = new RuleBox(this.byId.apply(state.rule()), state, value -> this.changing.accept(state.rule(), value));
				box.show(state, edited.contains(state.rule()));
				return box;
			}).toList();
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
		this.message.ifPresent(text -> this.addEntry(new TextRow(Minecraft.getInstance().font, text, this.getRowWidth(), 4), MESSAGE_HEIGHT));
		Map<String, List<RuleBox>> groups = new LinkedHashMap<>();
		this.boxes.forEach(box -> groups.computeIfAbsent(box.rule.group(), group -> new ArrayList<>()).add(box));
		groups.forEach((group, members) -> {
			this.addEntry(new TextRow(Minecraft.getInstance().font, Component.literal(group), this.getRowWidth(), 4), HEADING_HEIGHT);
			for (int from = 0; from < members.size(); from += this.columns()) {
				this.addEntry(new WidgetRow(members.subList(from, Math.min(from + this.columns(), members.size())), RuleBox.WIDTH, true));
			}
		});
		this.setScrollAmount(scroll);
	}

	private int columns() {
		return Math.clamp((this.width - MARGIN + WidgetRow.GAP) / (RuleBox.WIDTH + WidgetRow.GAP), 1, MAX_COLUMNS);
	}

	@Override
	public int getRowWidth() {
		return this.columns() * (RuleBox.WIDTH + WidgetRow.GAP) - WidgetRow.GAP + 2 * ROW_PADDING;
	}

	/** Only in the row that is really there, because boxes out of view stay where they were last drawn. */
	private @Nullable RuleBox boxAt(final double x, final double y) {
		Row row = this.getEntryAtPosition(x, y);
		return row == null ? null : this.boxes.stream().filter(box -> row.children().contains(box) && box.isMouseOver(x, y)).findFirst().orElse(null);
	}

	/** The one to explain. */
	private @Nullable RuleBox selectedBox(final double mouseX, final double mouseY) {
		return Minecraft.getInstance().getLastInputType().isKeyboard() ? this.boxes.stream().filter(RuleBox::isFocused).findFirst().orElse(null) : this.boxAt(mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		long now = Util.getMillis();
		RuleBox box = this.boxAt(x, y);
		if (now - this.lastScroll > SCROLLING_MILLIS && box != null && box.turn(scrollY)) {
			return true;
		}

		this.lastScroll = now;
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		RuleBox now = this.active ? this.selectedBox(mouseX, mouseY) : null;
		if (now != this.current) {
			this.current = now;
			this.currentSince = Util.getMillis();
		} else if (now != null && Util.getMillis() - this.currentSince > TOOLTIP_MILLIS) {
			Font font = Minecraft.getInstance().font;
			graphics.setTooltipForNextFrame(font, font.split(now.explain(), TOOLTIP_WIDTH), (screenWidth, screenHeight, x, y, width, height) -> {
				// Below the box if there is room, so that the toggle can still be seen
				int below = now.getBottom() + TOOLTIP_GAP;
				int top = below + height + TOOLTIP_GAP <= screenHeight ? below : Math.max(now.getY() - height - TOOLTIP_GAP, TOOLTIP_GAP);
				int left = now.getX() + (now.getWidth() - width) / 2;
				return new Vector2i(Math.clamp(left, TOOLTIP_GAP, Math.max(screenWidth - width - TOOLTIP_GAP, TOOLTIP_GAP)), top);
			}, mouseX, mouseY, true);
		}
	}
}
