package dev.apexbot.gui;

import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Several values in a row, with the chosen one in a box in the middle and the others fading away. The mouse wheel turns it by one value at a time.
 * A click on another value or the arrow keys do the same.
 */
final class ScrollWheel extends DrawnButton {
	/** Instead of a value, if there is no single one. */
	static final int NONE = -1;
	private static final int WHITE = -1;
	/** How much of the color is lost with each step away from the middle. */
	private static final double FADING = 0.42;
	private static final double SHRINKING = 0.5;
	private static final int BOX_COLOR = 0xA0FFFFFF;

	private final String name;
	private final List<String> values;
	private String textForNone = "";
	private final boolean isVertical;
	private final int step;
	private final float scale;
	private final IntConsumer choosing;
	private int chosen = NONE;
	private boolean isShown;
	private int boxWidth;
	private int boxHeight;
	private float smallestScale = 1.0F;
	private final Glide position = new Glide();
	/** Touchpads turn it by less than one value at once. */
	private double turned;

	/**
	 * @param step how far it is from one value to the next
	 * @param scale of the text in the middle
	 * @param choosing gets the number of the value when the player has chosen another one
	 */
	ScrollWheel(
		final String name, final List<String> values, final boolean isVertical, final int width, final int height, final int step, final float scale, final IntConsumer choosing
	) {
		super(width, height, Component.literal(name));
		this.name = name;
		this.values = values;
		this.isVertical = isVertical;
		this.step = step;
		this.scale = scale;
		this.choosing = choosing;
	}

	/** Of the box around the chosen value. */
	void setBoxSize(final int width, final int height) {
		this.boxWidth = width;
		this.boxHeight = height;
	}

	/** Of the text beside the middle. */
	void setSmallestScale(final float smallestScale) {
		this.smallestScale = smallestScale;
	}

	/** @param value its number, or {@link #NONE} */
	void show(final int value) {
		if (!this.isShown) {
			this.position.jump(value);
		} else if (value != this.chosen) {
			this.position.go(value);
		}

		this.isShown = true;
		this.chosen = value;
		this.setMessage(Component.literal(this.name + ": " + this.text(value)));
	}

	/** @param text why there is no single one, such as "Mixed" */
	void showNone(final String text) {
		this.textForNone = text;
		this.show(NONE);
	}

	private String text(final int value) {
		return value == NONE ? this.textForNone : this.values.get(value);
	}

	/** @return whether this was another value */
	private boolean choose(final int value) {
		int possible = Math.clamp(value, 0, this.values.size() - 1);
		if (possible == this.chosen) {
			return false;
		}

		this.show(possible);
		this.choosing.accept(possible);
		return true;
	}

	/** @param amount as Minecraft says it, so more than 0 is up */
	void turn(final double amount) {
		this.turned += amount;
		int steps = (int)this.turned;
		this.turned -= steps;
		if (steps != 0) {
			this.choose(this.chosen - steps);
		}
	}

	/** @return whether the key has turned it */
	boolean turn(final KeyEvent event) {
		boolean isBack = this.isVertical ? event.isUp() : event.isLeft();
		boolean isOn = this.isVertical ? event.isDown() : event.isRight();
		return (isBack || isOn) && this.choose(this.chosen + (isOn ? 1 : -1));
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		this.turn(scrollY);
		return true;
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		return this.turn(event) || super.keyPressed(event);
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		if (input instanceof MouseButtonEvent click) {
			double fromMiddle = this.isVertical ? click.y() - this.getY() - this.getHeight() / 2.0 : click.x() - this.getX() - this.getWidth() / 2.0;
			this.choose(this.chosen + (int)Math.round(fromMiddle / this.step));
		} else {
			this.choose((this.chosen + 1) % this.values.size());
		}
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		if (this.isLit() && !this.isHovered()) {
			// Says where one is with the keyboard
			graphics.outline(this.getX(), this.getY(), this.getWidth(), this.getHeight(), WHITE);
		}
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		double now = this.position.now();
		graphics.enableScissor(this.getX(), this.getY(), this.getRight(), this.getBottom());
		for (int value = now < 0.0 ? NONE : 0; value < this.values.size(); value++) {
			double away = value - now;
			double strength = 1.0 - Math.abs(away) * FADING;
			if (strength > 0.1) {
				float size = (float)Math.max(this.scale - Math.abs(away) * SHRINKING, this.smallestScale);
				float x = this.getX() + this.getWidth() / 2.0F + (this.isVertical ? 0.0F : (float)(away * this.step));
				float y = this.getY() + this.getHeight() / 2.0F + (this.isVertical ? (float)(away * this.step) : 0.0F);
				graphics.pose().pushMatrix();
				graphics.pose().translate(x, y);
				graphics.pose().scale(size, size);
				graphics.centeredText(Minecraft.getInstance().font, this.text(value), 0, -4, (int)(strength * 255.0) << 24 | 0xFFFFFF);
				graphics.pose().popMatrix();
			}
		}

		graphics.disableScissor();
		graphics.outline(this.getX() + (this.getWidth() - this.boxWidth) / 2, this.getY() + (this.getHeight() - this.boxHeight) / 2, this.boxWidth, this.boxHeight, BOX_COLOR);
	}
}
