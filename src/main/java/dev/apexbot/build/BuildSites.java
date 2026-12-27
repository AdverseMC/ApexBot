package dev.apexbot.build;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import org.jspecify.annotations.Nullable;

/** Everywhere that something is being built right now. */
public final class BuildSites {
	private static final int CHECK_TICKS = 20;

	private final Supplier<Stream<BuildSite>> workers;
	private final List<BuildSite> sites = new ArrayList<>();

	/** @param workers for each bot that is building, where it does */
	public BuildSites(final Supplier<Stream<BuildSite>> workers) {
		this.workers = workers;
	}

	public void add(final BuildSite site) {
		this.sites.add(site);
	}

	/** So that nothing stays in memory after somebody has told all of its builders to stop. */
	public void tick(final int now) {
		if (now % CHECK_TICKS == 0 && !this.sites.isEmpty()) {
			this.all();
		}
	}

	/** Those that have builders, or will have some in a moment. */
	public List<BuildSite> all() {
		List<BuildSite> working = this.workers.get().distinct().toList();
		this.sites.removeIf(site -> site.isOver() || !working.contains(site) && !site.isExpectingBuilders());
		return List.copyOf(this.sites);
	}

	/** Those of one build, whichever case was typed. */
	public List<BuildSite> of(final String build) {
		return this.all().stream().filter(site -> site.name().equalsIgnoreCase(build)).toList();
	}

	/** Where the same build is being built in the same way in the same place, or null. More bots can help there. */
	public @Nullable BuildSite find(final String build, final Rotation turn, final ServerLevel level, final BlockPos center) {
		return this.of(build).stream().filter(site -> site.turn() == turn && site.level() == level && site.center().equals(center)).findFirst().orElse(null);
	}

	/** Null if it is finished, or has never been. */
	public @Nullable BuildSite get(final int id) {
		return this.all().stream().filter(site -> site.id() == id).findFirst().orElse(null);
	}

	/** How many bots are building there. */
	public int builders(final BuildSite site) {
		return (int)this.workers.get().filter(site::equals).count();
	}
}
