package dev.apexbot.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something that was thrown or shot in a {@link Replay}. Recordings only know the click, so this is about how it flew.
 *
 * @param start the tick at whose start it was thrown
 * @param way where it was after each tick
 */
record Flight(int start, List<Vec3> way, Entity thing) {
	/** Long enough for everything that hits somebody. */
	static final int LONGEST = 80;
	/** Bows with a shorter pull do not shoot. */
	private static final int SHORTEST_PULL = 3;
	private static final int SHORTEST_TRIDENT_PULL = 10;

	/** How it flies. @param lift how much higher than where they look, in degrees */
	private record Kind(EntityType<?> type, double speed, float lift, double gravity, double drag) {
		private Kind(final EntityType<?> type, final double speed, final float lift, final double gravity) {
			this(type, speed, lift, gravity, 0.99);
		}
	}

	/** Says what is in the way. */
	interface Obstacle {
		boolean isHit(Vec3 from, Vec3 to, int tick);
	}

	/** How it leaves the hand, or null if nothing does. @param pull for how many ticks the button was held */
	private static @Nullable Kind kind(final ItemStack item, final int pull) {
		if (item.is(Items.ENDER_PEARL)) {
			return new Kind(EntityTypes.ENDER_PEARL, 1.5, 0.0F, 0.03);
		} else if (item.is(Items.SNOWBALL)) {
			return new Kind(EntityTypes.SNOWBALL, 1.5, 0.0F, 0.03);
		} else if (item.is(ItemTags.EGGS)) {
			return new Kind(EntityTypes.EGG, 1.5, 0.0F, 0.03);
		} else if (item.is(Items.WIND_CHARGE)) {
			return new Kind(EntityTypes.WIND_CHARGE, 1.5, 0.0F, 0.0, 1.0);
		} else if (item.is(Items.SPLASH_POTION)) {
			return new Kind(EntityTypes.SPLASH_POTION, 0.5, 20.0F, 0.05);
		} else if (item.is(Items.LINGERING_POTION)) {
			return new Kind(EntityTypes.LINGERING_POTION, 0.5, 20.0F, 0.05);
		} else if (item.is(Items.EXPERIENCE_BOTTLE)) {
			return new Kind(EntityTypes.EXPERIENCE_BOTTLE, 0.7, 20.0F, 0.07);
		} else if (item.is(Items.BOW) && pull >= SHORTEST_PULL) {
			double strength = pull / 20.0;
			return new Kind(EntityTypes.ARROW, 3.0 * Math.min((strength * strength + 2.0 * strength) / 3.0, 1.0), 0.0F, 0.05);
		} else if (item.is(Items.TRIDENT) && pull >= SHORTEST_TRIDENT_PULL) {
			return new Kind(EntityTypes.TRIDENT, 2.5, 0.0F, 0.05);
		} else if (isLoaded(item)) {
			boolean isRocket = item.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).contains(Items.FIREWORK_ROCKET);
			return isRocket ? new Kind(EntityTypes.FIREWORK_ROCKET, 1.6, 0.0F, 0.0, 1.0) : new Kind(EntityTypes.ARROW, 3.15, 0.0F, 0.05);
		}

		return null;
	}

	/** A crossbow that is about to shoot. */
	static boolean isLoaded(final ItemStack item) {
		return !item.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY).isEmpty();
	}

	static boolean isThrown(final ItemStack item, final int pull) {
		return kind(item, pull) != null;
	}

	/**
	 * Null if nothing flies.
	 *
	 * @param from the eyes of whoever threw it
	 * @param ownStep how they moved, which it takes along
	 */
	static @Nullable Flight of(
		final ClientLevel level, final ItemStack item, final int pull, final int start, final Vec3 from, final float yaw, final float pitch, final Vec3 ownStep, final Obstacle obstacle
	) {
		Kind kind = kind(item, pull);
		Entity thing = kind == null ? null : kind.type.create(level, EntitySpawnReason.LOAD);
		if (thing == null) {
			return null;
		}

		thing.setId(Actor.NO_ID);
		if (thing instanceof ThrowableItemProjectile thrown) {
			thrown.setItem(item);
		}

		Vec3 step = Vec3.directionFromRotation(pitch, yaw);
		if (kind.lift != 0.0F) {
			step = new Vec3(step.x, -Math.sin(Math.toRadians(pitch - kind.lift)), step.z).normalize();
		}

		step = step.scale(kind.speed).add(ownStep);
		List<Vec3> way = new ArrayList<>();
		way.add(from.subtract(0.0, 0.1, 0.0));
		while (way.size() <= LONGEST) {
			Vec3 last = way.getLast();
			Vec3 next = last.add(step);
			way.add(next);
			if (obstacle.isHit(last, next, start + way.size() - 1)) {
				break;
			}

			step = step.scale(kind.drag).subtract(0.0, kind.gravity, 0.0);
		}

		return new Flight(start, List.copyOf(way), thing);
	}

	/** The same, but it comes down where somebody really arrived. */
	Flight landingAt(final Vec3 place) {
		Vec3 off = place.subtract(this.way.getLast());
		int ticks = this.way.size() - 1;
		return new Flight(this.start, IntStream.rangeClosed(0, ticks).mapToObj(i -> this.way.get(i).add(off.scale((double)i / ticks))).toList(), this.thing);
	}

	boolean isInTheAir(final double time) {
		return time >= this.start && time < this.end();
	}

	/** The tick in which it hits something, or is too far away to matter. */
	int end() {
		return this.start + this.way.size() - 1;
	}

	/** Moves it to where it is at that time. */
	Vec3 moveTo(final double time) {
		int tick = Math.clamp((int)(time - this.start), 0, this.way.size() - 2);
		Vec3 from = this.way.get(tick);
		Vec3 to = this.way.get(tick + 1);
		Vec3 step = to.subtract(from);
		// Arrows point to where they fly. Minecraft counts this the other way round than for players
		this.thing.setYRot((float)Math.toDegrees(Math.atan2(step.x, step.z)));
		this.thing.setXRot((float)Math.toDegrees(Math.atan2(step.y, step.horizontalDistance())));
		this.thing.setOldPosAndRot();
		this.thing.tickCount = tick;
		return from.lerp(to, Math.clamp(time - this.start - tick, 0.0, 1.0));
	}
}
