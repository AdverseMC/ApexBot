package dev.apexbot.test;

import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotControls;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/** What a player does, one after the other. The player is a bot without a will of its own, whose keys and mouse this uses. */
final class Script {
	private record Step(Runnable everyTick, BooleanSupplier isOver) {
	}

	final ServerPlayer player;
	private final BotControls controls;
	private final Vec3 start;
	private final List<Step> steps = new ArrayList<>();
	private int at;
	private int ticks;

	Script(final ApexBot actor) {
		this.player = actor.body().player();
		this.controls = actor.body().controls();
		this.start = Vec3.atLowerCornerOf(this.player.blockPosition());
	}

	Script until(final BooleanSupplier isOver, final Runnable everyTick) {
		this.steps.add(new Step(everyTick, isOver));
		return this;
	}

	/** Once, and in the next tick goes on. */
	Script now(final Runnable what) {
		return this.until(() -> true, what);
	}

	Script keys(final String keys, final int howLong) {
		return this.until(() -> this.ticks >= howLong, () -> this.press(keys));
	}

	void press(final String keys) {
		Set<String> held = Set.of(keys.split(" "));
		this.controls.setInput(
			new Input(
				held.contains("forward"), held.contains("back"), held.contains("left"), held.contains("right"), held.contains("jump"), held.contains("sneak"),
				held.contains("sprint")
			)
		);
	}

	Script pause(final int howLong) {
		return this.keys("none", howLong);
	}

	Script look(final float yaw, final float pitch) {
		return this.now(() -> this.controls.look(yaw, pitch));
	}

	/** Clicks on a point, measured from the corner of the block they started on. */
	Script use(final int slot, final double x, final double y, final double z) {
		return this.now(() -> {
			this.controls.selectSlot(slot);
			this.controls.lookAt(this.start.add(x, y, z));
			this.controls.use();
		}).pause(4);
	}

	/** Wherever it is: an idle bot sorts its hotbar. */
	void hold(final Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (this.player.getInventory().getItem(slot).is(item)) {
				this.controls.selectSlot(slot);
			}
		}
	}

	Script use(final int slot) {
		return this.now(() -> {
			this.controls.selectSlot(slot);
			this.controls.use();
		});
	}

	Script dig(final int slot, final int howLong) {
		return this.until(() -> this.ticks >= howLong, () -> {
			this.controls.selectSlot(slot);
			this.controls.holdAttack(this.ticks < howLong);
		});
	}

	BotControls controls() {
		return this.controls;
	}

	BlockPos startBlock() {
		return BlockPos.containing(this.start);
	}

	boolean isOver() {
		return this.at >= this.steps.size();
	}

	void play(final GameTestHelper helper) {
		helper.onEachTick(() -> {
			if (!this.isOver()) {
				Step step = this.steps.get(this.at);
				this.ticks++;
				step.everyTick.run();
				if (step.isOver.getAsBoolean()) {
					this.at++;
					this.ticks = 0;
				}
			}
		});
	}
}
