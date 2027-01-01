package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** The parts of a category, below each other at the side. One of them is open. */
final class SideList {
	static final int WIDTH = 110;
	private static final int LINE_HEIGHT = 19;
	/** From one line to the next. */
	static final int STEP = LINE_HEIGHT + 1;
	private static final int MARK_WIDTH = 2;
	private static final int TEXT_LEFT = 7;
	private static final int TEXT_TOP = 6;
	/** Barely to be seen. */
	private static final int CLOSED_COLOR = 0x08FFFFFF;

	private final List<Line> lines;
	private final Consumer<String> opening;
	private Line open;
	private int top;
	/** How far down the golden mark is. */
	private final Glide mark = new Glide();

	/** @param opening gets the name of the one that somebody has clicked. It is open already */
	SideList(final List<String> names, final Consumer<String> opening) {
		this.lines = names.stream().map(Line::new).toList();
		this.opening = opening;
		this.open = this.lines.getFirst();
	}

	void addTo(final LinearLayout layout) {
		this.lines.forEach(layout::addChild);
	}

	String open() {
		return this.open.name;
	}

	/** Leaves out the others. The first one opens if the open one is gone. */
	void show(final List<String> names) {
		this.lines.forEach(line -> line.show(names.contains(line.name)));
		if (!this.open.isThere) {
			this.lines.stream().filter(line -> line.isThere).findFirst().ifPresent(line -> this.open = line);
		}

		this.arrange();
	}

	/** Not while something else covers it, or it would get the clicks. */
	void setUsable(final boolean isUsable) {
		this.lines.forEach(line -> line.active = isUsable);
	}

	void place(final int x, final int y) {
		this.top = y;
		this.lines.forEach(line -> line.setX(x));
		this.arrange();
	}

	private void arrange() {
		int y = this.top;
		for (Line line : this.lines) {
			if (line.isThere) {
				line.setY(y);
				y += STEP;
			}
		}

		this.mark.jump(this.open.getY());
	}

	/** Opens one without telling anybody. */
	void goTo(final String name) {
		this.open = this.line(name);
		this.mark.go(this.open.getY());
	}

	/** What is written there instead of the name, such as how many there are. */
	void label(final String name, final String text) {
		this.line(name).setMessage(Component.literal(text));
	}

	private Line line(final String name) {
		return this.lines.stream().filter(line -> line.name.equals(name)).findFirst().orElseThrow();
	}

	private void open(final Line line) {
		if (line != this.open) {
			this.open = line;
			this.mark.go(line.getY());
			this.opening.accept(this.open());
		}
	}

	private final class Line extends DrawnButton {
		private final String name;
		private boolean isThere = true;

		private Line(final String name) {
			super(WIDTH, LINE_HEIGHT, Component.literal(name));
			this.name = name;
		}

		private void show(final boolean isThereNow) {
			this.isThere = isThereNow;
			GuiParts.setVisible(this, isThereNow);
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			SideList.this.open(this);
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.choice(graphics, this.getX(), this.getY(), WIDTH, LINE_HEIGHT, SideList.this.open == this, this.isLit(), CLOSED_COLOR);
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			boolean isOpen = SideList.this.open == this;
			graphics.text(Minecraft.getInstance().font, this.getMessage(), this.getX() + TEXT_LEFT, this.getY() + TEXT_TOP, isOpen ? Style.GOLD : Style.WHITE);
			if (isOpen) {
				Style.mark(graphics, this.getX(), (int)Math.round(SideList.this.mark.now()), MARK_WIDTH, LINE_HEIGHT);
			}
		}
	}
}
