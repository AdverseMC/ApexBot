package dev.apexbot.mixin;

import dev.apexbot.FakePlayersMod;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.PiercingWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fabric has an event for every kind of click except a stab with a spear, and recordings need the very moment of it. */
@Mixin(PiercingWeapon.class)
abstract class PiercingWeaponMixin {
	@Inject(method = "attack", at = @At("HEAD"))
	private void apexbot$noticeStab(final LivingEntity attacker, final EquipmentSlot hand, final CallbackInfo info) {
		if (attacker instanceof Player player) {
			FakePlayersMod.noticeStab(player);
		}
	}
}