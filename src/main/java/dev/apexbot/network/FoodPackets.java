package dev.apexbot.network;

import dev.apexbot.api.BotBody;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.gamerules.GameRules;

/** Tells players with this mod how much saturation they have. Minecraft itself only does so now and then, and never tells them the exhaustion. */
public final class FoodPackets {
	/** Exhaustion is told in steps of 1/20, because the bar for it cannot show less. */
	private static final float STEPS = 20.0F;
	private static final Map<UUID, Sent> SENT = new HashMap<>();

	private FoodPackets() {
	}

	/** @param exhaustion at 4, it costs a point of saturation, or of food if there is none */
	public record Food(float saturation, float exhaustion, boolean isHealing) implements CustomPacketPayload {
		public static final Type<Food> TYPE = new Type<>(Identifier.fromNamespaceAndPath("apexbot", "food"));
		public static final StreamCodec<ByteBuf, Food> CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, Food::saturation, ByteBufCodecs.FLOAT, Food::exhaustion, ByteBufCodecs.BOOL, Food::isHealing, Food::new
		);

		@Override
		public Type<Food> type() {
			return TYPE;
		}
	}

	/** After dying, the player is another one, whose game knows nothing yet. */
	private record Sent(ServerPlayer player, Food food) {
	}

	/** On both sides, before anyone connects. */
	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Food.TYPE, Food.CODEC);
	}

	public static void tick(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player instanceof BotBody || !ServerPlayNetworking.canSend(player, Food.TYPE)) {
				continue;
			}

			FoodData data = player.getFoodData();
			Sent now = new Sent(player, new Food(data.getSaturationLevel(), Math.round(data.exhaustionLevel * STEPS) / STEPS, player.level().getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION)));
			Sent last = SENT.put(player.getUUID(), now);
			// Not with equals, because Minecraft considers both players the same
			if (last == null || last.player != player || !last.food.equals(now.food)) {
				ServerPlayNetworking.send(player, now.food);
			}
		}
	}

	public static void forget(final ServerPlayer player) {
		SENT.remove(player.getUUID());
	}
}
