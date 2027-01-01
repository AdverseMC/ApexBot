package dev.apexbot.gui;

import dev.apexbot.config.Toggle;
import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/** The rules on the {@link GamerulesPage} and the {@link ApprenticePart}, one below the other. If a group is open, only those of that group. */
final class GameruleList extends DrawnList {
	private static final int ROW_GAP = 3;
	/** At the right, for the scrollbar. */
	private static final int MARGIN = 8;
	/** Minecraft leaves this free around what is in a row. */
	private static final int ROW_PADDING = 2;
	private static final int LINE_HEIGHT = 10;
	/** For this long after scrolling the page, it goes on, even if a wheel is under the mouse now. */
	private static final long SCROLLING_MILLIS = 350L;

	private final Function<String, ? extends @Nullable Toggle> byId;
	private final BiConsumer<String, Optional<Boolean>> changing;
	private List<RuleBox> boxes = List.of();
	private Optional<Component> message = Optional.empty();
	/** Null if all rules are shown. */
	private @Nullable String group;
	/** The rows of the group before, while they slide out of the way. */
	private List<Row> oldRows = List.of();
	/** 0 if the rows are in their place, and 1 or -1 if they are just out of sight. */
	private final Glide distance = new Glide();
	private long lastScroll;
	private final RowTooltip tooltip = new RowTooltip();

	/**
	 * @param byId finds a rule by its name, or null
	 * @param changing gets the name of a rule and its new value after every click
	 */
	GameruleList(final Function<String, ? extends @Nullable Toggle> byId, final BiConsumer<String, Optional<Boolean>> changing) {
		super(Minecraft.getInstance(), 0, 0, 0, RuleBox.HEIGHT + ROW_GAP);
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

	void place(final ScreenRectangle area) {
		this.updateSizeAndPosition(area.width(), area.height(), area.left(), area.top());
		this.arrange();
	}

	/** Those that have rules now, from top to bottom. */
	List<String> groups() {
		return this.boxes.stream().map(box -> box.rule.group()).distinct().toList();
	}

	/** Slides in the same direction as the group is from the one before. */
	void open(final String newGroup) {
		if (newGroup.equals(this.group)) {
			return;
		}

		List<String> all = this.groups();
		boolean isBelow = all.indexOf(newGroup) > all.indexOf(this.group);
		this.oldRows = List.copyOf(this.children());
		this.group = newGroup;
		this.arrange();
		this.setScrollAmount(0.0);
		this.distance.start(isBelow ? 1.0 : -1.0, 0.0);
	}

	@Override
	void drawRows(final GuiGraphicsExtractor graphics, final Runnable rows, final Consumer<Row> drawing) {
		double now = this.distance.now();
		if (now == 0.0) {
			this.oldRows = List.of();
		}

		graphics.pose().pushMatrix();
		graphics.pose().translate(0.0F, (float)(now * this.height));
		rows.run();
		graphics.pose().translate(0.0F, (float)(-Math.signum(now) * this.height));
		this.oldRows.forEach(drawing);
		graphics.pose().popMatrix();
	}

	private void arrange() {
		double scroll = this.scrollAmount();
		this.setFocused(null);
		this.clearEntries();
		Font font = Minecraft.getInstance().font;
		// Before it is placed, there is no room for anything
		int width = Math.max(this.rowWidth(), 1);
		this.message.ifPresent(text -> this.addEntry(new TextRow(font, text, width, 0), font.split(text, width).size() * LINE_HEIGHT + 2 * ROW_PADDING + ROW_GAP));
		this.shownBoxes().forEach(box -> {
			box.setWidth(width);
			this.addEntry(new WidgetRow(List.of(box), width, 0));
		});
		this.setScrollAmount(scroll);
	}

	private List<RuleBox> shownBoxes() {
		return this.boxes.stream().filter(box -> this.group == null || box.rule.group().equals(this.group)).toList();
	}

	/** Without a scrollbar, there is more room. */
	private int rowWidth() {
		boolean fits = this.shownBoxes().size() * this.defaultEntryHeight + 2 * ROW_PADDING <= this.height;
		return fits ? this.width : this.width - MARGIN;
	}

	@Override
	public int getRowWidth() {
		return this.rowWidth() + 2 * ROW_PADDING;
	}

	@Override
	public int getRowLeft() {
		return this.getX() - ROW_PADDING;
	}

	@Override
	protected int scrollBarX() {
		return this.getRight() - this.scrollbarWidth() + 1;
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
		if (now - this.lastScroll > SCROLLING_MILLIS && box != null && box.turn(x, y, scrollY)) {
			return true;
		}

		this.lastScroll = now;
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	@Override
	void drawTooltip(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		RuleBox now = this.active ? this.selectedBox(mouseX, mouseY) : null;
		this.tooltip.draw(graphics, now, now == null ? ScreenRectangle.empty() : now.getRectangle(), () -> Minecraft.getInstance().font.split(now.explain(), RowTooltip.WIDTH), mouseX, mouseY);
	}
}
