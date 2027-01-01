package dev.apexbot.gui;

import dev.apexbot.teach.Act;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;
import org.jspecify.annotations.Nullable;

/** Everything that somebody pressed in a move, from left to right. A click or a drag goes to that moment. */
final class Timeline extends DrawnWidget {
	private static final int CLICKS_HEIGHT = 18;
	private static final int ROW_HEIGHT = 9;
	private static final int LABEL_WIDTH = 50;
	/** So that icons at both ends are inside. */
	private static final int MARGIN = 8;
	private static final int BAR = 0xFF6A5592;
	private static final int SECOND = 0xFF40355A;
	/** With more seconds, there is only a line for every fifth. */
	private static final int MANY_TICKS = 12 * 20;
	private static final Map<String, Predicate<Input>> KEYS = new LinkedHashMap<>();

	static {
		KEYS.put("Forward", Input::forward);
		KEYS.put("Back", Input::backward);
		KEYS.put("Left", Input::left);
		KEYS.put("Right", Input::right);
		KEYS.put("Jump", Input::jump);
		KEYS.put("Sprint", Input::sprint);
		KEYS.put("Sneak", Input::shift);
	}

	private final Replay replay;
	private final List<Act> clicks;
	private final List<Row> rows = new ArrayList<>();
	private final DoubleConsumer seeking;
	private double time;
	private boolean isHeld;
	private @Nullable Act pointed;

	/** One key. */
	private record Row(String name, List<Press> presses) {
	}

	/** From the start of one tick to the start of another. */
	private record Press(int from, int until) {
	}

	/** @param seeking gets the time that was clicked on */
	Timeline(final Replay replay, final DoubleConsumer seeking) {
		super(0, 0, Component.literal("Timeline"));
		this.active = true;
		this.replay = replay;
		this.seeking = seeking;
		this.clicks = replay.recording.acts().stream().filter(act -> act.kind() != Act.Kind.HOLD).toList();
		KEYS.forEach((name, isPressed) -> {
			List<Press> presses = this.presses(isPressed);
			// Keys that are never pressed would only take room
			if (!presses.isEmpty()) {
				this.rows.add(new Row(name, presses));
			}
		});
	}

	private List<Press> presses(final Predicate<Input> isPressed) {
		List<Press> result = new ArrayList<>();
		int from = -1;
		for (int i = 0; i <= this.replay.length(); i++) {
			boolean isDown = i < this.replay.length() && isPressed.test(this.replay.recording.frames().get(i).keys());
			if (isDown && from < 0) {
				from = i;
			} else if (!isDown && from >= 0) {
				result.add(new Press(from, i));
				from = -1;
			}
		}

		return result;
	}

	int neededHeight() {
		return CLICKS_HEIGHT + this.rows.size() * ROW_HEIGHT + 4;
	}

	void show(final double timeNow) {
		this.time = Math.min(timeNow, this.replay.length());
	}

	/** Whether somebody is dragging it. */
	boolean isHeld() {
		return this.isHeld;
	}

	private int left() {
		return this.getX() + LABEL_WIDTH + MARGIN;
	}

	private int length() {
		return this.width - LABEL_WIDTH - 2 * MARGIN;
	}

	private int at(final double tick) {
		return this.left() + (int)Math.round(tick / this.replay.length() * this.length());
	}

	// ---- The mouse ----

	private void seek(final double x) {
		this.seeking.accept(Math.clamp((x - this.left()) / this.length(), 0.0, 1.0) * this.replay.length());
	}

	@Override
	public void onClick(final MouseButtonEvent event, final boolean isDouble) {
		this.isHeld = true;
		Act act = this.clickAt(event.x(), event.y());
		if (act == null) {
			this.seek(event.x());
		} else {
			this.seeking.accept(act.tick());
		}
	}

	@Override
	protected void onDrag(final MouseButtonEvent event, final double x, final double y) {
		this.seek(event.x());
	}

	@Override
	public void onRelease(final MouseButtonEvent event) {
		this.isHeld = false;
	}

	@Override
	public void playDownSound(final SoundManager sounds) {
		// It is no button
	}

	private @Nullable Act clickAt(final double x, final double y) {
		Act result = null;
		for (Act act : this.clicks) {
			// The last one is on top
			if (y >= this.getY() && y < this.getY() + CLICKS_HEIGHT && Math.abs(x - this.at(act.tick())) <= ActText.ICON_SIZE / 2.0) {
				result = act;
			}
		}

		return result;
	}

	// ---- Drawing ----

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		Font font = Minecraft.getInstance().font;
		Style.panel(graphics, this.getX(), this.getY(), this.width, this.height);
		int top = this.getY() + 2;
		int bottom = this.getBottom() - 2;
		graphics.fill(this.getX() + LABEL_WIDTH, top, this.getX() + LABEL_WIDTH + 1, bottom, SECOND);
		int step = this.replay.length() > MANY_TICKS ? 100 : 20;
		for (int tick = step; tick <= this.replay.length(); tick += step) {
			graphics.fill(this.at(tick), top, this.at(tick) + 1, bottom, SECOND);
		}

		graphics.text(font, "Clicks", this.getX() + 5, this.getY() + 6, Style.LILAC);
		int y = this.getY() + CLICKS_HEIGHT + 1;
		for (Row row : this.rows) {
			boolean isDown = row.presses.stream().anyMatch(this::isNow);
			graphics.text(font, row.name, this.getX() + 5, y, isDown ? Style.GOLD : Style.LILAC);
			for (Press press : row.presses) {
				int from = this.at(press.from);
				int until = Math.max(this.at(press.until), from + 3);
				graphics.fill(from, y + 1, until, y + 7, Style.BLACK);
				graphics.fill(from + 1, y + 2, until - 1, y + 6, this.isNow(press) ? Style.GOLD : BAR);
			}

			y += ROW_HEIGHT;
		}

		Act now = this.replay.actAt(this.time);
		this.clicks.forEach(act -> this.drawClick(graphics, act, act == now));
		if (now != null) {
			this.drawClick(graphics, now, true);
		}

		int mark = this.at(this.time);
		graphics.nextStratum();
		graphics.fill(mark, this.getY() - 2, mark + 1, this.getBottom(), Style.GOLD);
		graphics.fill(mark - 2, this.getY() - 3, mark + 3, this.getY(), Style.GOLD);
		this.explain(this.isMouseOver(mouseX, mouseY) ? this.clickAt(mouseX, mouseY) : null);
	}

	private boolean isNow(final Press press) {
		return this.time >= press.from && this.time < press.until;
	}

	private void drawClick(final GuiGraphicsExtractor graphics, final Act act, final boolean isGolden) {
		ActText.drawIcon(graphics, act, this.at(act.tick()) - ActText.ICON_SIZE / 2, this.getY() + 3, isGolden);
	}

	private void explain(final @Nullable Act act) {
		if (act != this.pointed) {
			this.pointed = act;
			this.setTooltip(act == null ? null : Tooltip.create(Component.literal(String.format(Locale.ROOT, "%.1f s: %s", act.tick() / 20.0, ActText.describe(act, this.replay.recording.frames())))));
		}
	}
}
