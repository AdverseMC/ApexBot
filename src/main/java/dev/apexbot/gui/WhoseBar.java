package dev.apexbot.gui;

import dev.apexbot.network.Whose;
import dev.apexbot.network.Whose.Kind;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** "For:" and a {@link SearchDropdown} with all bots, every team and every bot. The page has to hand it the clicks and keys first. */
final class WhoseBar {
	private static final int GAP = 6;
	/** Until it is placed. With less, the box would scroll its text out of view. */
	private static final int FIRST_WIDTH = 180;
	private static final String ALL_BOTS = "All bots";

	private final StringWidget label = new StringWidget(Component.literal("For:"), Minecraft.getInstance().font);
	private final SearchDropdown dropdown;
	/** By their names in the dropdown. */
	private Map<String, Whose> choices = Map.of(ALL_BOTS, Whose.ALL);
	private Whose whose = Whose.ALL;
	/** How many answers of the server are still on their way. */
	private int questions;

	/**
	 * @param choosing called when somebody else was chosen
	 * @param opening gets whether the dropdown is open now, whenever that has changed
	 */
	WhoseBar(final Screen screen, final Runnable choosing, final Consumer<Boolean> opening) {
		this.dropdown = new SearchDropdown(screen, FIRST_WIDTH, "For", "No team or bot with that name", choice -> {
			this.whose = this.choices.getOrDefault(choice, Whose.ALL);
			choosing.run();
		}, opening);
		this.dropdown.setOptions(List.of(ALL_BOTS), ALL_BOTS);
	}

	/** @param below everything the open dropdown can cover */
	void addTo(final LinearLayout layout, final Runnable below) {
		layout.addChild(this.label);
		layout.addChild(this.dropdown.box);
		layout.addChild(this.dropdown.arrow);
		below.run();
		// Last, so that it is drawn on top of the others
		layout.addChild(this.dropdown.choices);
	}

	/** Call this whenever the server was asked something. */
	void asked() {
		this.questions++;
	}

	/** Answers get lost while another screen is open. */
	void forgetQuestions() {
		this.questions = 0;
	}

	Whose whose() {
		return this.whose;
	}

	/** Whether they can still be chosen. */
	boolean has(final Whose somebody) {
		return this.choices.containsValue(somebody);
	}

	/** Such as "Team reds". */
	static String name(final Whose somebody) {
		return switch (somebody.kind()) {
			case ALL -> ALL_BOTS;
			case TEAM -> "Team " + somebody.name();
			case BOT -> "Bot " + somebody.name();
		};
	}

	/**
	 * Takes over what the server says, unless there is a newer answer on its way. Otherwise a value that is changed quickly would jump back.
	 *
	 * @param isCertain whether it is right even if it is about somebody else than was asked for, because they are gone
	 * @return false if the answer is no longer of interest, because something else was asked since
	 */
	boolean show(final Whose.Choices now, final boolean isCertain) {
		this.questions = Math.max(this.questions - 1, 0);
		if (this.questions > 0 || !isCertain && !now.chosen().equals(this.whose)) {
			return false;
		}

		this.whose = now.chosen();
		this.choices = new LinkedHashMap<>();
		this.add(Whose.ALL);
		now.teams().forEach(name -> this.add(new Whose(Kind.TEAM, name)));
		now.bots().forEach(name -> this.add(new Whose(Kind.BOT, name)));
		String chosen = this.choices.entrySet().stream().filter(choice -> choice.getValue().equals(this.whose)).map(Map.Entry::getKey).findFirst().orElse(ALL_BOTS);
		this.dropdown.setOptions(List.copyOf(this.choices.keySet()), chosen);
		return true;
	}

	private void add(final Whose somebody) {
		this.choices.put(name(somebody), somebody);
	}

	/** @param bottom how far down the choices may go */
	void place(final int x, final int y, final int width, final int bottom) {
		this.label.setPosition(x, y + 6);
		this.dropdown.box.setWidth(width - this.label.getWidth() - GAP);
		this.dropdown.place(this.label.getRight() + GAP, y, bottom);
	}

	boolean mouseClicked(final double x, final double y) {
		return this.dropdown.mouseClicked(x, y);
	}

	boolean keyPressed(final KeyEvent event) {
		return this.dropdown.keyPressed(event);
	}
}
