package dev.apexbot.teach;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** Everyone who is being recorded right now. */
public final class Recorders {
	/** A longer sequence would rarely fit a fight from beginning to end. */
	public static final int LONGEST_MOVE = 30 * 20;

	private final Map<UUID, Recorder> running = new HashMap<>();
	/** Are over, but the person has yet to say in the menu what happens with them. */
	private final Map<UUID, Finished> waiting = new HashMap<>();
	private final BiConsumer<Recorder, Recording> onEnd;

	/** @param recorder says whose it is, and its name */
	public record Finished(Recorder recorder, Recording recording) {
	}

	/** @param onEnd gets recordings that ended by themselves: too long, or the person died or left */
	public Recorders(final BiConsumer<Recorder, Recording> onEnd) {
		this.onEnd = onEnd;
	}

	/**
	 * Replaces what they were recording.
	 *
	 * @param hint shown behind the time while it goes on
	 */
	public void start(final ServerPlayer person, final String name, final LivingEntity foe, final Component hint) {
		this.waiting.remove(person.getUUID());
		this.running.put(person.getUUID(), new Recorder(person, name, foe, hint));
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

	/** Until they decide. If they leave before that, {@code onEnd} gets it. */
	public void keep(final Finished finished) {
		this.waiting.put(finished.recorder().person().getUUID(), finished);
	}

	public @Nullable Finished waiting(final ServerPlayer person) {
		return this.waiting.get(person.getUUID());
	}

	/** They have decided. */
	public void forget(final ServerPlayer person) {
		this.waiting.remove(person.getUUID());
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

	private void end(final Recorder recorder) {
		if (this.running.remove(recorder.person().getUUID(), recorder)) {
			this.onEnd.accept(recorder, recorder.finish());
		}
	}

	/** This person leaves. */
	public void endAll(final ServerPlayer person) {
		if (this.of(person) instanceof Recorder recorder) {
			this.end(recorder);
		}

		if (this.waiting.remove(person.getUUID()) instanceof Finished finished) {
			this.onEnd.accept(finished.recorder(), finished.recording());
		}
	}

	/** The world closes. */
	public void endAll() {
		Stream.concat(this.running.values().stream(), this.waiting.values().stream().map(Finished::recorder)).toList().forEach(recorder -> this.endAll(recorder.person()));
	}
}
