package dev.apexbot.gui;

import net.minecraft.util.Util;

/** A number that moves to where it should be, quickly at first and then slower. All movement in the menu is made of these. */
final class Glide {
	private static final double MILLIS = 130.0;
	private static final String KEY = "animations";
	private static final String OFF = "off";
	private static boolean isOn = !MenuFile.get(KEY).equals(OFF);

	private double from;
	private double target;
	private long start;
	private boolean isMoving;

	/** Whether anything moves at all. */
	static boolean isOn() {
		return isOn;
	}

	static void toggle() {
		isOn = !isOn;
		MenuFile.set(KEY, isOn ? "on" : OFF);
	}

	/** From where it is right now. */
	void go(final double newTarget) {
		this.start(this.now(), newTarget);
	}

	void start(final double newFrom, final double newTarget) {
		this.from = newFrom;
		this.target = newTarget;
		this.start = Util.getMillis();
		this.isMoving = isOn && newFrom != newTarget;
	}

	/** Without moving. */
	void jump(final double newTarget) {
		this.target = newTarget;
		this.isMoving = false;
	}

	double now() {
		double left = 1.0 - (Util.getMillis() - this.start) / MILLIS;
		this.isMoving &= left > 0.0;
		return this.isMoving ? this.target + (this.from - this.target) * left * left * left : this.target;
	}

	double target() {
		return this.target;
	}

	boolean isMoving() {
		return this.isMoving;
	}
}
