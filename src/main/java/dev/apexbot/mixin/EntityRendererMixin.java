package dev.apexbot.mixin;

import dev.apexbot.gui.NameTags;
import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Only on clients, for {@code /nametag off}. Everything is then too far away for a name, and for the health below it, so Minecraft does not even put the text
 * together. Other mods still do: EntityCulling has names of its own for those behind walls. So nothing is drawn either. Fabric has no event for this.
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
	@Unique
	private static final String EXTRACT = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V";
	@Unique
	private static final String DRAW = "submitNameDisplay(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;I)V";

	@ModifyVariable(method = EXTRACT, at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double apexbot$hideNames(final double distance) {
		return NameTags.areHidden() ? 0.0 : distance;
	}

	@ModifyVariable(method = EXTRACT, at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private double apexbot$hideWhatIsBelow(final double distance) {
		return NameTags.areHidden() ? 0.0 : distance;
	}

	/** All names and healths go through here, whoever has put them there. */
	@Inject(method = DRAW, at = @At("HEAD"), cancellable = true)
	private void apexbot$drawNothing(final CallbackInfo info) {
		if (NameTags.areHidden()) {
			info.cancel();
		}
	}
}
