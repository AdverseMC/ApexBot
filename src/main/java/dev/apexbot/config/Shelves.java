package dev.apexbot.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What people have saved for all their worlds, and what comes with this world, so that a map can bring its own. If both have something of
 * the same name, the name alone means the one of the world, because the command blocks of a map count on that. The other one is then called
 * {@code own.name}.
 */
public final class Shelves<S extends Shelf> {
	public static final String OWN = "own.";

	private final S own;
	private final @Nullable S world;

	/** Where something is, or would be. @param name what it is called there */
	public record Spot<S>(S shelf, String name) {
	}

	/** @param world null if there is no world */
	public Shelves(final S own, final @Nullable S world) {
		this.own = own;
		this.world = world;
	}

	/** Without what is in front of it if the world has one of the same name. */
	public static String bare(final String name) {
		return isMarked(name) ? name.substring(OWN.length()) : name;
	}

	private static boolean isMarked(final String name) {
		return name.regionMatches(true, 0, OWN, 0, OWN.length());
	}

	/** In a world without anything of its own, this is a name like any other. */
	private String nameOnOwn(final String name) {
		boolean isLiteral = !isMarked(name) || this.own.realName(name) != null;
		return isLiteral || this.own.realName(bare(name)) == null && (this.world == null || this.world.names().isEmpty()) ? name : bare(name);
	}

	/** If there is none, that is where a new one of this name belongs. */
	public Spot<S> find(final String name) {
		String inWorld = this.world == null ? null : this.world.realName(name);
		if (inWorld != null) {
			return new Spot<>(this.world, inWorld);
		}

		String wanted = this.nameOnOwn(name);
		String real = this.own.realName(wanted);
		return new Spot<>(this.own, real == null ? wanted : real);
	}

	public boolean contains(final String name) {
		Spot<S> spot = this.find(name);
		return spot.shelf.realName(spot.name) != null;
	}

	public boolean isInWorld(final String name) {
		return this.world != null && this.world.realName(name) != null;
	}

	/** What something of one's own is called here. */
	private String fullName(final String ownName) {
		return this.isInWorld(ownName) ? OWN + ownName : ownName;
	}

	/** Those of the world first. */
	public List<String> names() {
		Collection<String> ofWorld = this.world == null ? List.of() : this.world.names();
		if (ofWorld.isEmpty()) {
			return List.copyOf(this.own.names());
		}

		List<String> names = new ArrayList<>(ofWorld);
		this.own.names().forEach(name -> names.add(this.fullName(name)));
		return names;
	}

	/** As it is in {@link #names()}, whichever way it was typed. What does not exist stays as it is. */
	public String listedName(final String name) {
		Spot<S> spot = this.find(name);
		return !this.contains(name) ? name : spot.shelf == this.world ? spot.name : this.fullName(spot.name);
	}

	/** Whether it is one's own, and the world has one of the same name. */
	private boolean isOwnOfTwo(final String name) {
		String listed = this.listedName(name);
		return isMarked(listed) && this.isInWorld(bare(listed));
	}

	/** What people call it, if it is clear which one is meant. */
	public String title(final String name) {
		return this.isOwnOfTwo(name) ? bare(name) : name;
	}

	/**
	 * For messages that say which one is meant, so that nobody changes a map by accident without noticing.
	 *
	 * @param kind such as "kit". Empty to leave it out
	 * @param shown the {@link #title} as it is to be written
	 * @return such as "kit sword of this world", "your own kit sword", or only "kit sword" if there is one in no world
	 */
	public String describe(final String kind, final String name, final String shown) {
		return (this.isOwnOfTwo(name) ? "your own " : "") + (kind.isEmpty() ? "" : kind + " ") + shown + (this.isInWorld(name) ? " of this world" : "");
	}

	/** What a new one is called here. New ones are always one's own. */
	public String newName(final String name) {
		return this.fullName(this.nameOnOwn(name));
	}

	/** What something is called here once it has another name. It stays where it is. */
	public String renamed(final String name, final String newName) {
		return this.isInWorld(name) ? bare(newName) : this.newName(newName);
	}

	/** The same as {@link #renamed}, but what it is then called on its shelf. */
	public String nameOnShelf(final Spot<S> spot, final String newName) {
		return spot.shelf == this.world ? newName : this.nameOnOwn(newName);
	}
}
