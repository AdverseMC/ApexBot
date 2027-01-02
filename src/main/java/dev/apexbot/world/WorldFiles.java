package dev.apexbot.world;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.apexbot.config.Config;
import dev.apexbot.config.JsonFile;
import dev.apexbot.kit.Kits;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * Copies what somebody has made between their own folder, which is for all worlds, and the folder of this world, so that a map can bring it
 * along. Both look the same. What was replaced or deleted is kept in the own folder, so that no map is shared with it by accident.
 */
public final class WorldFiles {
	private static final String ENDING = ".json";
	private static final String BACKUPS = "backups";
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");
	private static final String PRACTICE = "practice.json";
	private static final String APPRENTICE = "apprentice.json";
	private static final String JUNK = "junk.json";

	private final Path own;
	private final Path world;

	/** @param count for settings 1 if there are any */
	public record Amount(int count, long bytes) {
	}

	/**
	 * What came of it.
	 *
	 * @param changed how many of each kind were copied or deleted. Without those of which there were none
	 * @param same how many were there already, exactly the same
	 * @param renamed the new names of those whose name was taken
	 * @param backup where the files from before are, or null if none were replaced or deleted
	 */
	public record Result(Map<Kind, Integer> changed, int same, List<String> renamed, @Nullable Path backup) {
	}

	/** Two folders with the same layout. Neither has to exist. */
	public WorldFiles(final Path own, final Path world) {
		this.own = own;
		this.world = world;
	}

	public Amount ofWorld(final Kind kind) {
		return amount(this.world, kind);
	}

	public Amount own(final Kind kind) {
		Amount amount = amount(this.own, kind);
		// Without files, they are the defaults, which can be exported too
		return kind == Kind.SETTINGS ? new Amount(1, amount.bytes) : amount;
	}

	/** Whether the world has settings of its own, in the folder of a world. */
	public static boolean hasSettings(final Path world) {
		return amount(world, Kind.SETTINGS).count > 0;
	}

	private static Amount amount(final Path folder, final Kind kind) {
		if (kind == Kind.KITS) {
			JsonObject kits = new JsonFile(folder.resolve("kits.json")).read();
			return new Amount(kits == null ? 0 : kits.size(), size(folder.resolve("kits.json")));
		}

		List<Path> files = kind == Kind.SETTINGS ? Stream.of(Config.FILE, PRACTICE, APPRENTICE, JUNK).map(folder::resolve).filter(Files::exists).toList() : List.copyOf(files(folder, kind).values());
		return new Amount(kind == Kind.SETTINGS ? Math.min(files.size(), 1) : files.size(), files.stream().mapToLong(WorldFiles::size).sum());
	}

	private static long size(final Path file) {
		try {
			return Files.exists(file) ? Files.size(file) : 0L;
		} catch (IOException e) {
			return 0L;
		}
	}

