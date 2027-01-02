package dev.apexbot.ai;

import dev.apexbot.config.Gamerule;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The moves a bot was taught, in any combat mode. Between the attacks of its {@link Brain}, it looks whether one of them fits the situation, and then does it
 * with a {@link MoveRun}. Each move can have a frequency of its own. All others share one pause, which depends on the difficulty. Of those, the ones that hurt
 * somebody are used more often, and those that never work out less.
 */
public final class TaughtMoves {
	/** Instead of seconds: as often as its difficulty says. */
	public static final int AUTOMATIC = 0;
	public static final int MAX_SECONDS = 600;
	/** Moves with a frequency of their own come up to this much earlier or later, so that nobody can count along. */
	private static final double VARIATION = 0.2;
	/** After a move, the bot fights normally for at least this long, whatever its frequencies are. */
	private static final int REST_TICKS = 20;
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
		/** Only counts for a move with a frequency of its own. */
		private long nextAt;

		private double weight() {
			return (this.worked + 1.0) / (this.tried + 2.0);
		}
	}

	private final ApexBot bot;
	private final MoveBook book;
	/** With their frequencies. Shared with the settings that are saved. */
	private final Map<String, Integer> moves;
	private final Map<String, Record> records = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
	private @Nullable MoveRun run;
	/** Of the one it does right now, or did last. */
	private String runName = "";
	private long startedAt;
	/** Is over, but has yet to put the items back. */
	private @Nullable MoveRun finishing;
	/** For all moves without a frequency of their own. */
	private long nextAt;
	private long restUntil;
	private long lookAt;
	private @Nullable String requested;
	/** The one it does right now was asked for. */
	private boolean onRequest;
	private long requestedUntil;
	private String last = "";
	/** Why the move that was asked for does not fit yet. */
	private String obstacle = "";

	TaughtMoves(final ApexBot bot, final MoveBook book, final Map<String, Integer> moves) {
		this.bot = bot;
		this.book = book;
		this.moves = moves;
	}

	public Set<String> names() {
		return Set.copyOf(this.moves.keySet());
	}

	/** About how many seconds there are from one time it uses this move to the next, or {@link #AUTOMATIC}. */
	public int frequency(final String name) {
		return this.moves.getOrDefault(name, AUTOMATIC);
	}

	/** About how many seconds it waits after a move, if that depends on its difficulty. */
	public int automaticSeconds() {
		return Math.round(this.bot.tuning().taughtMoveCd * 1.25F / 20.0F);
	}

	/** So that it does not wait for as long as before. */
	void onFrequencyChanged(final String name) {
		Record record = this.record(name);
		record.nextAt = Math.min(record.nextAt, this.bot.now() + this.interval(name));
	}

	private Record record(final String name) {
		return this.records.computeIfAbsent(name, key -> new Record());
	}

	/** In ticks, a little different each time. */
	private int interval(final String name) {
		return (int)(this.frequency(name) * 20 * (1.0 - VARIATION + 2.0 * VARIATION * this.bot.random().nextDouble()));
	}

	private boolean isDue(final String name) {
		return this.bot.now() >= (this.frequency(name) == AUTOMATIC ? this.nextAt : this.record(name).nextAt);
	}

	/** How often it was tried, and how often it worked, since the bot was spawned. */
	public String success(final String name) {
		Record record = this.records.get(name);
		return record == null ? "not used yet" : "worked " + record.worked + " of " + record.tried + " times";
	}

	/** Does this move as soon as it fits, also if the bot was not taught it. */
	public void request(final String name) {
		this.requested = name;
		this.obstacle = "";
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
		return this.moves.keySet().stream().anyMatch(name -> this.isFor(name, item)) || this.requested != null && this.isFor(this.requested, item);
	}

	/** What all moves take that it may do, and the most that any of them takes of it. */
	List<MovePlan.Need> needs() {
		List<MovePlan.Need> needs = new ArrayList<>();
		if (this.requested != null) {
			this.addNeeds(this.requested, needs);
		}

		if (this.bot.rule(Gamerule.TAUGHT_MOVES)) {
			this.moves.keySet().forEach(name -> this.addNeeds(name, needs));
		}

		return needs;
	}

	private void addNeeds(final String move, final List<MovePlan.Need> needs) {
		MovePlan plan = this.book.get(move, this.bot.now());
		if (plan == null) {
			return;
		}

		plan.needs.forEach(need -> addNeed(need, needs));
		if (plan.shoots) {
			addNeed(new MovePlan.Need(new ItemStack(Items.ARROW), 1, true), needs);
		}
	}

	private static void addNeed(final MovePlan.Need need, final List<MovePlan.Need> needs) {
		for (int i = 0; i < needs.size(); i++) {
			if (ItemStack.isSameItemSameComponents(needs.get(i).item(), need.item())) {
				if (need.count() > needs.get(i).count()) {
					needs.set(i, need);
				}

				return;
			}
		}

		needs.add(need);
	}

	/** Whether the bot can craft something for its moves out of this. */
	boolean isMaterial(final ItemStack item) {
		return this.bot.rule(Gamerule.CRAFTING) && item.getComponentsPatch().isEmpty()
			&& this.needs().stream().anyMatch(need -> this.bot.craftingBook().materialsOf(need.item().getItem()).contains(item.getItem()));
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
			this.end(current);
			this.waitUntil(this.bot.now() + DROPPED_TICKS);
			if (current.gone() != null) {
				this.bot.brain().onTargetGone(current.gone());
			}
		} else if (outcome != MoveRun.Outcome.RUNNING) {
			boolean worked = outcome == MoveRun.Outcome.DONE && current.isComplete() && (current.hasHurt() || !current.hits());
			Record record = this.record(this.runName);
			record.tried++;
			record.worked += worked ? 1 : 0;
			this.last = this.runName + (worked ? " worked" : " did not work") + (current.problem().isEmpty() ? "" : ": " + current.problem());
			this.end(current);
			this.restUntil = this.bot.now() + REST_TICKS;
			int pause = this.bot.tuning().taughtMoveCd;
			this.waitUntil(this.frequency(this.runName) == AUTOMATIC ? this.bot.now() + pause + this.bot.random().nextInt(pause / 2 + 1) : this.startedAt + this.interval(this.runName));
		}

		return true;
	}

	/** With the move that is just over. */
	private void waitUntil(final long time) {
		if (this.frequency(this.runName) == AUTOMATIC) {
			this.nextAt = time;
		} else {
			this.record(this.runName).nextAt = time;
		}
	}

	private void end(final MoveRun over) {
		this.run = null;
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
			this.last = this.requested + " did not fit" + (this.obstacle.isEmpty() ? "" : ": " + this.obstacle);
			this.requested = null;
			wanted = false;
		}

		if (now < this.lookAt || !wanted && (this.moves.isEmpty() || now < this.restUntil || !this.bot.rule(Gamerule.TAUGHT_MOVES))) {
			return false;
		}

		List<String> due = wanted ? List.of(this.requested) : this.moves.keySet().stream().filter(this::isDue).toList();
		if (due.isEmpty()) {
			return false;
		}

		this.lookAt = now + LOOK_TICKS;
		LivingEntity target = this.bot.target();
		if (!this.bot.isFighting() || target == null || !this.bot.player().onGround() || this.bot.brain().isBusy()
			|| this.bot.isBadlyHurt() || Pearls.isAnyInTheAir(this.bot) || Math.abs(target.getY() - this.bot.position().y) > MAX_STEP) {
			return false;
		}

		String best = null;
		double bestScore = 0.0;
		for (String name : due) {
			// Random, but in proportion to how well it has worked
			double score = this.bot.random().nextDouble() * this.record(name).weight();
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
		this.startedAt = now;
		this.run = new MoveRun(this.bot, this.book.get(best, now), target, this.entry(best, target));
		return true;
	}

	/** Which beat to begin with, or -1 if the move does not fit. */
	private int entry(final String name, final LivingEntity target) {
		MovePlan plan = this.book.get(name, this.bot.now());
		if (plan == null) {
			return -1;
		}

		String problem = MoveConditions.problem(this.bot, plan, target);
		this.obstacle = problem == null ? "" : problem;
		if (problem != null) {
			return -1;
		}

		Vec3 pos = this.bot.position();
		Vec3 eyes = this.bot.player().getEyePosition();
		boolean room = plan.rise < MAX_STEP || this.bot.terrain().isClear(pos.add(0.0, 2.0, 0.0), pos.add(0.0, 2.0 + plan.rise, 0.0), 1 + 2 * (int)plan.rise);
		Vec3 way = target.position().subtract(pos).multiply(1.0, 0.0, 1.0);
		// In the air, the bot cannot catch up with somebody who runs away
		double flees = plan.rise < MAX_STEP || plan.flies ? 0.0 : Math.max(0.0, target.getKnownMovement().dot(way.normalize())) * Math.min(plan.ticksInAir, LONGEST_FLEEING);
		return room && this.bot.terrain().isClear(eyes, target.getEyePosition(), 6) ? plan.entry(way.length() + flees) : -1;
	}

	void describe(final BotReport report) {
		if (this.run != null) {
			this.run.describe(report);
		} else if (!this.moves.isEmpty() || !this.last.isEmpty()) {
			report.topic("Taught moves").add(this.moves.isEmpty() ? "none" : String.join(" ", this.moves.keySet()));
			if (this.moves.isEmpty() || this.moves.containsValue(AUTOMATIC)) {
				report.ready("next", this.nextAt);
			}

			this.moves.forEach((name, seconds) -> {
				if (seconds != AUTOMATIC) {
					report.ready(name + " (every " + seconds + " s)", this.record(name).nextAt);
				}
			});
			report.addIf(!this.last.isEmpty(), "last: " + this.last);
		}
	}
}
