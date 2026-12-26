package dev.apexbot.config;

import com.google.gson.JsonObject;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns {@link Options} into {@link Tuning}, for one combat mode. The steps are what {@code profiles.json} has for it, from the slowest
 * to the hardest difficulty, evenly spread from 0 to 100. A {@link Dial} between two steps gets numbers between theirs. So all the
 * numbers it moves always fit together, and a difficulty at its own position plays exactly as its profile says.
 */
final class Ladder {
	/** The step at 0. It is not a difficulty. */
	static final String SLOWEST = "slowest";
	/** How far above the health to take a totem at a bot has to recover before it puts the totem away. */
	private static final int RECOVERY = 4;

	private final List<String> levels;
	private final List<JsonObject> profiles;
	private final List<Tuning> steps;

	/** @param profiles by difficulty, starting with {@link #SLOWEST} */
	Ladder(final String mode, final JsonObject profiles) {
		this.levels = List.copyOf(profiles.keySet());
		this.profiles = this.levels.stream().map(profiles::getAsJsonObject).toList();
		if (!this.levels.getFirst().equals(SLOWEST)) {
			throw new IllegalStateException("In the mod's own profiles, " + mode + " does not start with " + SLOWEST);
		}

		List<String> mistakes = new ArrayList<>();
		this.steps = this.profiles.stream().map(profile -> read(profile, mode, mistakes)).toList();
		if (!mistakes.isEmpty()) {
			throw new IllegalStateException("Wrong in the mod's own profiles: " + mistakes);
		}
	}

	private static Tuning read(final JsonObject profile, final String mode, final List<String> mistakes) {
		Tuning tuning = new Tuning();
		Settings.apply(tuning, profile, mode, mistakes);
		return tuning;
	}

	List<String> difficulties() {
		return this.levels.subList(1, this.levels.size());
	}

	/** The options that change nothing about this difficulty. */
	Options defaults(final String difficulty) {
		int step = this.levels.indexOf(difficulty);
		Options options = new Options();
		for (Field option : Options.class.getFields()) {
			if (option.isAnnotationPresent(Dial.class)) {
				Settings.set(option, options, 100.0 * step / (this.steps.size() - 1));
			} else if (option.getType() == boolean.class) {
				Settings.set(option, options, Settings.get(tuningField(option.getName()), this.steps.get(step)));
			} else {
				Settings.set(option, options, number(tuningField(option.getName()), this.steps.get(step)) * scale(option));
			}
		}

		return options;
	}

	/** The numbers for a bot of this difficulty with these options. */
	Tuning tune(final String difficulty, final Options options) {
		Tuning tuning = read(this.profiles.get(this.levels.indexOf(difficulty)), difficulty, new ArrayList<>());
		Map<Field, Double> positions = new HashMap<>();
		for (Field option : Options.class.getFields()) {
			Dial dial = option.getAnnotation(Dial.class);
			if (dial != null) {
				for (String name : dial.value()) {
					positions.merge(tuningField(name), number(option, options), Math::max);
				}
			} else if (option.getType() == boolean.class) {
				Settings.set(tuningField(option.getName()), tuning, Settings.get(option, options));
			} else {
				Settings.set(tuningField(option.getName()), tuning, number(option, options) / scale(option));
			}
		}

		positions.forEach((field, position) -> this.move(field, tuning, position / 100.0 * (this.steps.size() - 1)));
		// Otherwise it would put the totem away and take it again all the time
		tuning.recExitHp = Math.max(tuning.recExitHp, tuning.totemHp + RECOVERY);
		return tuning;
	}

	/** @param position 0 is the first step, 1 the second, and 1.5 halfway between that and the third */
	private void move(final Field field, final Tuning tuning, final double position) {
		int below = Math.min((int)position, this.steps.size() - 1);
		if (field.getType() == boolean.class) {
			Settings.set(field, tuning, Settings.get(field, this.steps.get(below)));
			return;
		}

		double from = number(field, this.steps.get(below));
		double to = number(field, this.steps.get(Math.min(below + 1, this.steps.size() - 1)));
		Settings.set(field, tuning, from + (to - from) * (position - below));
	}

	private static double scale(final Field option) {
		return option.getAnnotation(Setting.class).unit() == Unit.PERCENT ? 100.0 : 1.0;
	}

	private static double number(final Field field, final Object owner) {
		return ((Number)Settings.get(field, owner)).doubleValue();
	}

	private static Field tuningField(final String name) {
		try {
			return Tuning.class.getField(name);
		} catch (NoSuchFieldException e) {
			throw new IllegalStateException("An option is for a number that does not exist", e);
		}
	}
}
