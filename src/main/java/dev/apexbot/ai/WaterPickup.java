package dev.apexbot.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Goes back for water the bot has poured, if scooping it up right away did not work. */
final class WaterPickup {
	private static final int TIME_LIMIT = 100;
	private static final double SCOOP_DISTANCE = 3.5;

	private final ApexBot bot;
	private @Nullable BlockPos source;
	private long giveUpAt;

	WaterPickup(final ApexBot bot) {
		this.bot = bot;
	}

	void reset() {
		this.source = null;
	}

	void start(final BlockPos source) {
		if (this.bot.find(BotItems.BUCKET) >= 0) {
			this.source = source;
			this.giveUpAt = this.bot.now() + TIME_LIMIT;
		}
	}

	/** @return true while on the way */
	boolean tick() {
		if (this.source == null) {
			return false;
		}

		if (!this.bot.terrain().isWaterSource(this.source)
			|| this.bot.now() > this.giveUpAt
			|| this.bot.health() < this.bot.tuning().retreatHp
			|| this.bot.find(BotItems.BUCKET) < 0) {
			this.source = null;
			return false;
		}

		Vec3 centre = Vec3.atCenterOf(this.source);
		Vec3 eye = this.bot.player().getEyePosition();
		this.bot.lookAt(centre);
		if (eye.distanceTo(centre) <= SCOOP_DISTANCE && this.bot.terrain().isClear(eye, centre, 4)) {
			if (this.bot.now() % 4L == 0L && (this.bot.has(Hotbar.WATER, BotItems.BUCKET) || this.bot.fetch(Hotbar.WATER, BotItems.BUCKET))) {
				this.bot.useSlot(Hotbar.WATER);
			}

			return true;
		}

		Vec3 pos = this.bot.position();
		Vec3 way = new Vec3(centre.x - pos.x, 0.0, centre.z - pos.z).normalize();
		if (!this.bot.terrain().isSafe(pos, way.x, way.z, 1.2, this.bot.tuning().maxDrop)) {
			this.source = null;
			return false;
		}

		this.bot.press(1, 0, this.bot.player().onGround() && centre.y > pos.y + 1.1, true);
		return true;
	}

	void describe(final BotReport report) {
		if (this.source != null) {
			report.topic("Water").add("picking up at", this.source.toShortString()).until("trying", this.giveUpAt);
		}
	}
}
