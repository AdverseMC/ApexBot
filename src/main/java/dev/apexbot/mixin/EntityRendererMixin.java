package dev.apexbot.mixin;

import dev.apexbot.gui.NameTags;
import net.minecraft.client.renderer.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Only on clients, for {@code /nametag off}. Everything is then too far away for a name, and for the health below it, so Minecraft does not even put the text
 * together. Fabric has no event for this.
 */
@Mixin(EntityRenderer.class)
abstract class EntityRendererMixin {
	@Unique
	private static final String EXTRACT = "extractNameTags(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FDD)V";

	@ModifyVariable(method = EXTRACT, at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private double apexbot$hideNames(final double distance) {
		return NameTags.areHidden() ? 0.0 : distance;
	}

	@ModifyVariable(method = EXTRACT, at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private double apexbot$hideWhatIsBelow(final double distance) {
		return NameTags.areHidden() ? 0.0 : distance;
	}
}
