package dev.apexbot.gui;

import dev.apexbot.network.GamerulePackets.RuleState;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Which rules the player has changed but not applied. */
final class RuleEdits {
	/** Whether all rules are reset first. */
	private boolean isReset;
	/** The new values, by the names of the rules. */
	private final Map<String, Optional<Boolean>> values = new LinkedHashMap<>();

	private RuleState before(final RuleState state) {
		return this.isReset ? state.reset() : state;
	}

	/** Changing it back to what it was is no edit. @param state what the server says */
	void set(final RuleState state, final Optional<Boolean> value) {
		if (value.equals(this.before(state).value())) {
			this.values.remove(state.rule());
		} else {
			this.values.put(state.rule(), value);
		}
	}

	/** @param isAnythingSet whether the server has something to reset */
	void resetAll(final boolean isAnythingSet) {
		this.isReset = isAnythingSet;
		this.values.clear();
	}

	void clear() {
		this.resetAll(false);
	}

	/** What to show instead of what the server says. */
	RuleState edit(final RuleState state) {
		Optional<Boolean> value = this.values.get(state.rule());
		return value == null ? this.before(state) : state.with(value);
	}

	boolean isReset() {
		return this.isReset;
	}

	Map<String, Optional<Boolean>> values() {
		return this.values;
	}
}
