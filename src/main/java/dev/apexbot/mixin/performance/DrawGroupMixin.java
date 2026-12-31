package dev.apexbot.mixin.performance;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Only on clients. What looks alike should be drawn together, so vanilla searches a list for what an item belongs to, several times for each item. In 26.3 it never
 * finds anything, because ScissorState has no equals, and in 26.4 not what glints. So the list grows with every item: with 1000 armed bots in view, that is half of
 * a frame. This remembers what each type belongs to while one group is put together. Only for speed, so it can be left out.
 */
@Mixin(targets = "net.minecraft.client.renderer.feature.RenderTypeFeatureRenderer$Group")
abstract class DrawGroupMixin {
	@Shadow
	@Final
	private boolean canReorder;
	@Unique
	private final Map<RenderType, StagedVertexBuffer.Draw> apexbot$known = new IdentityHashMap<>();

	@Inject(method = "getOrAddDraw", at = @At("HEAD"), cancellable = true)
	private void apexbot$useKnown(final RenderType type, final CallbackInfoReturnable<StagedVertexBuffer.Draw> info) {
		StagedVertexBuffer.Draw known = this.apexbot$known.get(type);
		if (known != null) {
			info.setReturnValue(known);
		}
	}

	/** Under the same conditions as vanilla, but nothing see-through: joining that would change which of two name tags is in front. */
	@Inject(method = "getOrAddDraw", at = @At("RETURN"))
	private void apexbot$remember(final RenderType type, final CallbackInfoReturnable<StagedVertexBuffer.Draw> info) {
		if (this.canReorder && type.canConsolidateConsecutiveGeometry() && !type.hasBlending()) {
			this.apexbot$known.put(type, info.getReturnValue());
		}
	}
}