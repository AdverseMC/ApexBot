package dev.apexbot.mixin.performance;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.apexbot.crowd.CrowdedLevel;
import dev.apexbot.crowd.NearestPlayers;
import dev.apexbot.crowd.PlayersAndBots;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerEntityGetter;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** So that a world with a thousand bots in it does not look at all of them for everything that happens. The results are the same as without this. */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin implements ServerEntityGetter, CrowdedLevel {
	/** With fewer players than this, looking at everyone is quicker than getting ready for anything better. */
	@Unique
	private static final int APEXBOT_CROWD = 32;

	@Shadow
	@Final
	private List<ServerPlayer> players;

	/** Usually none at all. */
	@Unique
	private final List<Entity> apexbot$solid = new ArrayList<>();
	/** The world itself is being ticked, not the players: they stay where they are until that is done. */
	@Unique
	private boolean apexbot$inTick;
	/** Null if nobody has asked in this tick. */
	@Unique
	private @Nullable NearestPlayers apexbot$nearest;

	/** Particles are only sent to those who can see them. */
	@ModifyExpressionValue(
		method = "sendParticles(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDIDDDDDDLnet/minecraft/network/protocol/game/ClientboundLevelParticlesPacket$RandomizationType;)I",
		at = @At(value = "FIELD", target = "Lnet/minecraft/server/level/ServerLevel;players:Ljava/util/List;", opcode = Opcodes.GETFIELD)
	)
	private List<ServerPlayer> apexbot$noParticlesForBots(final List<ServerPlayer> everyone) {
		return PlayersAndBots.real(everyone);
	}

	/*
	 * ---- What stands in the way ----
	 * Players walk through each other, and through nearly everything else that is not a block: only boats, shulkers and a few others are solid. Minecraft
	 * still looks at everybody nearby whenever a player moves, several times per tick.
	 */

	@Override
	public void apexbot$addSolid(final Entity entity) {
		this.apexbot$solid.add(entity);
	}

	@Override
	public void apexbot$removeSolid(final Entity entity) {
		this.apexbot$solid.remove(entity);
	}

	@Override
	public List<VoxelShape> getEntityCollisions(final @Nullable Entity source, final AABB testArea) {
		// Boats and a few others bump into more than players do
		if (source instanceof Player) {
			AABB area = testArea.inflate(1.0E-7);
			boolean clear = true;
			for (Entity solid : this.apexbot$solid) {
				clear &= !solid.getBoundingBox().intersects(area);
			}

			if (clear) {
				return List.of();
			}
		}

		return ServerEntityGetter.super.getEntityCollisions(source, testArea);
	}

	// ---- Who is closest ----

	@Override
	public void apexbot$setInTick(final boolean inTick) {
		this.apexbot$inTick = inTick;
		this.apexbot$nearest = null;
	}

	/** Null if it is better to look at everyone. */
	@Unique
	private @Nullable NearestPlayers apexbot$nearest() {
		if (!this.apexbot$inTick || this.players.size() < APEXBOT_CROWD) {
			return null;
		}

		if (this.apexbot$nearest == null) {
			this.apexbot$nearest = new NearestPlayers(this.players);
		}

		return this.apexbot$nearest;
	}

	@Override
	public Set<ServerPlayer> apexbot$withoutNeighbours(final Set<ServerPlayer> everyone) {
		NearestPlayers nearest = this.apexbot$nearest();
		return nearest == null ? everyone : nearest.withoutNeighbours();
	}

	@Override
	public @Nullable Player getNearestPlayer(final double x, final double y, final double z, final double range, final @Nullable Predicate<Entity> predicate) {
		NearestPlayers nearest = this.apexbot$nearest();
		return nearest == null ? ServerEntityGetter.super.getNearestPlayer(x, y, z, range, predicate) : nearest.find(x, y, z, range, predicate);
	}

	@Override
	public @Nullable Player getNearestPlayer(final TargetingConditions conditions, final LivingEntity source) {
		return this.getNearestPlayer(conditions, source, source.getX(), source.getY(), source.getZ());
	}

	@Override
	public @Nullable Player getNearestPlayer(final TargetingConditions conditions, final @Nullable LivingEntity source, final double x, final double y, final double z) {
		NearestPlayers nearest = this.apexbot$nearest();
		if (nearest == null) {
			return this.getNearestEntity(this.players, conditions, source, x, y, z);
		}

		// The conditions have a range of their own. It counts from the feet, not from the eyes, and is never below 2 blocks
		double range = source == null || conditions.range <= 0.0 ? -1.0 : Math.max(conditions.range, 2.0) + Math.sqrt(source.distanceToSqr(x, y, z)) + 0.01;
		return nearest.find(x, y, z, range, player -> conditions.test((ServerLevel)(Object)this, source, player));
	}
}