package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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
	/** After somebody got away, the next chance may come soon. */
	private static final int DROPPED_TICKS = 30;
	/** Running away for longer than this does not matter: on the way down, they aim at the target again. */
	private static final int LONGEST_FLEEING = 15;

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
	private final Map<String, Record> records = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	private @Nullable MoveRun run;
	/** Of the one it does right now, or did last. */
	private String runName = "";
	/** Is over, but has yet to put the items back. */
	private @Nullable MoveRun finishing;
	private long nextAt;
	private long lookAt;
	private @Nullable String requested;
	/** The one it does right now was asked for. */
	private boolean onRequest;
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

	/** Whether it has been taught this one or not. The names it knows are changed by whoever keeps them. */
	void rename(final String name, final String newName) {
		Record record = this.records.remove(name);
		if (record != null) {
			this.records.put(newName, record);
		}

		this.requested = name.equalsIgnoreCase(this.requested) ? newName : this.requested;
		this.runName = name.equalsIgnoreCase(this.runName) ? newName : this.runName;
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
		if (outcome == MoveRun.Outcome.DROPPED) {
			this.last = this.runName + " was dropped: " + current.problem();
			this.requested = this.onRequest ? this.runName : null;
			this.end(current, DROPPED_TICKS);
			if (current.gone() != null) {
				this.bot.brain().onTargetGone(current.gone());
			}
		} else if (outcome != MoveRun.Outcome.RUNNING) {
			boolean worked = outcome == MoveRun.Outcome.DONE && current.isComplete() && (current.hasHurt() || !current.hits());
			Record record = this.records.computeIfAbsent(this.runName, key -> new Record());
			record.tried++;
			record.worked += worked ? 1 : 0;
			this.last = this.runName + (worked ? " worked" : " did not work") + (current.problem().isEmpty() ? "" : ": " + current.problem());
			int pause = this.bot.tuning().taughtMoveCd;
			this.end(current, pause + this.bot.random().nextInt(pause / 2 + 1));
		}

		return true;
	}

	private void end(final MoveRun over, final int pause) {
		this.run = null;
		this.nextAt = this.bot.now() + pause;
		// The last click has not been carried out yet, and still needs its item
		if (!this.bot.controls().busy()) {
			over.finish();
		} else {
			this.finishing = over;
		}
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
			|| this.bot.isBadlyHurt() || Math.abs(target.getY() - this.bot.position().y) > MAX_STEP) {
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
		this.onRequest = wanted;
		this.bot.brain().reset();
		this.bot.controls().releaseAll();
		this.runName = best;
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
		boolean wet = !plan.needsWater || this.bot.player().isInWaterOrRain() && this.bot.find(BotItems.RIPTIDE) >= 0;
		Vec3 pos = this.bot.position();
		Vec3 eyes = this.bot.player().getEyePosition();
		boolean room = plan.rise < MAX_STEP || this.bot.terrain().isClear(pos.add(0.0, 2.0, 0.0), pos.add(0.0, 2.0 + plan.rise, 0.0), 1 + 2 * (int)plan.rise);
		Vec3 way = target.position().subtract(pos).multiply(1.0, 0.0, 1.0);
		// In the air, the bot cannot catch up with somebody who runs away
		double flees = plan.rise < MAX_STEP || plan.flies ? 0.0 : Math.max(0.0, target.getKnownMovement().dot(way.normalize())) * Math.min(plan.ticksInAir, LONGEST_FLEEING);
		return hasItems && wet && room && this.bot.terrain().isClear(eyes, target.getEyePosition(), 6) ? plan.entry(way.length() + flees) : -1;
	}

	void describe(final BotReport report) {
		if (this.run != null) {
			this.run.describe(report);
		} else if (!this.names.isEmpty() || !this.last.isEmpty()) {
			report.topic("Taught moves").add(this.names.isEmpty() ? "none" : String.join(" ", this.names)).ready("next", this.nextAt).addIf(!this.last.isEmpty(), "last: " + this.last);
		}
	}
}
