package dev.apexbot.gui;

import dev.apexbot.gui.SuggestBox.Suggestion;
import dev.apexbot.network.Whose;
import dev.apexbot.network.Whose.Kind;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** "For:" and a {@link SuggestBox} for all bots, a team or a bot, whose names it suggests. The page has to hand it the clicks and keys first. */
final class WhoseBar {
	private static final int GAP = 6;
	private static final int TEXT_TOP = 5;
	/** How far below the label the box is, if it is below. */
	private static final int LINE_HEIGHT = 11;
	/** Until it is placed. With less, the box would scroll its text out of view. */
	private static final int FIRST_WIDTH = 180;
	private static final String ALL_BOTS = "All bots";
	private static final String TEAM = "Team";
	private static final String BOT = "Bot";

	private final StringWidget label = new StringWidget(Component.literal("For:").withColor(Style.LILAC), Minecraft.getInstance().font);
	private final SuggestBox box;
	/** Who there is, as far as the server has said. */
	private Whose.Choices known = Whose.Choices.NONE;
	private Whose whose = Whose.ALL;
	/** How many answers of the server are still on their way. */
	private int questions;

	/**
	 * @param choosing called when somebody else was chosen
	 * @param opening gets whether the box is open now, whenever that has changed
	 */
	WhoseBar(final Screen screen, final Runnable choosing, final Consumer<Boolean> opening) {
		this.box = new SuggestBox(screen, FIRST_WIDTH, "For", this::suggest, this::problem, text -> {
			this.whose = this.find(text).orElse(Whose.ALL);
			this.box().setChosen(text(this.whose));
			choosing.run();
		}, opening);
		this.box.setChosen(ALL_BOTS);
	}

	/** The constructor cannot use the field before it is set. */
	private SuggestBox box() {
		return this.box;
	}

	/** What was typed before the colon, or null if there is none. */
	private static @Nullable Kind kind(final String typed) {
		String start = typed.substring(0, Math.max(typed.indexOf(':'), 0)).strip();
		return start.equalsIgnoreCase(TEAM) ? Kind.TEAM : start.equalsIgnoreCase(BOT) ? Kind.BOT : null;
	}

	private static String nameIn(final String typed) {
		return typed.substring(typed.indexOf(':') + 1).strip();
	}

	/** First for whom it is at all, and after the colon the names of all teams or bots. */
	private List<Suggestion> suggest(final String typed) {
		Kind kind = kind(typed);
		if (kind != null) {
			String start = typed.substring(typed.indexOf(':') + 1).stripLeading();
			return this.names(kind).stream().filter(name -> startsWith(name, start)).map(name -> new Suggestion(name, name.substring(start.length()), text(new Whose(kind, name)), false)).toList();
		}

		return Stream.of(ALL_BOTS, TEAM, BOT).filter(name -> startsWith(name, typed)).map(name -> {
			boolean isStart = !name.equals(ALL_BOTS);
			return new Suggestion(name, name.substring(typed.length()), isStart ? name + ": " : name, isStart);
		}).toList();
	}

	private static boolean startsWith(final String name, final String start) {
		return name.regionMatches(true, 0, start, 0, start.length());
	}

	private List<String> names(final Kind kind) {
		return kind == Kind.TEAM ? this.known.teams() : this.known.bots();
	}

	private Optional<Whose> find(final String typed) {
		if (typed.strip().equalsIgnoreCase(ALL_BOTS)) {
			return Optional.of(Whose.ALL);
		}

		Kind kind = kind(typed);
		if (kind == null) {
			return Optional.empty();
		}

		String name = nameIn(typed);
		List<String> names = this.names(kind);
		// Two bots can have the same name except for the capital letters
		return names.stream().filter(name::equals).findFirst().or(() -> names.stream().filter(name::equalsIgnoreCase).findFirst()).map(found -> new Whose(kind, found));
	}

	/** Why this cannot be chosen, or nothing if it can. */
	private String problem(final String typed) {
		if (this.find(typed).isPresent()) {
			return "";
		}

		Kind kind = kind(typed);
		if (kind == null) {
			return "Start with Team: or Bot:";
		}

		String what = kind.name().toLowerCase(Locale.ROOT);
		String name = nameIn(typed);
		return name.isEmpty() ? "Type the name of a " + what : "No " + what + " is called " + name;
	}

	/** @param below everything the suggestions can cover */
	void addTo(final LinearLayout layout, final Runnable below) {
		layout.addChild(this.label);
		layout.addChild(this.box.frame);
		layout.addChild(this.box.box);
		below.run();
		// Last, so that it is drawn on top of the others
		layout.addChild(this.box.suggestions);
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
		return switch (somebody.kind()) {
			case ALL -> true;
			case TEAM -> this.known.teams().contains(somebody.name());
			case BOT -> this.known.bots().contains(somebody.name());
		};
	}

	/** Such as "Team reds". */
	static String name(final Whose somebody) {
		return describe(somebody, " ");
	}

	/** As it is typed, such as "Team: reds". */
	private static String text(final Whose somebody) {
		return describe(somebody, ": ");
	}

	private static String describe(final Whose somebody, final String between) {
		return switch (somebody.kind()) {
			case ALL -> ALL_BOTS;
			case TEAM -> TEAM + between + somebody.name();
			case BOT -> BOT + between + somebody.name();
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
		this.known = now;
		this.box.setChosen(text(this.whose));
		return true;
	}

	/** With the label beside the box. */
	void place(final int x, final int y, final int width) {
		this.label.setPosition(x, y + TEXT_TOP);
		int left = this.label.getRight() + GAP;
		this.box.place(left, y, x + width - left);
	}

	/** With the label above it, where there is less room. */
	void placeBelow(final int x, final int y, final int width) {
		this.label.setPosition(x + 2, y);
		this.box.place(x, y + LINE_HEIGHT, width);
	}

	boolean mouseClicked(final double x, final double y) {
		return this.box.mouseClicked(x, y);
	}

	boolean keyPressed(final KeyEvent event) {
		return this.box.keyPressed(event);
	}
}
