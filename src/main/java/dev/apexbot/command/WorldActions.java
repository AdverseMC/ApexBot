package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.world.Kind;
import dev.apexbot.world.WorldFiles;
import dev.apexbot.world.WorldFiles.Result;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What can be done with everything a world has of its own, for {@link WorldCommand} and for the menu. */
final class WorldActions {
	private static final Logger LOGGER = LoggerFactory.getLogger("apexbot");
	/** With the teams and gamerules. They are always in the world, so they can only be deleted. */
	static final String BOTS = "bots";
	private static final int MAX_NAMES = 5;

	private interface Work {
		Result carryOut(WorldFiles files) throws IOException;
	}

	private WorldActions() {
	}

	static List<String> kinds() {
		return Stream.of(Kind.values()).map(Kind::id).toList();
	}

	static List<String> whatToDelete() {
		return Stream.concat(kinds().stream(), Stream.of(BOTS)).toList();
	}

	/** @param words of {@link #whatToDelete()} */
	private static Set<Kind> read(final String words, final boolean canBeBots) throws CommandSyntaxException {
		Set<Kind> kinds = EnumSet.noneOf(Kind.class);
		for (String word : words.trim().split("\\s+")) {
			Kind kind = Kind.byId(word);
			if (kind != null) {
				kinds.add(kind);
			} else if (!canBeBots || !word.equalsIgnoreCase(BOTS)) {
				throw error("Unknown word " + word + ". Use some of: " + String.join(", ", canBeBots ? whatToDelete() : kinds()));
			}
		}

		return kinds;
	}

	private static Result run(final CommandSourceStack source, final Work work) throws CommandSyntaxException {
		ApexBots mod = ApexBots.of(source.getServer());
		try {
			Result result = work.carryOut(mod.worldFiles());
			mod.worldFilesChanged();
			return result;
		} catch (IOException e) {
			LOGGER.error("Could not change the files of this world", e);
			throw error("Nothing was changed, because something went wrong: " + e.getMessage() + ". The server log has more");
		}
	}

	static Done exportToWorld(final CommandSourceStack source, final String what) throws CommandSyntaxException {
		Set<Kind> kinds = read(what, false);
		Result result = run(source, files -> files.exportToWorld(kinds));
		if (result.changed().isEmpty()) {
			throw error(result.same() == 0 ? "There is nothing to export yet" : "All of that is in this world already");
		}

		return new Done(count(result), "Exported " + describe(result.changed()) + " to this world" + more(result, "in this world"));
	}

	static Done importFromWorld(final CommandSourceStack source, final String what) throws CommandSyntaxException {
		Set<Kind> kinds = read(what, false);
		Result result = run(source, files -> files.importFromWorld(kinds));
		if (result.changed().isEmpty()) {
			throw error(result.same() == 0 ? "This world has nothing of that to import" : "You have all of that already");
		}

		List<String> names = result.renamed();
		String renamed = names.isEmpty() ? "" : ". Names that were taken got a number: " + String.join(", ", names.stream().limit(MAX_NAMES).map(name -> name(name)).toList())
			+ (names.size() > MAX_NAMES ? " and " + (names.size() - MAX_NAMES) + " more" : "");
		return new Done(count(result), "Imported " + describe(result.changed()) + " from this world" + renamed + more(result, "there"));
	}

	static Done delete(final CommandSourceStack source, final String what) throws CommandSyntaxException {
		Set<Kind> kinds = read(what, true);
		boolean isWithBots = Stream.of(what.trim().split("\\s+")).anyMatch(BOTS::equalsIgnoreCase);
		Result result = run(source, files -> files.deleteFromWorld(kinds));
		ApexBots mod = ApexBots.of(source.getServer());
		Path backup = result.backup();
		if (isWithBots) {
			backup = backup == null ? mod.worldFiles().newWorldBackup() : backup;
			if (!mod.startOver(backup)) {
				throw error("The bots, teams and gamerules stay, because they could not be copied to a backup. The server log says why");
			}
		} else if (result.changed().isEmpty()) {
			throw error("This world has nothing of that");
		}

		List<String> parts = new ArrayList<>(parts(result.changed()));
		if (isWithBots) {
			parts.add("all bots, teams and gamerules");
		}

		return new Done(count(result) + (isWithBots ? 1 : 0), "Deleted " + join(parts) + " from this world" + backup(backup));
	}

	private static int count(final Result result) {
		return result.changed().values().stream().mapToInt(Integer::intValue).sum();
	}

	private static List<String> parts(final Map<Kind, Integer> amounts) {
		return amounts.entrySet().stream().map(amount -> amount.getKey().describe(amount.getValue())).toList();
	}

	private static String describe(final Map<Kind, Integer> amounts) {
		return join(parts(amounts));
	}

	/** Such as "3 kits, 1 move and settings". */
	private static String join(final List<String> parts) {
		return parts.size() < 2 ? String.join("", parts) : String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.getLast();
	}

	private static String more(final Result result, final String where) {
		return (result.same() == 0 ? "" : ". " + result.same() + (result.same() == 1 ? " was " : " were ") + where + " already") + backup(result.backup());
	}

	private static String backup(final @Nullable Path backup) {
		return backup == null ? "" : ". The files from before are in config/apexbot/backups, in the folder " + name(backup.getFileName().toString());
	}

	/** For people, such as "3.4 KB". */
	static String size(final long bytes) {
		return bytes < 1024 ? bytes + " B" : bytes < 1024 * 1024 ? String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0) : String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0);
	}
}
