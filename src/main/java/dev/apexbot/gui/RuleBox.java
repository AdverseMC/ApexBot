package dev.apexbot.gui;

import dev.apexbot.config.Gamerule;
import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** One rule on the {@link GamerulesPage}: its name, and below it a toggle, or a {@link ScrollWheel} if it can also be automatic. A click changes it at once. */
final class RuleBox extends DrawnButton {
	static final int WIDTH = 74;
	static final int HEIGHT = 56;
	private static final int WHITE = -1;
	private static final int LINE_HEIGHT = 10;
	/** Of the part with the name. */
	private static final int NAME_HEIGHT = 33;
	private static final int TOGGLE_WIDTH = 30;
	private static final int TOGGLE_HEIGHT = 15;
	private static final Identifier ON = Identifier.fromNamespaceAndPath("apexbot", "toggle/on");
	private static final Identifier OFF = Identifier.fromNamespaceAndPath("apexbot", "toggle/off");
	private static final Identifier KNOB = Identifier.fromNamespaceAndPath("apexbot", "toggle/knob");
	/** On the wheel. */
	private static final List<Optional<Boolean>> VALUES = List.of(Optional.of(false), Optional.empty(), Optional.of(true));

	final Gamerule rule;
	private final Consumer<Optional<Boolean>> changing;
	private final List<FormattedCharSequence> name;
	private final @Nullable ScrollWheel wheel;
	/** 0 is on the left, off, and 1 on the right. */
	private final Glide knob = new Glide();
	private RuleState state;

	/** @param changing tells the server */
	RuleBox(final Gamerule rule, final RuleState state, final Consumer<Optional<Boolean>> changing) {
		super(WIDTH, HEIGHT, Component.literal(rule.label()));
		this.rule = rule;
		this.changing = changing;
		this.name = Minecraft.getInstance().font.split(Component.literal(rule.label()), WIDTH - 4);
		this.wheel = rule.canBeAutomatic()
			? new ScrollWheel(rule.label(), VALUES.stream().map(RuleBox::text).toList(), false, WIDTH - 2, HEIGHT - NAME_HEIGHT - 4, 24, 1.0F, value -> this.change(VALUES.get(value))) : null;
		if (this.wheel != null) {
			this.wheel.setBoxSize(28, 15);
			this.wheel.setSmallestScale(0.75F);
		}

		this.setOverrideRenderHighlightedSprite(this::isLit);
		this.state = state;
		this.knob.jump(isOn(state) ? 1.0 : 0.0);
		this.show(state);
	}

	private static boolean isOn(final RuleState state) {
		return state.value().orElse(false);
	}

	private static String text(final Optional<Boolean> value) {
		return value.map(isOn -> isOn ? "ON" : "OFF").orElse("Auto");
	}

	void show(final RuleState now) {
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
		String source = this.state.isOwn() ? ", set here" : this.state.origin().isEmpty() ? ", the default" : ", like " + this.state.origin();
		MutableComponent lines = Component.literal("Now " + text(this.state.value()) + source + "\n\n");
		lines.append(Component.literal(this.rule.explanation() + "\nOff: " + this.rule.whenOff()).withStyle(ChatFormatting.GRAY));
		lines.append("\n\nDefault: " + text(Optional.ofNullable(this.rule.defaultValue())) + "\nIn commands: " + this.rule.id());
		if (!this.state.exceptions().isEmpty()) {
			lines.append("\nSet separately, not changed here: " + String.join(", ", this.state.exceptions()));
		}

		return lines;
	}

	private void change(final Optional<Boolean> value) {
		// At once, so that a second click goes on from there. The server's answer has the last word
		this.show(new RuleState(this.state.rule(), value, true, "", this.state.exceptions()));
		this.changing.accept(value);
	}

	/** @return whether it has a wheel */
	boolean turn(final double amount) {
		if (this.wheel != null) {
			this.wheel.turn(amount);
		}

		return this.wheel != null;
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		return this.wheel != null && this.wheel.turn(event) || super.keyPressed(event);
	}

	@Override
	public void onPress(final InputWithModifiers input) {
		if (this.wheel != null) {
			this.wheel.onPress(input);
		} else {
			this.change(Optional.of(!isOn(this.state)));
		}
	}

	@Override
	void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		Font font = Minecraft.getInstance().font;
		int middle = this.getX() + WIDTH / 2;
		int y = this.getY() + 2 + (NAME_HEIGHT - this.name.size() * LINE_HEIGHT) / 2;
		for (FormattedCharSequence line : this.name) {
			graphics.centeredText(font, line, middle, y, WHITE);
			y += LINE_HEIGHT;
		}

		int top = this.getY() + NAME_HEIGHT;
		if (this.wheel != null) {
			this.wheel.setPosition(this.getX() + 1, top);
			this.wheel.draw(graphics, mouseX, mouseY);
		} else {
			int left = middle - TOGGLE_WIDTH / 2;
			GuiParts.drawPicture(graphics, isOn(this.state) ? ON : OFF, left, top, TOGGLE_WIDTH, TOGGLE_HEIGHT);
			graphics.pose().pushMatrix();
			graphics.pose().translate((float)(this.knob.now() * (TOGGLE_WIDTH - TOGGLE_HEIGHT)), 0.0F);
			GuiParts.drawPicture(graphics, KNOB, left, top, TOGGLE_HEIGHT, TOGGLE_HEIGHT);
			graphics.pose().popMatrix();
		}
	}
}
