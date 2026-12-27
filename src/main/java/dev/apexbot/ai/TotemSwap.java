package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.world.effect.MobEffects;

/** Trades the offhand shield for a totem when health is low, and back once the bot has recovered. */
final class TotemSwap {
	/** After one is used up, the bot has its shield for this long before it takes the next. */
	private static final int PAUSE = 60;
	private static final int REPOT_TIME = 100;

	private final ApexBot bot;
	private boolean active;
	private long since;
	private boolean held;
	/** The bot is taking it out of the offhand itself. */
	private boolean swapping;
	private long poppedAt = -1L;
	private long pauseUntil;

	TotemSwap(final ApexBot bot) {
		this.bot = bot;
	}

	/** The totem is in the offhand, and the shield (if any) on the hotbar. */
	boolean isActive() {
		return this.active;
	}

	boolean hasTotem() {
		return this.bot.has(Hotbar.TOTEM, BotItems.TOTEM);
	}

	/**
	 * Notices when the totem has saved the bot. Has to run every tick.
	 *
	 * @return true in that tick
	 */
	boolean watch() {
		boolean holds = this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM);
		// Nothing else that takes it out of the offhand has this effect
		boolean popped = this.held && !holds && !this.swapping && this.bot.player().hasEffect(MobEffects.ABSORPTION);
		this.held = holds;
		this.swapping = false;
		if (popped) {
			this.poppedAt = this.bot.now();
			this.pauseUntil = this.poppedAt + PAUSE;
		}

		return popped;
	}

	/** The effects of the bot are gone, and it has not had the time yet to do something about it. */
	boolean hasJustPopped() {
		return this.poppedAt >= 0L && this.bot.now() - this.poppedAt < REPOT_TIME;
	}

	/** @return true if the bot swapped */
	boolean tick(final boolean eating) {
		if (!this.bot.rule(Gamerule.TOTEM)) {
			return false;
		}

		double hp = this.bot.health();
		long now = this.bot.now();
		if (this.active) {
			boolean isUsedUp = !this.bot.has(Hotbar.OFFHAND, BotItems.TOTEM);
			if (!isUsedUp && (eating || hp <= this.bot.tuning().recExitHp && now - this.since <= this.bot.tuning().recTimeout)) {
				return false;
			}
		} else if (!this.hasTotem() || now < this.pauseUntil || hp > this.bot.tuning().totemHp) {
			return false;
		}

		this.active = !this.active;
		this.since = now;
		this.swapping = true;
		this.bot.controls().selectSlot(Hotbar.TOTEM);
		this.bot.controls().swapHands();
		return true;
	}

	void describe(final BotReport report) {
		report.topic("Totem").add(this.active ? "in the offhand" : this.hasTotem() ? "on the hotbar" : "none");
		if (this.active) {
			report.since("swapped", this.since);
		}
	}
}
