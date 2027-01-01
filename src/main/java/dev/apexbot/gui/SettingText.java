package dev.apexbot.gui;

import dev.apexbot.config.ConfigEditor;
import dev.apexbot.config.ConfigEditor.Key;
import dev.apexbot.config.ConfigEditor.Place;
import dev.apexbot.config.SettingInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** The words in the {@link ConfigPart}. */
final class SettingText {
	private SettingText() {
	}

	/** Of a combat mode or difficulty. */
	static String name(final String id) {
		return switch (id) {
			case "cpvp" -> "Crystal";
			case "tnt_minecart" -> "TNT minecart";
			case "diamond_smp" -> "Diamond SMP";
			default -> Character.toUpperCase(id.charAt(0)) + id.substring(1).replace('_', ' ');
		};
	}

	private static String name(final Place place) {
		String mode = place.mode().equals(ConfigEditor.ALL) ? "All modes" : name(place.mode());
		return place.difficulty().equals(ConfigEditor.ALL) ? mode : mode + " " + place.difficulty();
	}

	/** What was changed, such as "Sword hard: Attack speed 60". */
	static String describe(final ConfigEditor editor, final Key key, final Optional<String> value) {
		SettingInfo setting = editor.settings().stream().filter(some -> some.name().equals(key.setting())).findFirst().orElseThrow();
		return name(key.place()) + ": " + setting.label() + " " + value.map(text -> word(setting, text)).orElse("back to default");
	}

	/** The paragraphs shown when the mouse is over a setting. */
	static List<Component> tooltip(final ConfigEditor editor, final SettingInfo setting, final Place place, final boolean isWrong) {
		List<Component> lines = new ArrayList<>();
		if (editor.own(setting, place) == null && isMixed(editor.values(setting, place))) {
			boolean needsMode = !setting.isGlobal() && place.mode().equals(ConfigEditor.ALL);
			boolean needsDifficulty = place.difficulty().equals(ConfigEditor.ALL);
			String choose = needsMode && needsDifficulty ? "a mode and difficulty" : needsMode ? "a mode" : "a difficulty";
			lines.add(Component.literal(needsMode || needsDifficulty
				? "Mixed: select " + choose + " at the top to see and change a single value."
				: "Mixed: not all combat modes have the same value."));
			lines.add(warning("Warning: changing it here replaces all the different values with one."));
			lines.add(Component.empty());
		}

		lines.add(gray(setting.explanation() + "."));
		lines.add(gray(setting.effect()));
		if (setting.isDial()) {
			lines.add(gray("25% is as good as easy, 50% medium, 75% hard, 100% extreme."));
		}

		lines.add(Component.empty());
		if (isWrong) {
			lines.add(warning("This has to be " + setting.allowed() + ", so it cannot be applied."));
		} else if (editor.values(setting, place).values().stream().anyMatch(setting::isBeyondSlider)) {
			lines.add(warning("Warning: the normal range is " + setting.sliderRange() + ". Higher numbers are allowed, but may do nothing or make the bot play badly."));
		}

		lines.add(Component.literal("Default: " + describe(setting, editor.defaults(setting, place))));
		Map<Place, String> exceptions = editor.exceptions(setting, place);
		if (!exceptions.isEmpty()) {
			lines.add(Component.literal("Set separately, not changed here: " + exceptions.entrySet().stream()
				.map(entry -> name(entry.getKey()) + " " + word(setting, entry.getValue())).collect(Collectors.joining(", "))));
		}

		return lines;
	}

	static boolean isMixed(final Map<Place, String> values) {
		return values.values().stream().distinct().count() > 1;
	}

	static Component warning(final String text) {
		return Component.literal(text).withStyle(ChatFormatting.RED);
	}

	private static Component gray(final String text) {
		return Component.literal(text).withStyle(ChatFormatting.GRAY);
	}

	private static String word(final SettingInfo setting, final String value) {
		return !setting.isSwitch() ? value : value.equals("true") ? "on" : "off";
	}

	private static String describe(final SettingInfo setting, final Map<Place, String> values) {
		Map<String, Set<String>> byDifficulty = new LinkedHashMap<>();
		values.forEach((place, value) -> byDifficulty.computeIfAbsent(place.difficulty(), level -> new LinkedHashSet<>()).add(value));
		if (!isMixed(values)) {
			String value = values.values().iterator().next();
			return setting.isSwitch() ? word(setting, value) : setting.unit().describe(value);
		} else if (byDifficulty.values().stream().allMatch(same -> same.size() == 1)) {
			return byDifficulty.entrySet().stream().map(entry -> entry.getKey() + " " + word(setting, entry.getValue().iterator().next())).collect(Collectors.joining(", "));
		} else if (setting.isSwitch()) {
			return "on for " + values.entrySet().stream().filter(entry -> entry.getValue().equals("true")).map(entry -> name(entry.getKey())).collect(Collectors.joining(", ")) + ", otherwise off";
		}

		Comparator<String> bySize = Comparator.comparingDouble(Double::parseDouble);
		return values.values().stream().min(bySize).orElseThrow() + " to " + values.values().stream().max(bySize).orElseThrow();
	}
}
