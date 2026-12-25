package dev.apexbot.ai;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.phys.Vec3;

/** Shoots a slow falling arrow from a crossbow at a target further away: whoever comes down slowly is easy to blow up. */
final class SlowFallingShot {
	private static final double MIN_DISTANCE = 7.0;
	private static final double MAX_DISTANCE = 35.0;
	/** An enemy this close is more urgent. */
	private static final double ABORT_DISTANCE = 5.0;
	private static final int MAX_TIME = 60;
	/** Blocks per tick. */
	private static final double ARROW_SPEED = 3.15;
	/** How much higher to aim for far targets, as height per squared distance. */
	private static final double ARROW_ARC = 0.0025;

	private final ApexBot bot;
	private boolean active;
	private long giveUpAt;
	private long nextAt;

	SlowFallingShot(final ApexBot bot) {
		this.bot = bot;
	}

	/** The crossbow is where the axe belongs. */
	boolean isActive() {
		return this.active;
	}

	void stop() {
		this.active = false;
	}

	/** @return true while loading or shooting */
	boolean tick(final LivingEntity target, final Vec3 chest, final double distance) {
		long now = this.bot.now();
		if (!this.active) {
			if (now < this.nextAt || !this.isWorthIt(target, chest, distance) || !this.bot.fetch(Hotbar.AXE, BotItems.CROSSBOW)) {
				return false;
			}

			this.active = true;
			this.giveUpAt = now + MAX_TIME;
		} else if (distance < ABORT_DISTANCE || now >= this.giveUpAt || !this.bot.has(Hotbar.AXE, BotItems.CROSSBOW)) {
			this.active = false;
			this.nextAt = Math.max(this.nextAt, now + MAX_TIME);
			return false;
		}

		this.bot.lookAt(chest.add(target.getKnownMovement().scale(distance / ARROW_SPEED)).add(0.0, ARROW_ARC * distance * distance, 0.0));
		this.bot.controls().selectSlot(Hotbar.AXE);
		if (!CrossbowItem.isCharged(this.bot.item(Hotbar.AXE))) {
			this.bot.holdUseMainHand();
		} else if (!this.bot.player().isUsingItem()) {
			this.bot.controls().use();
			this.active = false;
			this.nextAt = now + this.bot.tuning().cpBowCd;
		}

		return true;
	}

	private boolean isWorthIt(final LivingEntity target, final Vec3 chest, final double distance) {
		if (distance < MIN_DISTANCE || distance > MAX_DISTANCE || target.hasEffect(MobEffects.SLOW_FALLING)) {
			return false;
		}

		int crossbow = this.bot.find(BotItems.CROSSBOW);
		return crossbow >= 0
			&& (CrossbowItem.isCharged(this.bot.item(crossbow)) || this.bot.find(BotItems.TIPPED_ARROW) >= 0)
			&& this.bot.terrain().isClear(this.bot.player().getEyePosition(), chest, (int)(distance * 2.0));
	}

	void describe(final BotReport report) {
		report.topic("Crossbow").add(this.active ? "shooting" : "not in use").ready("next shot", this.nextAt);
	}
}
