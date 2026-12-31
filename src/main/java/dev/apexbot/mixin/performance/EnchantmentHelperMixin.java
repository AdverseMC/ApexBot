package dev.apexbot.mixin.performance;

import dev.apexbot.entity.FakeServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hardly any enchantment does something every tick. Vanilla gets ready for it anyway, for each enchantment on everything that everybody wears or holds: a tenth
 * of all the work in a large fight. Bots remember which ones do. Only for speed, so it can be left out.
 */
@Mixin(EnchantmentHelper.class)
abstract class EnchantmentHelperMixin {
	@Inject(method = "tickEffects", at = @At("HEAD"), cancellable = true)
	private static void apexbot$onlyThoseThatDoSomething(final ServerLevel level, final LivingEntity entity, final CallbackInfo info) {
		if (entity instanceof FakeServerPlayer bot) {
			bot.tickingEnchantments().tick(level);
			info.cancel();
		}
	}
}