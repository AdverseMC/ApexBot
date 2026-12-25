package dev.apexbot.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.apexbot.api.BotBody;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Bots do not count towards the player limit. Otherwise eight of them, which is singleplayer's limit, would keep the
 * owner out of the world, and there is no event for this.
 */
@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	@Shadow
	@Final
	private List<ServerPlayer> players;

	@ModifyExpressionValue(method = "canPlayerLogin", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"))
	private int apexbot$countRealPlayers(final int everyone) {
		return everyone - (int)this.players.stream().filter(BotBody.class::isInstance).count();
	}
}
