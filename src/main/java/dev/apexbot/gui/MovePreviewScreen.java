package dev.apexbot.gui;

import dev.apexbot.config.Shelves;
import com.mojang.blaze3d.platform.InputConstants;
import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.teach.Recording;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Plays a recorded move again. Opens the steps of it as text, too. */
final class MovePreviewScreen extends LayoutScreen {
	/** At the end, before it starts again. */
	private static final double PAUSE_TICKS = 14.0;
	/** If the game stood still for a while, the move does not jump ahead. */
	private static final long LONGEST_FRAME_MILLIS = 100L;
	private static final double TICKS_PER_MILLI = 0.02;
	private static final Map<String, Double> SPEEDS = new LinkedHashMap<>();

	static {
		SPEEDS.put("1/4", 0.25);
		SPEEDS.put("1/2", 0.5);
		SPEEDS.put("1x", 1.0);
	}

	private final Replay replay;
	private final MoveView view;
	private final Timeline timeline;
	private final MenuButton playButton = new MenuButton("Pause", 44, this::togglePlaying).explain("Space does this too. The arrow keys go one tick back or ahead").main(() -> true);
	private final List<ChoiceButton> speedButtons = new ArrayList<>();
	private final PathToggle pathToggle = new PathToggle();
	private final String move;
	/** In ticks. */
	private double time;
	private double speed = 1.0;
	private boolean isPlaying = true;
	private long lastFrame = Util.getMillis();

	MovePreviewScreen(final Screen lastScreen, final String move, final Recording recording) {
		super(lastScreen, "Move " + Shelves.bare(move));
		Minecraft minecraft = Minecraft.getInstance();
		this.move = move;
		this.replay = new Replay(recording, minecraft.level, minecraft.player);
		this.view = new MoveView(move, this.replay);
		this.timeline = new Timeline(this.replay, chosen -> this.time = chosen);
		SPEEDS.forEach((name, factor) -> this.speedButtons.add(new ChoiceButton(name, 24, "How fast it is played", () -> this.choose(factor))));
		this.choose(1.0);
	}

	private void choose(final double factor) {
		this.speed = factor;
		List<Double> factors = List.copyOf(SPEEDS.values());
		for (int i = 0; i < factors.size(); i++) {
			this.speedButtons.get(i).setChosen(factors.get(i) == factor);
		}
	}

	@Override
	void fill() {
		this.contents.addChild(this.view);
		this.contents.addChild(this.timeline);
		this.fillWith(area -> {
			int height = this.timeline.neededHeight();
			this.timeline.setSize(area.width(), height);
			this.timeline.setPosition(area.left(), area.bottom() - height);
			this.view.setSize(area.width(), area.height() - height - 4);
			this.view.setPosition(area.left(), area.top());
		});
		this.footer.addChild(this.playButton);
		LinearLayout speeds = this.footer.addChild(LinearLayout.horizontal());
		this.speedButtons.forEach(speeds::addChild);
		this.footer.addChild(this.pathToggle);
		this.footer.addChild(new MenuButton("Details", 48, () -> MainMenu.ask(new Ask(Action.DETAILS, this.move, ""))).explain("Shows every step, the items it takes, and who knows it"));
		this.footer.addChild(new MenuButton("Back", 44, this::onClose));
	}

	private void togglePlaying() {
		this.isPlaying = !this.isPlaying;
		if (this.isPlaying && this.time >= this.replay.length()) {
			this.time = 0.0;
		}

		this.playButton.setMessage(Component.literal(this.isPlaying ? "Pause" : "Play"));
	}

	/** @param ticks 1 or -1 */
	private void goOneTick(final int ticks) {
		if (this.isPlaying) {
			this.togglePlaying();
		}

		this.time = Math.clamp(Math.rint(Math.min(this.time, this.replay.length())) + ticks, 0.0, this.replay.length());
	}

	/** Before a button that was clicked last gets them. */
	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_SPACE) {
			this.togglePlaying();
			return true;
		}

		if (event.key() == InputConstants.KEY_LEFT || event.key() == InputConstants.KEY_RIGHT) {
			this.goOneTick(event.key() == InputConstants.KEY_LEFT ? -1 : 1);
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Runnable widgets, final Consumer<AbstractWidget> drawing) {
		long now = Util.getMillis();
		if (this.isPlaying && !this.timeline.isHeld()) {
			this.time += Math.min(now - this.lastFrame, LONGEST_FRAME_MILLIS) * TICKS_PER_MILLI * this.speed;
			if (this.time > this.replay.length() + PAUSE_TICKS * this.speed) {
				this.time = 0.0;
			}
		}

		this.lastFrame = now;
		this.view.show(this.time, this.pathToggle.isOn);
		this.timeline.show(this.time);
		super.drawContents(graphics, widgets, drawing);
	}

	/** Shows the whole way, or not. */
	private static final class PathToggle extends DrawnButton {
		private static final int TEXT_WIDTH = 26;

		private final Glide knob = new Glide();
		private boolean isOn;

		private PathToggle() {
			super(TEXT_WIDTH + Style.TOGGLE_WIDTH + 2, MenuButton.HEIGHT, Component.literal("Path: Off"));
			this.setTooltip(Tooltip.create(Component.literal("Shows the whole way, and where each click was")));
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			this.isOn = !this.isOn;
			this.knob.go(this.isOn ? 1.0 : 0.0);
			this.setMessage(Component.literal(this.isOn ? "Path: On" : "Path: Off"));
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			// Only the toggle looks like something to click
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.text(Minecraft.getInstance().font, "Path", this.getX() + 2, this.getY() + 5, this.isLit() ? Style.WHITE : Style.LILAC);
			Style.toggle(graphics, this.getX() + TEXT_WIDTH, this.getY() + 3, this.isOn, this.knob.now());
		}
	}
}
