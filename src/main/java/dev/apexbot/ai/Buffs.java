package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import org.jspecify.annotations.Nullable;

/** Splashes strength, swiftness and fire resistance at the bot's own feet, and renews them before they run out. */
final class Buffs {
	private static final List<Holder<MobEffect>> WANTED = List.of(MobEffects.STRENGTH, MobEffects.SPEED, MobEffects.FIRE_RESISTANCE);
	/** A potion that was just thrown needs a moment to work. */
	private static final int THROW_AGAIN = 100;

	private final ApexBot bot;
	private final Map<Holder<MobEffect>, Long> thrownAt = new HashMap<>();
	private long fetchAt;
	private long nextAt;

	Buffs(final ApexBot bot) {
		this.bot = bot;
	}

	/** Which wanted effect a splash potion gives, or null. */
	static @Nullable Holder<MobEffect> effectOf(final ItemStack stack) {
		PotionContents contents = BotItems.POTION.test(stack) ? stack.get(DataComponents.POTION_CONTENTS) : null;
		if (contents != null) {
			for (MobEffectInstance effect : contents.getAllEffects()) {
				if (WANTED.contains(effect.getEffect())) {
					return effect.getEffect();
				}
			}
		}

		return null;
	}

	private boolean isNeeded(final ItemStack stack) {
		Holder<MobEffect> effect = effectOf(stack);
		return effect != null && this.isMissing(effect);
	}

	/** Whether the bot does not have the effect, or not for much longer, and has not just thrown a potion for it. */
	boolean isMissing(final Holder<MobEffect> effect) {
		MobEffectInstance active = this.bot.player().getEffect(effect);
		if (active != null && !active.endsWithin(this.bot.tuning().buffRenew)) {
			return false;
		}

		Long last = this.thrownAt.get(effect);
		return last == null || this.bot.now() - last > THROW_AGAIN;
	}

	/** Whether there is a potion left that the bot is going to throw. */
	boolean isAnyNeeded() {
		return this.bot.rule(Gamerule.POTION_USE) && this.bot.health() >= this.bot.tuning().buffMinHp && this.bot.find(this::isNeeded) >= 0;
	}

	/** A totem has just taken all effects away. */
	void renewAll() {
		this.thrownAt.clear();
		this.fetchAt = 0L;
		this.nextAt = 0L;
	}

	/** @return true if the bot is throwing one */
	boolean tick() {
		return this.tick(this.bot.tuning().buffMinHp);
	}

	/** @param minHealth throws none below this */
	boolean tick(final double minHealth) {
		if (!this.bot.rule(Gamerule.POTION_USE)) {
			return false;
		}

		if (this.bot.now() >= this.fetchAt) {
			// Refilling the rest of the hotbar slowly must not hold up fast potions
			this.fetchAt = this.bot.now() + Math.min(this.bot.tuning().refillInterval, this.bot.tuning().buffCd);
			if (!this.isNeeded(this.bot.item(Hotbar.POTION))) {
				int from = this.bot.find(this::isNeeded, Hotbar.MAIN_START, Hotbar.MAIN_END);
				if (from >= 0) {
					this.bot.controls().swapItems(from, Hotbar.POTION);
				}
			}
		}

		ItemStack potion = this.bot.item(Hotbar.POTION);
		if (this.bot.now() < this.nextAt || this.bot.health() < minHealth || !this.isNeeded(potion)) {
			return false;
		}

		this.thrownAt.put(effectOf(potion), this.bot.now());
		this.nextAt = this.bot.now() + this.bot.tuning().buffCd;
		this.bot.lookDown();
		this.bot.useSlot(Hotbar.POTION);
		return true;
	}

	void describe(final BotReport report) {
		report.topic("Potions").ready("next", this.nextAt);
	}
}
