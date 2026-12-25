package dev.apexbot.ai;

import dev.apexbot.text.Paint;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

/** Text for {@code /apexbot debug} and {@code stats}: a title, then one line per topic with named values. */
public final class BotReport {
	private final long now;
	private final MutableComponent text;
	private boolean lineStarted;

	public BotReport(final String title, final long now) {
		this.now = now;
		this.text = Component.literal(title).withStyle(ChatFormatting.YELLOW);
	}

	/** Starts a new line. */
	public BotReport topic(final String name) {
		this.text.append(Component.literal("\n" + name + ": ").withStyle(ChatFormatting.AQUA));
		this.lineStarted = false;
		return this;
	}

	public BotReport add(final String value) {
		this.text.append(Paint.text((this.lineStarted ? ", " : "") + value, Paint.PLAIN));
		this.lineStarted = true;
		return this;
	}

	/** On a line of its own below the topic, for long lists. */
	public BotReport line(final String value) {
		this.text.append(Paint.text("\n  " + value, Paint.PLAIN));
		this.lineStarted = true;
		return this;
	}

	public BotReport add(final String name, final Object value) {
		return this.add(name + " " + (value instanceof Boolean ? Paint.value(value) : value));
	}

	/** Mentions something only if it is the case. */
	BotReport addIf(final boolean condition, final String value) {
		return condition ? this.add(value) : this;
	}

	/** For things that may happen again at some time. */
	BotReport ready(final String name, final long at) {
		return this.add(name, at <= this.now ? Paint.yes("ready") : Paint.value("in " + (at - this.now) + "t"));
	}

	/** For things that go on until some time. */
	BotReport until(final String name, final long end) {
		return end > this.now ? this.add(name, "for " + (end - this.now) + "t") : this;
	}

	BotReport since(final String name, final long start) {
		return this.add(name, this.now - start + "t ago");
	}

	static String describe(final ItemStack item) {
		if (item.isEmpty()) {
			return "-";
		}

		String id = BuiltInRegistries.ITEM.getKey(item.getItem()).getPath();
		return item.getCount() == 1 ? id : item.getCount() + " " + id;
	}

	public Component text() {
		return this.text;
	}
}
