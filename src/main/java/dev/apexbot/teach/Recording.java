package dev.apexbot.teach;

import java.util.List;

/** Everything somebody did for a while, tick by tick: a sequence for a fight. Bots adapt it to their opponent. */
public record Recording(List<Frame> frames, List<Act> acts) {
	/** After the last thing they did. */
	private static final int END = 5;

	public double seconds() {
		return this.frames.size() / 20.0;
	}

	/** Without the time it took to type the commands before and after. */
	Recording trimmed() {
		int first = this.acts.stream().filter(act -> act.kind() != Act.Kind.HOLD).mapToInt(Act::tick).findFirst().orElse(this.frames.size());
		int last = this.acts.stream().filter(act -> act.kind() != Act.Kind.HOLD).mapToInt(act -> act.tick() + act.ticks()).max().orElse(-1);
		for (int i = 0; i < this.frames.size(); i++) {
			if (this.frames.get(i).hasKeys()) {
				first = Math.min(first, i);
				last = Math.max(last, i);
			}
		}

		// One more, for the place where it begins
		int from = Math.max(0, first - 1);
		int to = Math.max(from, Math.min(this.frames.size(), last + END + 1));
		int end = Math.max(0, to - from - 1);
		List<Act> moved = this.acts.stream().map(act -> act.at(Math.clamp(act.tick() - from, 0, end))).toList();
		return new Recording(List.copyOf(this.frames.subList(from, to)), moved);
	}
}
