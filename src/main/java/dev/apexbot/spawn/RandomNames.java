package dev.apexbot.spawn;

import java.util.List;
import net.minecraft.util.RandomSource;

/**
 * Names such as players choose. Mojang does not hand out random accounts, but nearly every pair of short words has been
 * taken by someone, so most of these exist.
 */
final class RandomNames {
	private static final int MAX_LENGTH = 16;
	private static final List<String> FIRST = List.of(
		"Ancient", "Angry", "Arctic", "Atomic", "Black", "Blue", "Brave", "Bright", "Calm", "Clever", "Cosmic", "Crazy", "Crimson", "Crystal", "Dark",
		"Dusty", "Electric", "Epic", "Fast", "Fierce", "Fire", "Frosty", "Frozen", "Funky", "Ghostly", "Golden", "Grand", "Green", "Happy", "Hidden",
		"Ice", "Iron", "Jolly", "Lazy", "Little", "Lone", "Lost", "Lucky", "Lunar", "Mad", "Magic", "Mega", "Mighty", "Misty", "Mystic", "Neon",
		"Night", "Noble", "Pixel", "Proud", "Purple", "Quick", "Quiet", "Rapid", "Red", "Rocky", "Royal", "Rusty", "Shadow", "Shiny", "Silent",
		"Silver", "Sleepy", "Sly", "Sneaky", "Snowy", "Solar", "Sonic", "Speedy", "Spicy", "Steel", "Stormy", "Super", "Swift", "Thunder", "Tiny",
		"Toxic", "Turbo", "Ultra", "White", "Wild", "Wise", "Young"
	);
	private static final List<String> SECOND = List.of(
		"Archer", "Badger", "Bandit", "Bear", "Beast", "Blade", "Bolt", "Builder", "Castle", "Cat", "Cobra", "Comet", "Crafter", "Creeper", "Crow",
		"Dragon", "Duck", "Eagle", "Falcon", "Fish", "Flame", "Fox", "Frog", "Gamer", "Ghost", "Giant", "Goat", "Golem", "Hawk", "Hero", "Hunter",
		"Jaguar", "King", "Knight", "Koala", "Lion", "Llama", "Lynx", "Miner", "Monkey", "Moon", "Moose", "Ninja", "Otter", "Owl", "Panda",
		"Panther", "Penguin", "Phoenix", "Pickle", "Pilot", "Pirate", "Potato", "Rabbit", "Ranger", "Raven", "Rider", "Robot", "Samurai", "Shark",
		"Sniper", "Spider", "Squid", "Star", "Storm", "Tiger", "Titan", "Turtle", "Viking", "Viper", "Waffle", "Warrior", "Whale", "Wizard", "Wolf",
		"Yeti", "Zombie"
	);

	private RandomNames() {
	}

	static String next(final RandomSource random) {
		while (true) {
			String first = random.nextInt(5) == 0 ? pick(SECOND, random) : pick(FIRST, random);
			String name = first + pick(SECOND, random) + (random.nextInt(10) == 0 ? String.valueOf(1 + random.nextInt(99)) : "");
			if (name.length() <= MAX_LENGTH) {
				return name;
			}
		}
	}

	private static String pick(final List<String> words, final RandomSource random) {
		return words.get(random.nextInt(words.size()));
	}
}
