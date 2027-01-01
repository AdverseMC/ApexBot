package dev.apexbot.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** A box that turns something on or off: an icon, a name, what it is about, and a toggle. */
final class ToggleBox extends DrawnButton {
	/** From the right side. */
	private static final int TOGGLE_LEFT = 33;

	private final ItemStack icon;
	private final String name;
	private final String text;
	private final Runnable switching;
	/** 0 is on the left, off, and 1 on the right. */
	private final Glide knob = new Glide();
	private boolean isOn;
	private boolean isShown;

	/** @param switching after a click. It has to call {@link #show} */
	ToggleBox(final Item icon, final String name, final String text, final String explanation, final Runnable switching) {
		super(0, BoxRow.HEIGHT, Component.literal(name));
		this.icon = MenuItems.of(icon);
		this.name = name;
		this.text = text;
		this.switching = switching;
		this.setTooltip(Tooltip.create(Component.literal(explanation)));
	}

	void show(final boolean isOnNow) {
		if (!this.isShown) {
			this.knob.jump(isOnNow ? 1.0 : 0.0);
		} else if (isOnNow != this.isOn) {
			this.knob.go(isOnNow ? 1.0 : 0.0);
		}

		this.isShown = true;
		this.isOn = isOnNow;
		this.setMessage(Component.literal(this.name + ": " + (isOnNow ? "On" : "Off")));
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		this.switching.run();
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(), this.isLit(), false);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		Style.entry(graphics, this.getX(), this.getY(), this.getWidth() - TOGGLE_LEFT, this.icon, this.name, this.text, !this.isOn || !this.active);
		Style.toggle(graphics, this.getRight() - TOGGLE_LEFT, this.getY() + 6, this.isOn, this.knob.now());
	}
}
