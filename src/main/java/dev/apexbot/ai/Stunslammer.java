package dev.apexbot.ai;

import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import dev.apexbot.text.Paint;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.jspecify.annotations.Nullable;

/** Holds up its shield all the time, for practising to disable it with an axe and to smash it with a mace right after. */
final class Stunslammer extends BasicDrill {
	/** An axe and a mace further apart than this are two attacks, not one. */
	private static final int SLAM_TICKS = 20;

	private boolean isDisabled;
	private long shieldAgainAt;
	/** Who disabled the shield last, and when. */
	private @Nullable UUID axeBy;
	private long axeAt;

	Stunslammer(final ApexBot bot, final PracticeSetup setup) {
		super(bot, setup);
		this.axeAt = bot.now() - SLAM_TICKS - 1;
	}

	@Override
	void act() {
		this.holdShield();
		this.stayInPlace();
		if (this.bot.orders().state() == BotState.IDLE) {
			this.move();
			if (this.setup.isOn(PracticeSetting.LOOKS_AT_YOU)) {
				this.lookAtSomeone();
			}
		} else if (this.isReturning() && this.setup.isOn(PracticeSetting.LOOKS_AT_YOU) && !this.bot.orders().needsEyes()) {
			this.walkFacingSomeone();
		}
	}

	// ---- The shield ----

	private static boolean isShield(final ItemStack item) {
		return item.has(DataComponents.BLOCKS_ATTACKS);
	}

	/** The one it blocks with. Empty if it has none at hand. */
	private ItemStack shield() {
		ServerPlayer player = this.bot.player();
		return isShield(player.getMainHandItem()) ? player.getMainHandItem() : isShield(player.getOffhandItem()) ? player.getOffhandItem() : ItemStack.EMPTY;
	}

	private void holdShield() {
		if (this.shield().isEmpty()) {
			int slot = this.bot.find(Stunslammer::isShield, 0, Hotbar.MAIN_START);
			if (slot < 0) {
				return;
			}

			this.bot.controls().selectSlot(slot);
		}

		this.noticeDisabled();
		if (this.bot.now() >= this.shieldAgainAt) {
			if (this.isDisabled) {
				// No player could do this, but waiting five seconds for every try would be no practice
				this.bot.player().getCooldowns().removeCooldown(this.bot.player().getCooldowns().getCooldownGroup(this.shield()));
				this.isDisabled = false;
			}

			this.bot.holdUse();
		}
	}

	/** @return whether that has just happened */
	private boolean noticeDisabled() {
		ItemStack shield = this.shield();
		if (this.isDisabled || shield.isEmpty() || !this.bot.player().getCooldowns().isOnCooldown(shield)) {
			return false;
		}

		this.isDisabled = true;
		this.shieldAgainAt = this.bot.now() + this.setup.get(PracticeSetting.SHIELD_DELAY);
		return true;
	}

	// ---- Hits ----

	@Override
	void afterHit(final DamageSource source, final float damage, final boolean blocked) {
		if (this.noticeDisabled() && source.getEntity() != null) {
			this.axeBy = source.getEntity().getUUID();
			this.axeAt = this.bot.now();
		} else if (blocked) {
			this.tell(source.getEntity(), "Blocked by shield", ChatFormatting.RED);
		} else {
			this.tellDamage(source, this.strength(source, damage));
		}
	}

	@Override
	void beforeDeath(final DamageSource source, final float damage) {
		this.tellDamage(source, this.strength(source, damage));
	}

	/**
	 * What a hit takes from somebody with this armor, by the rules of the game. It does not depend on how much health is left, nor on Resistance,
	 * so the same hit always has the same number.
	 *
	 * @param damage without the armor
	 */
	private float strength(final DamageSource source, final float damage) {
		ServerPlayer player = this.bot.player();
		float left = damage;
		if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
			left = CombatRules.getDamageAfterAbsorb(player, left, source, player.getArmorValue(), (float)player.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
		}

		if (!source.is(DamageTypeTags.BYPASSES_EFFECTS) && !source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
			left = CombatRules.getDamageAfterMagicAbsorb(left, EnchantmentHelper.getDamageProtection(player.level(), player, source));
		}

		return left;
	}

	/** In hearts. */
	private void tellDamage(final DamageSource source, final float damage) {
		Entity attacker = source.getEntity();
		boolean isSlam = source.is(DamageTypes.MACE_SMASH) && attacker != null && attacker.getUUID().equals(this.axeBy) && this.bot.now() - this.axeAt <= SLAM_TICKS;
		if (isSlam) {
			this.axeBy = null;
		}

		String text = (isSlam ? "Stun slam! " : "") + String.format(Locale.ROOT, "%.1f ", damage / 2.0F);
		// The heart keeps its own color
		this.tell(attacker, Component.empty().append(Component.literal(text).withStyle(isSlam ? ChatFormatting.GREEN : ChatFormatting.WHITE)).append(Paint.heart()));
	}

	@Override
	public void describe(final BotReport report) {
		super.describe(report);
		report.add(this.isDisabled ? "shield back in " + Math.max(0L, this.shieldAgainAt - this.bot.now()) + "t" : "shield ready");
	}
}
