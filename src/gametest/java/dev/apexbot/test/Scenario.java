package dev.apexbot.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** One thing for a real player and a bot to do side by side: a course to do it on, and which keys to press when. */
final class Scenario {
	/** East, along the course. */
	static final float FORWARD = -90.0F;

	final String name;
	final List<Step> steps = new ArrayList<>();
	/** Blocks of difference to accept. Zero means identical apart from floating point rounding. */
	double tolerance = 1.0E-6;
	/** Ticks in which sprinting, ground contact and so on may differ. */
	int stateMismatches;
	double startHeight;
	Consumer<Course> build = course -> {
	};
	Consumer<ServerPlayer> prepare = player -> {
	};

	Scenario(final String name) {
		this.name = name;
	}

	Scenario course(final Consumer<Course> build) {
		this.build = build;
		return this;
	}

	Scenario prepare(final Consumer<ServerPlayer> prepare) {
		this.prepare = prepare;
		return this;
	}

	Scenario startHeight(final double height) {
		this.startHeight = height;
		return this;
	}

	Scenario stateMismatches(final int ticks) {
		this.stateMismatches = ticks;
		return this;
	}

	Scenario tolerance(final double blocks) {
		this.tolerance = blocks;
		return this;
	}

	/** Holds these keys for a while. Names: forward back left right jump sneak sprint. */
	Scenario hold(final int ticks, final String keys, final float yaw, final float pitch) {
		this.steps.add(new Step(ticks, keys, yaw, pitch, null, false));
		return this;
	}

	Scenario hold(final int ticks, final String keys) {
		return this.hold(ticks, keys, FORWARD, 0.0F);
	}

	/** Does something to the player on the server, right before the next step. */
	Scenario then(final Action action) {
		this.steps.add(new Step(0, "", 0.0F, 0.0F, action, false));
		return this;
	}

	/** Left-clicks the other bot, which has to be close already. */
	Scenario attack() {
		this.steps.add(new Step(0, "", 0.0F, 0.0F, null, true));
		return this;
	}

	@FunctionalInterface
	interface Action {
		void run(ServerPlayer victim, ServerPlayer attacker);
	}

	record Step(int ticks, String keys, float yaw, float pitch, Action action, boolean attack) {
		Input input() {
			Set<String> held = this.keys.isEmpty() ? Set.of() : Set.of(this.keys.split(" "));
			return new Input(
				held.contains("forward"), held.contains("back"), held.contains("left"), held.contains("right"),
				held.contains("jump"), held.contains("sneak"), held.contains("sprint")
			);
		}
	}

	/** Places blocks relative to the start: x along the course, y above the floor, z to the right. */
	record Course(ServerLevel level, BlockPos start) {
		static final int LENGTH = 40;
		static final int HALF_WIDTH = 5;
		static final int HEIGHT = 34;

		void set(final int x, final int y, final int z, final BlockState state) {
			this.level.setBlock(this.start.offset(x, y, z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}

		void fill(final int x0, final int y0, final int z0, final int x1, final int y1, final int z1, final BlockState state) {
			for (int x = x0; x <= x1; x++) {
				for (int y = y0; y <= y1; y++) {
					for (int z = z0; z <= z1; z++) {
						this.set(x, y, z, state);
					}
				}
			}
		}

		void fill(final int x0, final int y0, final int z0, final int x1, final int y1, final int z1, final Block block) {
			this.fill(x0, y0, z0, x1, y1, z1, block.defaultBlockState());
		}

		void floor(final Block block) {
			this.fill(-5, -1, -HALF_WIDTH, LENGTH, -1, HALF_WIDTH, block);
		}

		void reset() {
			this.fill(-5, 0, -HALF_WIDTH, LENGTH, HEIGHT, HALF_WIDTH, Blocks.AIR);
			this.fill(-5, -3, -HALF_WIDTH, LENGTH, -1, HALF_WIDTH, Blocks.STONE);
		}
	}
}
