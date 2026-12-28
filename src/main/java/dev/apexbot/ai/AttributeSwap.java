package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/**
 * Hits with one weapon in the very tick in which the bot takes it in hand. The game then still counts the damage and the charge of the weapon from before, but the
 * enchantments and everything else of the new one. So an axe breaks a shield without a pause, and a mace with Breach hits as often as a sword.
 *
 * <p>Nothing here is about certain items: it asks the game what each weapon on the hotbar would do.
 */
final class AttributeSwap {
	/** A swap costs a little of the next charge, so it has to be worth that. */
	private static final double WORTH_IT = 1.15;

	private final ApexBot bot;
	/** Decided once for each hit, so that the bot can prepare for it. */
	private boolean wanted;

	AttributeSwap(final ApexBot bot) {
		this.bot = bot;
	}

	/** Decides about the next hit. */
	void decide() {
		this.wanted = this.bot.random().nextDouble() < this.bot.tuning().attributeSwapChance;
	}

	boolean isWanted() {
		return this.wanted && this.bot.rule(Gamerule.ATTRIBUTE_SWAP);
	}

	/** Whether an axe, or whatever else does it, would break the shield that the target holds up right now. */
	static boolean breaksShield(final ItemStack item) {
		Weapon weapon = item.get(DataComponents.WEAPON);
		return weapon != null && weapon.disableBlockingForSeconds() > 0.0F;
	}

	static boolean isBlocking(final LivingEntity target) {
		return target.isUsingItem() && BotItems.SHIELD.test(target.getUseItem());
	}

	/** The slot of a weapon for the shield of the target, or -1. */
	int againstShield(final LivingEntity target) {
		int held = this.bot.controls().selectedSlot();
		return this.isWanted() && isBlocking(target) && !breaksShield(this.bot.item(held)) ? this.bot.find(AttributeSwap::breaksShield, 0, Hotbar.MAIN_START) : -1;
	}

	/** The slot of the weapon that hurts the target most if it comes in the tick of the hit, or -1 if that is the one in hand. */
	int forDamage(final LivingEntity target) {
		if (!this.isWanted() || isBlocking(target)) {
			return -1;
		}

		int best = -1;
		double most = this.damage(this.bot.item(this.bot.controls().selectedSlot()), target) * WORTH_IT;
		for (int slot = 0; slot < Hotbar.MAIN_START; slot++) {
			ItemStack item = this.bot.item(slot);
			if (item.has(DataComponents.WEAPON) && !item.nextDamageWillBreak()) {
				double damage = this.damage(item, target);
				if (damage > most) {
					best = slot;
					most = damage;
				}
			}
		}

		return best;
	}

	/** What a hit would do with the attributes of the weapon in hand and the enchantments of another one, by the game's own formula for armor. */
	private double damage(final ItemStack item, final LivingEntity target) {
		if (!(this.bot.player().level() instanceof ServerLevel level)) {
			return 0.0;
		}

		DamageSource source = this.bot.player().damageSources().playerAttack(this.bot.player());
		float damage = EnchantmentHelper.modifyDamage(level, item, target, source, (float)this.bot.player().getAttributeValue(Attributes.ATTACK_DAMAGE));
		// For a mace, that is the fall
		damage += item.getItem().getAttackDamageBonus(target, damage, source);
		float armor = target.getArmorValue();
		float toughness = 2.0F + (float)target.getAttributeValue(Attributes.ARMOR_TOUGHNESS) / 4.0F;
		float protection = Math.clamp(armor - damage / toughness, armor * 0.2F, 20.0F) / 25.0F;
		return damage * (1.0F - Math.clamp(EnchantmentHelper.modifyArmorEffectiveness(level, item, target, source, protection), 0.0F, 1.0F));
	}

	/** Hits with what is in that slot, or with what the bot holds if it is -1. */
	void hit(final int slot) {
		if (slot >= 0) {
			this.bot.controls().selectSlot(slot);
		}

		this.bot.controls().attack();
	}

	/** What to hold until a smash with the mace: whatever has the hardest blow of its own. */
	int beforeSmash() {
		int best = Hotbar.MACE;
		if (this.isWanted()) {
			for (int slot : new int[] {Hotbar.SWORD, Hotbar.AXE}) {
				best = this.blow(slot) > this.blow(best) ? slot : best;
			}
		}

		return best;
	}

	private double blow(final int slot) {
		double[] sum = {0.0};
		this.bot.item(slot).forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> sum[0] += attribute.is(Attributes.ATTACK_DAMAGE) ? modifier.amount() : 0.0);
		return sum[0];
	}
}