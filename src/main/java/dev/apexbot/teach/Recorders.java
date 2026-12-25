package dev.apexbot.teach;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Everyone who is being recorded right now. */
public final class Recorders {
	/** A longer sequence would rarely fit a fight from beginning to end. */
	public static final int LONGEST_MOVE = 30 * 20;

	private final Map<UUID, Recorder> running = new HashMap<>();
	private final BiConsumer<Recorder, Recording> onEnd;

	/** @param onEnd gets recordings that ended by themselves: too long, or the person died or left */
	public Recorders(final BiConsumer<Recorder, Recording> onEnd) {
		this.onEnd = onEnd;
	}

	/** Replaces what they were recording. */
	public void start(final ServerPlayer person, final String name, final LivingEntity foe) {
		this.running.put(person.getUUID(), new Recorder(person, name, foe));
	}

	public @Nullable Recorder of(final ServerPlayer person) {
		return this.running.get(person.getUUID());
	}

	/** Whether somebody other than this person is recording a move against them. */
	public boolean isOpponent(final LivingEntity foe, final ServerPlayer except) {
		return this.running.values().stream().anyMatch(recorder -> recorder.foe() == foe && recorder.person() != except);
	}

	/** Ends a recording without {@code onEnd}. */
	public @Nullable Recording stop(final ServerPlayer person) {
		Recorder recorder = this.running.remove(person.getUUID());
		return recorder == null ? null : recorder.finish();
	}

	/** Passes on something a player did, if they are being recorded. */
	public void notice(final Player player, final Consumer<Recorder> what) {
		if (!this.running.isEmpty() && this.running.get(player.getUUID()) instanceof Recorder recorder && recorder.person() == player) {
			what.accept(recorder);
		}
	}

	public void tick() {
		if (this.running.isEmpty()) {
			return;
		}

		for (Recorder recorder : List.copyOf(this.running.values())) {
			boolean goesOn = recorder.canGoOn();
			if (goesOn) {
				recorder.tick();
			}

			if (!goesOn || recorder.ticks() >= LONGEST_MOVE) {
				this.end(recorder);
			}
		}
	}

	public void end(final Recorder recorder) {
		if (this.running.remove(recorder.person().getUUID(), recorder)) {
			this.onEnd.accept(recorder, recorder.finish());
		}
	}

	/** The world closes. */
	public void endAll() {
		List.copyOf(this.running.values()).forEach(this::end);
	}
}
