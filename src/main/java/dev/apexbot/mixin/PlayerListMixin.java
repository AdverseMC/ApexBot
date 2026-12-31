package dev.apexbot.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.apexbot.crowd.PlayersAndBots;
import dev.apexbot.entity.FakeServerPlayer;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	@Shadow
	@Final
	private List<ServerPlayer> players;

	/**
	 * Bots do not count towards the player limit. Otherwise eight of them, which is singleplayer's limit, would keep the
	 * owner out of the world, and there is no event for this.
	 */
	@ModifyExpressionValue(method = "canPlayerLogin", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I"))
	private int apexbot$countRealPlayers(final int everyone) {
		return PlayersAndBots.real(this.players).size();
	}

	/** With {@code false}, a player who leaves is not saved. Most bots have random names, and nobody spawns them again. */
	@WrapWithCondition(method = "remove", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;save(Lnet/minecraft/server/level/ServerPlayer;)V"))
	private boolean apexbot$isWorthSaving(final PlayerList self, final ServerPlayer player) {
		return !(player instanceof FakeServerPlayer bot && bot.isForgottenWhenGone());
	}

	/**
	 * Sounds, and everything else that is sent to everyone or everyone nearby. Bots do nothing with any of it. With an autosave, {@code BotSaves} saves
	 * them a little later.
	 */
	@ModifyExpressionValue(
		method = {
			"saveAll",
			"broadcast",
			"broadcastAll(Lnet/minecraft/network/protocol/Packet;)V",
			"broadcastAll(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/resources/ResourceKey;)V",
			"broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V"
		},
		at = @At(value = "FIELD", target = "Lnet/minecraft/server/players/PlayerList;players:Ljava/util/List;", opcode = Opcodes.GETFIELD)
	)
	private List<ServerPlayer> apexbot$notToBots(final List<ServerPlayer> everyone) {
		return PlayersAndBots.real(everyone);
	}
}