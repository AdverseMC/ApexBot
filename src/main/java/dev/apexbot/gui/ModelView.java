package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;

/** Something in 3D. The left mouse button turns it, the right one moves it, and the mouse wheel zooms. */
abstract class ModelView extends DrawnWidget {
	private static final float DEGREES_PER_PIXEL = 0.75F;
	/** For each step of the mouse wheel. */
	private static final double ZOOM_STEP = 1.2;
	private static final double MIN_ZOOM = 0.5;

	/** In pixels of the menu. */
	private final double maxBlockSize;
	/** Around itself, in degrees. */
	float turn;
	/** How far from above, in degrees. */
	float tilt;
	/** 1 if all of it fits. */
	private double zoom = 1.0;
	/** In blocks. */
	float moveX;
	float moveY;

	ModelView(final String name, final float turn, final float tilt, final double maxBlockSize) {
		super(0, 0, Component.literal(name));
		this.active = true;
		this.turn = turn;
		this.tilt = tilt;
		this.maxBlockSize = maxBlockSize;
	}

	/** How wide a block can be so that all of it fits. */
	abstract double fittingScale();

	/** How wide a block is. */
	final double scale() {
		return Math.min(this.fittingScale() * this.zoom, this.maxBlockSize);
	}

	@Override
	protected final boolean isValidClickButton(final MouseButtonInfo button) {
		return button.button() == InputConstants.MOUSE_BUTTON_LEFT || button.button() == InputConstants.MOUSE_BUTTON_RIGHT;
	}

	@Override
	public final void playDownSound(final SoundManager sounds) {
		// It is no button
	}

	@Override
	protected final void onDrag(final MouseButtonEvent event, final double x, final double y) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			this.moveX += (float)(x / this.scale());
			this.moveY += (float)(y / this.scale());
		} else {
			this.turn += (float)x * DEGREES_PER_PIXEL;
			this.tilt = (float)Math.clamp(this.tilt + y * DEGREES_PER_PIXEL, -90.0, 90.0);
		}
	}

	@Override
	public final boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		this.zoom = Math.clamp(this.zoom * Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, Math.max(1.0, this.maxBlockSize / this.fittingScale()));
		return true;
	}
}
