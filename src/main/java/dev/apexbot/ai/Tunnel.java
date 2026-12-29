package dev.apexbot.ai;

import dev.apexbot.ai.nav.DigPath;
import dev.apexbot.ai.nav.Terrain;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Follows a way step by step, such as a {@link DigPath}: walks and climbs where that is possible, and breaks what is in the way. */
final class Tunnel {
	/** How many places to walk ahead at a time. */
	private static final int STRETCH = 8;
	/** Without getting any further for this long, it does not work. */
	private static final int PATIENCE = 60;
	/** Falling further than this hurts, and with less health than that, the bot heals first. */
	private static final int SAFE_DROP = 3;
	private static final float ENOUGH_HEALTH = 14.0F;

	private final ApexBot bot;
	private final Footwork footwork;
	private final Climb climb;
	private final Consumer<BlockPos> digging;
	private List<BlockPos> path = List.of();
	private int maxDrop;
	/** Where on the path the bot is. */
	private int at;
	private long progressAt;

	/** @param digging breaks a block, as long as this is called in every tick */
	Tunnel(final ApexBot bot, final Footwork footwork, final Climb climb, final Consumer<BlockPos> digging) {
		this.bot = bot;
		this.footwork = footwork;
		this.climb = climb;
		this.digging = digging;
	}

	boolean isActive() {
		return !this.path.isEmpty();
	}

	/** @param maxDrop how far it may fall. Whatever keeps the bot from falling off edges has to allow the same */
	void start(final List<BlockPos> way, final int maxDrop) {
		this.path = way;
		this.maxDrop = maxDrop;
		this.at = 0;
		this.progressAt = this.bot.now();
	}

	void stop() {
		this.path = List.of();
	}

	/** Something takes a while, but it goes on. */
	void keepGoing() {
		this.progressAt = this.bot.now();
	}

	/** Call this each tick until it is no longer {@link #isActive}. */
	void tick() {
		Terrain terrain = this.bot.terrain();
		BlockPos here = BlockPos.of(terrain.cellAt(this.bot.position()));
		int now = this.path.lastIndexOf(here);
		if (now > this.at) {
			this.at = now;
			this.keepGoing();
		}

		if (this.at >= this.path.size() - 1 || this.bot.now() - this.progressAt > PATIENCE) {
			this.stop();
			return;
		}

		BlockPos from = this.path.get(this.at);
		BlockPos next = this.path.get(this.at + 1);
		BlockPos obstacle = DigPath.obstacle(terrain, from, next);
		if (obstacle != null) {
			this.digging.accept(obstacle);
		} else if (from.getY() - next.getY() > SAFE_DROP && this.bot.player().onGround() && this.bot.player().getHealth() < ENOUGH_HEALTH) {
			// It goes on once that is better
			return;
		} else if (isHole(terrain, from, next)) {
			this.footwork.walk(Vec3.atBottomCenterOf(from).subtract(this.bot.position()), false);
		} else {
			Vec3 target = Vec3.atBottomCenterOf(this.path.get(this.endOfWalk(terrain)));
			if (!this.climb.tick(target, 0.0)) {
				this.footwork.walkTo(target, false, this.maxDrop);
			}
		}
	}

	/** How far it can go before it has to dig, or to drop through a hole in the floor. */
	private int endOfWalk(final Terrain terrain) {
		int end = this.at + 1;
		while (end + 1 < this.path.size() && end - this.at < STRETCH && DigPath.obstacle(terrain, this.path.get(end), this.path.get(end + 1)) == null
			&& !isHole(terrain, this.path.get(end), this.path.get(end + 1)) && this.path.get(end).getY() - this.path.get(end + 1).getY() <= SAFE_DROP) {
			end++;
		}

		return end;
	}

	/** Straight down, without anything to climb on. */
	private static boolean isHole(final Terrain terrain, final BlockPos from, final BlockPos to) {
		return to.getY() < from.getY() && to.getX() == from.getX() && to.getZ() == from.getZ() && !terrain.isLadder(from.below().asLong());
	}
}
