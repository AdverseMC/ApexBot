package dev.apexbot.crowd;

import dev.apexbot.api.BotBody;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Finds whoever is closest without looking at everyone. Minecraft asks for that hundreds of times per tick, for every place where a monster could appear.
 *
 * <p>Goes by where everyone was when this was made, so make a new one every tick.
 */
public final class NearestPlayers {
	private static final int GROUP_SIZE = 16;

	private final List<Group> groups;
	private @Nullable Set<ServerPlayer> withoutNeighbours;

	/** Everyone in the same square, and the smallest box around them. */
	private static final class Group {
		private final List<ServerPlayer> players = new ArrayList<>();
		private double minX = Double.MAX_VALUE;
		private double minY = Double.MAX_VALUE;
		private double minZ = Double.MAX_VALUE;
		private double maxX = -Double.MAX_VALUE;
		private double maxY = -Double.MAX_VALUE;
		private double maxZ = -Double.MAX_VALUE;

		private void add(final ServerPlayer player) {
			this.players.add(player);
			this.minX = Math.min(this.minX, player.getX());
			this.minY = Math.min(this.minY, player.getY());
			this.minZ = Math.min(this.minZ, player.getZ());
			this.maxX = Math.max(this.maxX, player.getX());
			this.maxY = Math.max(this.maxY, player.getY());
			this.maxZ = Math.max(this.maxZ, player.getZ());
		}

		/** Nobody in here is closer than this. */
		private double distanceToSqr(final double x, final double y, final double z) {
			double xd = Math.max(0.0, Math.max(this.minX - x, x - this.maxX));
			double yd = Math.max(0.0, Math.max(this.minY - y, y - this.maxY));
			double zd = Math.max(0.0, Math.max(this.minZ - z, z - this.maxZ));
			return xd * xd + yd * yd + zd * zd;
		}
	}

	public NearestPlayers(final List<ServerPlayer> players) {
		Long2ObjectOpenHashMap<Group> squares = new Long2ObjectOpenHashMap<>();
		for (ServerPlayer player : players) {
			long square = (long)Mth.floor(player.getX() / GROUP_SIZE) << 32 | Mth.floor(player.getZ() / GROUP_SIZE) & 0xFFFFFFFFL;
			squares.computeIfAbsent(square, key -> new Group()).add(player);
		}

		this.groups = new ArrayList<>(squares.values());
	}

	/**
	 * @param range only somebody closer than that, or negative for any distance
	 * @param condition null for anybody
	 */
	public @Nullable ServerPlayer find(final double x, final double y, final double z, final double range, final @Nullable Predicate<? super ServerPlayer> condition) {
		List<ServerPlayer> found = this.find(x, y, z, range, 1, condition == null ? player -> true : condition);
		return found.isEmpty() ? null : found.getFirst();
	}

	/** Up to that many, the closest first. */
	public List<ServerPlayer> find(final double x, final double y, final double z, final double range, final int count, final Predicate<? super ServerPlayer> condition) {
		Search search = new Search(x, y, z, count, range < 0.0 ? Double.MAX_VALUE : range * range, condition);
		// Whoever is closest is most likely in the closest group, and then there is no need to look at most of the others
		Group first = null;
		double closest = Double.MAX_VALUE;
		for (Group group : this.groups) {
			double distance = group.distanceToSqr(x, y, z);
			if (distance < closest) {
				closest = distance;
				first = group;
			}
		}

		if (first != null) {
			search.lookAt(first);
			for (Group group : this.groups) {
				if (group != first) {
					search.lookAt(group);
				}
			}
		}

		return search.found;
	}

	/** All real players, but only one bot of each group. Spectators do not stand for anybody. */
	public Set<ServerPlayer> withoutNeighbours() {
		if (this.withoutNeighbours == null) {
			this.withoutNeighbours = new HashSet<>();
			for (Group group : this.groups) {
				boolean hasBot = false;
				for (ServerPlayer player : group.players) {
					boolean isBot = player instanceof BotBody && !player.isSpectator();
					if (!isBot || !hasBot) {
						this.withoutNeighbours.add(player);
					}

					hasBot |= isBot;
				}
			}
		}

		return this.withoutNeighbours;
	}

	private static final class Search {
		private final double x;
		private final double y;
		private final double z;
		private final int count;
		private final Predicate<? super ServerPlayer> condition;
		private final List<ServerPlayer> found = new ArrayList<>();
		private final double[] distances;
		/** Only somebody closer than this is still of interest. */
		private double limit;

		private Search(final double x, final double y, final double z, final int count, final double limit, final Predicate<? super ServerPlayer> condition) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.count = count;
			this.limit = limit;
			this.condition = condition;
			this.distances = new double[count];
		}

		private void lookAt(final Group group) {
			if (group.distanceToSqr(this.x, this.y, this.z) >= this.limit) {
				return;
			}

			for (ServerPlayer player : group.players) {
				double distance = player.distanceToSqr(this.x, this.y, this.z);
				if (distance < this.limit && this.condition.test(player)) {
					this.add(player, distance);
				}
			}
		}

		private void add(final ServerPlayer player, final double distance) {
			if (this.found.size() == this.count) {
				this.found.removeLast();
			}

			int at = this.found.size();
			while (at > 0 && this.distances[at - 1] > distance) {
				this.distances[at] = this.distances[at - 1];
				at--;
			}

			this.distances[at] = distance;
			this.found.add(at, player);
			if (this.found.size() == this.count) {
				this.limit = this.distances[this.count - 1];
			}
		}
	}
}