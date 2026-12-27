package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.selector.EntitySelectorParser;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Lists of players as the commands accept them: names, selectors, and exclusions.
 * {@code Steve Alex} is those two, {@code @a !Steve} everyone but Steve, and so is {@code !Steve} alone.
 */
final class PlayerList {
	private static final Pattern UUID_PATTERN = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

	private PlayerList() {
	}

	/** Splits at spaces, but not inside the brackets of a selector. */
	static List<String> split(final String text) {
		List<String> words = new ArrayList<>();
		StringBuilder word = new StringBuilder();
		int depth = 0;
		for (char c : (text + " ").toCharArray()) {
			depth += c == '[' || c == '{' ? 1 : c == ']' || c == '}' ? -1 : 0;
			if (c != ' ' || depth > 0) {
				word.append(c);
			} else if (!word.isEmpty()) {
				words.add(word.toString());
				word.setLength(0);
			}
		}

		if (!word.isEmpty()) {
			words.add(word.toString().trim());
		}

		return words;
	}

	/**
	 * Fails if a name is misspelled, so that nobody is included by accident.
	 *
	 * @param everyone who exclusions are taken from if nobody is named
	 */
	static List<Entity> resolve(final CommandSourceStack source, final List<String> words, final Collection<? extends Entity> everyone)
		throws CommandSyntaxException {
		return resolve(words, everyone, word -> find(source, word));
	}

	/** What one word of a list stands for, without the exclamation mark. */
	interface Finder {
		Collection<? extends Entity> find(String word) throws CommandSyntaxException;
	}

	static List<Entity> resolve(final List<String> words, final Collection<? extends Entity> everyone, final Finder finder) throws CommandSyntaxException {
		Set<Entity> included = new LinkedHashSet<>();
		Set<Entity> excluded = new HashSet<>();
		boolean named = false;
		for (String word : words) {
			if (word.startsWith("!")) {
				excluded.addAll(finder.find(word.substring(1)));
			} else {
				named = true;
				included.addAll(finder.find(word));
			}
		}

		List<Entity> result = new ArrayList<>(named ? included : everyone);
		result.removeAll(excluded);
		if (result.isEmpty()) {
			throw error("That leaves nobody");
		}

		return result;
	}

	/** One name, selector or UUID. */
	static Collection<? extends Entity> find(final CommandSourceStack source, final String word) throws CommandSyntaxException {
		if (word.startsWith("@")) {
			StringReader reader = new StringReader(word);
			Collection<? extends Entity> found = new EntitySelectorParser(reader, true).parse().findEntities(source);
			if (reader.canRead()) {
				throw error("Cannot read the selector " + word);
			}

			return found;
		}

		// With nicknames, several can have the same
		List<ServerPlayer> players = ApexBots.of(source.getServer()).nicknames().named(word);
		if (!players.isEmpty()) {
			return players;
		}

		Entity player = null;
		if (UUID_PATTERN.matcher(word).matches()) {
			player = source.getLevel().getEntityInAnyDimension(UUID.fromString(word));
		}

		if (player == null) {
			throw error("There is no player named " + word + " online");
		}

		return List.of(player);
	}
}
