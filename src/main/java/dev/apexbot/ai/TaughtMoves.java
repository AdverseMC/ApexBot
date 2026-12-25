package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The moves a bot was taught, in any combat mode. Between the attacks of its {@link Brain}, it looks whether one of them fits the situation, and then does it
 * with a {@link MoveRun}. Moves that hurt somebody are used more often, and those that never work out less.
 */
public final class TaughtMoves {
	/** Ticks between looks whether a move fits. */
	private static final int LOOK_TICKS = 5;
	/** After this many ticks, the bot gives up on a move it was told to do. */
	private static final int REQUEST_TICKS = 400;
	private static final double MAX_STEP = 1.5;

	private static final class Record {
		private int tried;
		private int worked;

		private double weight() {
			return (this.worked + 1.0) / (this.tried + 2.0);
		}
	}

	private final ApexBot bot;
	private final MoveBook book;
	/** Shared with the settings that are saved. */
	private final Set<String> names;
	private final Map<String, Record> records = new HashMap<>();
	private @Nullable MoveRun run;
	/** Is over, but has yet to put the items back. */
	private @Nullable MoveRun finishing;
	private long nextAt;
	private long lookAt;
	private @Nullable String requested;
	private long requestedUntil;
	private String last = "";

	TaughtMoves(final ApexBot bot, final MoveBook book, final Set<String> names) {
		this.bot = bot;
		this.book = book;
		this.names = names;
	}

	public Set<String> names() {
		return Set.copyOf(this.names);
	}

	/** How often it was tried, and how often it worked, since the bot was spawned. */
	public String success(final String name) {
		Record record = this.records.get(name);
		return record == null ? "not used yet" : "worked " + record.worked + " of " + record.tried + " times";
	}

	/** Does this move as soon as it fits, also if the bot was not taught it. */
	public void request(final String name) {
		this.requested = name;
		this.requestedUntil = this.bot.now() + REQUEST_TICKS;
	}

	/** Whether one of its moves takes such an item, so that the bot does not throw it away. */
	boolean needs(final ItemStack item) {
		return this.names.stream().anyMatch(name -> this.isFor(name, item)) || this.requested != null && this.isFor(this.requested, item);
	}

	private boolean isFor(final String move, final ItemStack item) {
		MovePlan plan = this.book.get(move, this.bot.now());
		return plan != null && plan.items.stream().anyMatch(needed -> Clicks.match(needed, item) > 0);
	}

	public boolean isRunning() {
		return this.run != null;
	}

	void reset() {
		this.tidyUp();
		if (this.run != null) {
			this.run.finish();
			this.run = null;
		}

		this.requested = null;
	}

	/** @return true while the bot is doing one, so that the brain has to wait */
	boolean tick() {
		if (this.run == null && !this.start()) {
			return false;
		}

		MoveRun current = this.run;
		MoveRun.Outcome outcome = current.tick();
		if (outcome != MoveRun.Outcome.RUNNING) {
			boolean worked = current.hasHurt() || outcome == MoveRun.Outcome.DONE && !this.book.get(current.name(), this.bot.now()).hits();
			Record record = this.records.computeIfAbsent(current.name(), key -> new Record());
			record.tried++;
			record.worked += worked ? 1 : 0;
			this.last = current.name() + (worked ? " worked" : " did not work") + (current.problem().isEmpty() ? "" : ": " + current.problem());
			boolean clicking = this.bot.controls().busy();
			this.run = null;
			// The last click has not been carried out yet, and still needs its item
			if (!clicking) {
				current.finish();
			} else {
				this.finishing = current;
			}

			int pause = this.bot.tuning().taughtMoveCd;
			this.nextAt = this.bot.now() + pause + this.bot.random().nextInt(pause / 2 + 1);
		}

		return true;
	}

	/** Call this at the start of each tick. */
	void tidyUp() {
		if (this.finishing != null) {
			this.finishing.finish();
			this.finishing = null;
		}
	}

	// ---- Choosing ----

	private boolean start() {
		long now = this.bot.now();
		boolean wanted = this.requested != null;
		if (wanted && now > this.requestedUntil) {
			this.last = this.requested + " did not fit";
			this.requested = null;
			wanted = false;
		}

		if (!wanted && (this.names.isEmpty() || now < this.nextAt || !this.bot.rule(Gamerule.TAUGHT_MOVES)) || now < this.lookAt) {
			return false;
		}

		this.lookAt = now + LOOK_TICKS;
		LivingEntity target = this.bot.target();
		if (!this.bot.isFighting() || target == null || !this.bot.player().onGround() || this.bot.brain().isBusy()
			|| this.bot.health() < this.bot.tuning().retreatHp || Math.abs(target.getY() - this.bot.position().y) > MAX_STEP) {
			return false;
		}

		String best = null;
		double bestScore = 0.0;
		for (String name : wanted ? Set.of(this.requested) : this.names) {
			// Random, but in proportion to how well it has worked
			double score = this.bot.random().nextDouble() * this.records.computeIfAbsent(name, key -> new Record()).weight();
			if (score > bestScore && this.entry(name, target) >= 0) {
				best = name;
				bestScore = score;
			}
		}

		if (best == null) {
			return false;
		}

		this.requested = null;
		this.bot.brain().reset();
		this.bot.controls().releaseAll();
		this.run = new MoveRun(this.bot, this.book.get(best, now), target, this.entry(best, target));
		return true;
	}

	/** Which beat to begin with, or -1 if the move does not fit. */
	private int entry(final String name, final LivingEntity target) {
		MovePlan plan = this.book.get(name, this.bot.now());
		if (plan == null) {
			return -1;
		}

		Clicks clicks = new Clicks(this.bot);
		boolean hasItems = plan.items.stream().allMatch(item -> clicks.find(item, 0, Hotbar.OFFHAND + 1) >= 0 && !this.bot.player().getCooldowns().isOnCooldown(item));
		Vec3 pos = this.bot.position();
		Vec3 eyes = this.bot.player().getEyePosition();
		boolean room = plan.rise < MAX_STEP || this.bot.terrain().isClear(pos.add(0.0, 2.0, 0.0), pos.add(0.0, 2.0 + plan.rise, 0.0), 1 + 2 * (int)plan.rise);
		Vec3 way = target.position().subtract(pos).multiply(1.0, 0.0, 1.0);
		// In the air, the bot cannot catch up with somebody who runs away
		double flees = plan.rise < MAX_STEP || plan.flies ? 0.0 : Math.max(0.0, target.getKnownMovement().dot(way.normalize())) * plan.ticksInAir;
		return hasItems && room && this.bot.terrain().isClear(eyes, target.getEyePosition(), 6) ? plan.entry(way.length() + flees) : -1;
	}

	void describe(final BotReport report) {
		if (this.run != null) {
			this.run.describe(report);
		} else if (!this.names.isEmpty() || !this.last.isEmpty()) {
			report.topic("Taught moves").add(this.names.isEmpty() ? "none" : String.join(" ", this.names)).ready("next", this.nextAt).addIf(!this.last.isEmpty(), "last: " + this.last);
		}
	}
}
