package dev.apexbot.gui;

import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Toggle;
import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** One rule in a {@link GameruleList}: an icon, its name and what it does, and at the right a toggle, or a {@link ScrollWheel} if it can also be automatic. */
final class RuleBox extends DrawnButton {
	static final int HEIGHT = 23;
	/** From the right side. */
	private static final int TOGGLE_LEFT = 33;
	private static final int TOGGLE_TOP = 6;
	private static final int WHEEL_LEFT = 88;
	private static final int WHEEL_WIDTH = 84;
	private static final int WHEEL_HEIGHT = 19;
	/** On the wheel. */
	private static final List<Optional<Boolean>> VALUES = List.of(Optional.of(false), Optional.empty(), Optional.of(true));

	final Toggle rule;
	private final Consumer<Optional<Boolean>> changing;
	private final ItemStack icon;
	private final String text;
	private final @Nullable ScrollWheel wheel;
	/** 0 is on the left, off, and 1 on the right. */
	private final Glide knob = new Glide();
	private RuleState state;
	private boolean isEdited;

	/** @param changing gets the new value after every click */
	RuleBox(final Toggle rule, final RuleState state, final Consumer<Optional<Boolean>> changing) {
		super(0, HEIGHT, Component.literal(rule.label()));
		this.rule = rule;
		this.changing = changing;
		RuleLook look = RuleLook.of(rule);
		this.icon = MenuItems.of(look.icon());
		this.text = look.text();
		this.wheel = rule.canBeAutomatic()
			? new ScrollWheel(rule.label(), VALUES.stream().map(RuleBox::text).toList(), false, WHEEL_WIDTH, WHEEL_HEIGHT, 25, 1.0F, value -> this.change(VALUES.get(value))) : null;
		if (this.wheel != null) {
			this.wheel.setBoxSize(28, 15);
			this.wheel.setSmallestScale(0.75F);
		}

		this.state = state;
		this.knob.jump(isOn(state) ? 1.0 : 0.0);
		this.show(state, false);
	}

	/** In words, such as "Doors OFF". */
	static List<String> describe(final RuleEdits edits, final Function<String, ? extends Toggle> byId) {
		List<String> all = new ArrayList<>();
		if (edits.isReset()) {
			all.add("Reset all");
		}

		edits.values().forEach((id, value) -> all.add(byId.apply(id).label() + " " + text(value)));
		return all;
	}

	private static boolean isOn(final RuleState state) {
		return state.value().orElse(false);
	}

	private static String text(final Optional<Boolean> value) {
		return value.map(isOn -> isOn ? "ON" : "OFF").orElse("Auto");
	}

	/** @param isNotApplied whether the player has changed it, and the server does not know yet */
	void show(final RuleState now, final boolean isNotApplied) {
		this.isEdited = isNotApplied;
		if (isOn(now) != isOn(this.state)) {
			this.knob.go(isOn(now) ? 1.0 : 0.0);
		}

		this.state = now;
		if (this.wheel != null) {
			this.wheel.show(VALUES.indexOf(now.value()));
		}

		this.setMessage(Component.literal(this.rule.label() + ": " + text(now.value())));
	}

	/** What it does, and where its value comes from. */
	Component explain() {
		String source = this.isEdited ? ", but not applied yet" : this.state.isOwn() ? ", set here" : this.state.origin().isEmpty() ? ", the default" : ", like " + this.state.origin();
		MutableComponent lines = Component.literal((this.isEdited ? "" : "Now ") + text(this.state.value()) + source + "\n\n");
		lines.append(Component.literal(this.rule.explanation() + "\nOff: " + this.rule.whenOff()).withStyle(ChatFormatting.GRAY));
		lines.append("\n\nDefault: " + text(Optional.ofNullable(this.rule.defaultValue())) + (this.rule instanceof Gamerule ? "\nIn commands: " + this.rule.id() : ""));
		if (!this.state.exceptions().isEmpty()) {
			lines.append("\nSet separately, not changed here: " + String.join(", ", this.state.exceptions()));
		}

		return lines;
	}

	private void change(final Optional<Boolean> value) {
		this.changing.accept(value);
	}

	private boolean isOverWheel(final double x, final double y) {
		return this.wheel != null && this.wheel.isMouseOver(x, y);
	}

	/** @return whether there is a wheel at this place */
	boolean turn(final double x, final double y, final double amount) {
		if (this.wheel == null || !this.isOverWheel(x, y)) {
			return false;
		}

		this.wheel.turn(amount);
		return true;
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		return this.wheel != null && this.wheel.turn(event) || super.keyPressed(event);
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		if (this.wheel == null) {
			this.change(Optional.of(!isOn(this.state)));
		} else if (!(input instanceof MouseButtonEvent click) || this.isOverWheel(click.x(), click.y())) {
			this.wheel.onPress(input);
		}
	}

	@Override
	void drawBackground(final GuiGraphicsExtractor graphics) {
		Style.panel(graphics, this.getX(), this.getY(), this.getWidth(), HEIGHT, this.isLit(), false);
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		boolean isOff = !this.state.value().orElse(true);
		Style.entry(graphics, this.getX(), this.getY(), this.getWidth() - (this.wheel == null ? TOGGLE_LEFT : WHEEL_LEFT), this.icon, this.rule.label(), this.text, isOff);
		if (this.wheel == null) {
			Style.toggle(graphics, this.getRight() - TOGGLE_LEFT, this.getY() + TOGGLE_TOP, isOn(this.state), this.knob.now());
		} else {
			this.wheel.setPosition(this.getRight() - WHEEL_LEFT, this.getY() + 2);
			this.wheel.draw(graphics, mouseX, mouseY);
		}
	}
}
