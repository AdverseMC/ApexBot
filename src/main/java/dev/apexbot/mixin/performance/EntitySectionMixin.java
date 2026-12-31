package dev.apexbot.mixin.performance;

import dev.apexbot.entity.BotsInSection;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Continuation;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Finds entities quicker where there are many bots, see {@link BotsInSection}. Without it, everything works the same, but large fights lag. */
@Mixin(EntitySection.class)
abstract class EntitySectionMixin<T extends EntityAccess> {
	@Shadow
	@Final
	private ClassInstanceMultiMap<T> storage;

	@Unique
	private @Nullable BotsInSection<T> apexbot$bots;

	@Inject(method = "add", at = @At("TAIL"))
	private void apexbot$add(final T entity, final CallbackInfo info) {
		this.apexbot$bots = BotsInSection.add(this.apexbot$bots, entity, this.storage);
	}

	@Inject(method = "remove", at = @At("RETURN"))
	private void apexbot$remove(final T entity, final CallbackInfoReturnable<Boolean> info) {
		if (info.getReturnValue()) {
			this.apexbot$bots = BotsInSection.remove(this.apexbot$bots, entity);
		}
	}

	@Inject(method = "getEntities(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;", at = @At("HEAD"), cancellable = true)
	private void apexbot$find(final AABB box, final AbortableIterationConsumer<T> found, final CallbackInfoReturnable<Continuation> info) {
		if (this.apexbot$bots != null && this.apexbot$bots.isCrowded()) {
			info.setReturnValue(this.apexbot$bots.find(BotsInSection.anyone(), box, found));
		}
	}

	@Inject(
		method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
		at = @At("HEAD"),
		cancellable = true
	)
	private <U extends T> void apexbot$find(final EntityTypeTest<T, U> type, final AABB box, final AbortableIterationConsumer<? super U> found, final CallbackInfoReturnable<Continuation> info) {
		if (this.apexbot$bots != null && this.apexbot$bots.isCrowded()) {
			info.setReturnValue(this.apexbot$bots.find(type, box, found));
		}
	}
}