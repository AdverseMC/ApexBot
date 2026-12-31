package dev.apexbot.mixin.performance;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.apexbot.api.BotBody;
import dev.apexbot.crowd.CrowdedLevel;
import java.util.Set;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Two questions that vanilla asks about every player, for every chunk. Only for speed, so it can be left out. */
@Mixin(ChunkMap.class)
abstract class ChunkMapMixin {
	@Shadow
	@Final
	private ServerLevel level;

	/** Whether a player has got the chunk, and so must be told about changes in it. Bots never get any. */
	@Inject(method = "isChunkTracked", at = @At("HEAD"), cancellable = true)
	private void apexbot$botsHaveNoChunks(final ServerPlayer player, final int chunkX, final int chunkZ, final CallbackInfoReturnable<Boolean> info) {
		if (player instanceof BotBody) {
			info.setReturnValue(false);
		}
	}

	/** Mobs appear near players until there are enough of them around each one. For bots who stand next to each other, that is the same mobs, so ask only one of them. */
	@ModifyExpressionValue(method = "getPlayersCloseForSpawning", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/PlayerMap;getAllPlayers()Ljava/util/Set;"))
	private Set<ServerPlayer> apexbot$askOneOfMany(final Set<ServerPlayer> everyone) {
		return (Object)this.level instanceof CrowdedLevel crowded ? crowded.apexbot$withoutNeighbours(everyone) : everyone;
	}
}