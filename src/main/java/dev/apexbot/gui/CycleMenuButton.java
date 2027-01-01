package dev.apexbot.gui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/** A button that goes on to the next of several values with every click. With Shift it goes back, and the mouse wheel turns it too. */
final class CycleMenuButton extends MenuButton {
	private final String name;
	private final Function<String, String> text;
	private final Consumer<String> choosing;
	private List<String> values;
	private String chosen;

	/** @param text how a value is shown */
	CycleMenuButton(final String name, final int width, final String first, final Function<String, String> text, final Consumer<String> choosing) {
		super("", width, () -> {
		});
		this.name = name;
		this.text = text;
		this.choosing = choosing;
		this.values = List.of(first);
		this.chosen = first;
		this.show();
	}

	void setValues(final List<String> newValues) {
		this.values = newValues;
	}

	private void show() {
		this.setMessage(Component.literal(this.name + ": " + this.text.apply(this.chosen)));
	}

	private void go(final int steps) {
		this.chosen = this.values.get(Math.floorMod(this.values.indexOf(this.chosen) + steps, this.values.size()));
		this.show();
		this.choosing.accept(this.chosen);
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.go(input.hasShiftDown() ? -1 : 1);
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		if (!this.active || scrollY == 0.0) {
			return false;
		}

		this.go(scrollY > 0.0 ? -1 : 1);
		return true;
	}
}