	/** Moves or builds, by their names. */
	private static Map<String, Path> files(final Path folder, final Kind kind) {
		Map<String, Path> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		Path inside = folder.resolve(kind.id());
		if (Files.isDirectory(inside)) {
			try (Stream<Path> files = Files.list(inside)) {
				files.filter(file -> file.getFileName().toString().endsWith(ENDING)).forEach(file -> {
					String name = file.getFileName().toString();
					result.put(name.substring(0, name.length() - ENDING.length()), file);
				});
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}

		return result;
	}

	/** Where files from before go, for something that happens now. */
	private Path newBackup(final String what) {
		Path folder = this.own.resolve(BACKUPS);
		String name = TIME.format(LocalDateTime.now()) + " " + what;
		Path free = folder.resolve(name);
		for (int i = 2; Files.exists(free); i++) {
			free = folder.resolve(name + " " + i);
		}

		return free;
	}

	/** For files of this world. */
	public Path newWorldBackup() {
		// The folder is inside the one of the world
		Path folder = this.world.toAbsolutePath().normalize().getParent();
		return this.newBackup(folder == null || folder.getFileName() == null ? "world" : "world " + folder.getFileName());
	}

	// ---- What can be done ----

	/** Copies one's own into the world. Those of the same name are replaced, and others in the world stay. */
	public Result exportToWorld(final Set<Kind> kinds) throws IOException {
		return this.copy(kinds, this.own, this.world, true, this.newWorldBackup());
	}

	/** Copies those of the world into the own folder. Names that are taken get a number. Only settings replace one's own. */
	public Result importFromWorld(final Set<Kind> kinds) throws IOException {
		return this.copy(kinds, this.world, this.own, false, this.newBackup("own"));
	}

	/** One's own stay. */
	public Result deleteFromWorld(final Set<Kind> kinds) throws IOException {
		Path backup = this.newWorldBackup();
		Map<Kind, Integer> changed = new EnumMap<>(Kind.class);
		try (FileChange change = new FileChange(this.world, backup)) {
			for (Kind kind : kinds) {
				int count = this.ofWorld(kind).count;
				if (kind == Kind.SETTINGS) {
					List.of(Config.FILE, PRACTICE, APPRENTICE, JUNK).forEach(change::delete);
				} else {
					// A damaged file counts as none, but has to go too
					change.delete(iconFile(kind));
					if (kind == Kind.KITS) {
						change.delete("kits.json");
					} else {
						files(this.world, kind).values().forEach(file -> change.delete(kind.id() + "/" + file.getFileName()));
					}
				}

				if (count > 0) {
					changed.put(kind, count);
				}
			}

			return new Result(changed, 0, List.of(), change.carryOut() ? backup : null);
		} catch (UncheckedIOException e) {
			throw e.getCause();
		}
	}

	private static String iconFile(final Kind kind) {
		return switch (kind) {
			case KITS -> "kit_icons.json";
			case MOVES -> "move_icons.json";
			case BUILDS -> "build_icons.json";
			case SETTINGS -> throw new IllegalArgumentException("Settings have no icons");
		};
	}

	/** An empty one if there is no such file. */
	private static JsonObject read(final Path file) throws IOException {
		JsonFile json = new JsonFile(file);
		JsonObject read = json.read();
		if (json.problem() != null) {
			throw new IOException(json.problem());
		}

		return read == null ? new JsonObject() : read;
	}

	/** What has been worked out so far. */
	private static final class Tally {
		private final Map<Kind, Integer> changed = new EnumMap<>(Kind.class);
		private final List<String> renamed = new ArrayList<>();
		private int same;

		private void count(final Kind kind) {
			this.changed.merge(kind, 1, Integer::sum);
		}
	}

	private Result copy(final Set<Kind> kinds, final Path from, final Path to, final boolean isReplacing, final Path backup) throws IOException {
		Tally tally = new Tally();
		try (FileChange change = new FileChange(to, backup)) {
			for (Kind kind : kinds) {
				switch (kind) {
					case KITS -> copyKits(from, to, isReplacing, change, tally);
					case MOVES, BUILDS -> copyFiles(kind, from, to, isReplacing, change, tally);
					case SETTINGS -> {
						if (isReplacing || hasSettings(from)) {
							copySettings(from, to, change, tally);
						}
					}
				}
			}

			return new Result(tally.changed, tally.same, tally.renamed, change.carryOut() ? backup : null);
		} catch (UncheckedIOException e) {
			throw e.getCause();
		}
	}

	private static void copyKits(final Path from, final Path to, final boolean isReplacing, final FileChange change, final Tally tally) throws IOException {
		Map<String, JsonElement> there = new TreeMap<>(Kits.NAME_ORDER);
		there.putAll(read(to.resolve("kits.json")).asMap());
		Icons icons = new Icons(Kind.KITS, from, to, Kits.NAME_ORDER);
		boolean hasChanged = false;
		for (Map.Entry<String, JsonElement> kit : read(from.resolve("kits.json")).asMap().entrySet()) {
			String name = kit.getKey();
			for (int number = 2; !isReplacing && there.containsKey(name) && !there.get(name).equals(kit.getValue()); number++) {
				name = kit.getKey() + "_" + number;
			}

			boolean isSame = kit.getValue().equals(there.get(name));
			if (!isSame) {
				// With the capital letters it has now
				there.remove(name);
				there.put(name, kit.getValue());
				hasChanged = true;
			}

			finish(Kind.KITS, kit.getKey(), name, isSame, isReplacing, icons, tally);
		}

		if (hasChanged) {
			JsonObject json = new JsonObject();
			there.forEach(json::add);
			change.write("kits.json", json);
		}

		icons.write(change);
	}

	private static void copyFiles(final Kind kind, final Path from, final Path to, final boolean isReplacing, final FileChange change, final Tally tally) throws IOException {
		Map<String, Path> there = files(to, kind);
		Icons icons = new Icons(kind, from, to, String.CASE_INSENSITIVE_ORDER);
		for (Map.Entry<String, Path> file : files(from, kind).entrySet()) {
			String name = file.getKey();
			for (int number = 2; !isReplacing && there.containsKey(name) && Files.mismatch(there.get(name), file.getValue()) >= 0; number++) {
				name = file.getKey() + "_" + number;
			}

			Path before = there.get(name);
			boolean isSame = before != null && Files.mismatch(before, file.getValue()) < 0;
			if (!isSame) {
				if (before != null && !before.getFileName().toString().equals(name + ENDING)) {
					change.delete(kind.id() + "/" + before.getFileName());
				}

				change.copy(file.getValue(), kind.id() + "/" + name + ENDING);
				there.put(name, file.getValue());
			}

			finish(kind, file.getKey(), name, isSame, isReplacing, icons, tally);
		}

		icons.write(change);
	}

	private static void finish(final Kind kind, final String original, final String name, final boolean isSame, final boolean isReplacing, final Icons icons, final Tally tally) {
		// The icon that somebody has chosen for what they had already stays
		if (!isSame || isReplacing) {
			icons.copy(original, name);
		}

		if (isSame) {
			tally.same++;
		} else {
			tally.count(kind);
			if (!name.equals(original)) {
				tally.renamed.add(name);
			}
		}
	}

	/** Also those that were never changed, because then the defaults belong to the map. */
	private static void copySettings(final Path from, final Path to, final FileChange change, final Tally tally) throws IOException {
		JsonObject before = read(to.resolve(Config.FILE));
		JsonElement tuning = read(from.resolve(Config.FILE)).get(Config.TUNING);
		// Everything else in it is about the computer, and is none of the other's business
		JsonObject after = before.deepCopy();
		after.add(Config.TUNING, tuning instanceof JsonObject ? tuning : new JsonObject());
		boolean hasChanged = replace(to, Config.FILE, after, change);
		hasChanged |= replace(to, PRACTICE, read(from.resolve(PRACTICE)), change);
		hasChanged |= replace(to, APPRENTICE, read(from.resolve(APPRENTICE)), change);
		hasChanged |= replace(to, JUNK, read(from.resolve(JUNK)), change);
		if (hasChanged) {
			tally.count(Kind.SETTINGS);
		} else {
			tally.same++;
		}
	}

	private static boolean replace(final Path folder, final String file, final JsonObject json, final FileChange change) throws IOException {
		if (Files.exists(folder.resolve(file)) && read(folder.resolve(file)).equals(json)) {
			return false;
		}

		change.write(file, json);
		return true;
	}

	/** The icons of one kind, on both sides. */
	private static final class Icons {
		private final String file;
		private final Map<String, JsonElement> from;
		private final Map<String, JsonElement> to;
		private final Map<String, JsonElement> before;

		Icons(final Kind kind, final Path from, final Path to, final Comparator<String> order) throws IOException {
			this.file = iconFile(kind);
			this.from = new TreeMap<>(order);
			this.from.putAll(read(from.resolve(this.file)).asMap());
			this.before = read(to.resolve(this.file)).asMap();
			this.to = new TreeMap<>(order);
			this.to.putAll(this.before);
		}

		private void copy(final String original, final String name) {
			this.to.remove(name);
			if (this.from.get(original) instanceof JsonPrimitive icon) {
				this.to.put(name, icon);
			}
		}

		private void write(final FileChange change) throws IOException {
			if (!this.to.equals(this.before)) {
				JsonObject json = new JsonObject();
				this.to.forEach(json::add);
				change.write(this.file, json);
			}
		}
	}
}
