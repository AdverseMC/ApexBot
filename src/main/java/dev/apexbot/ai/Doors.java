package dev.apexbot.ai;

import dev.apexbot.ai.nav.Navigator;
import dev.apexbot.config.Gamerule;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Opens doors and gates that the way leads through. {@code PathFinder} decides whether it does. They stay open. */
final class Doors {
	private static final double REACH = 3.5;

	private final ApexBot bot;
	private final Footwork footwork;

	Doors(final ApexBot bot) {
		this.bot = bot;
		this.footwork = new Footwork(bot);
	}

	/** Call this after everything else has pressed its keys. It only looks at the door and clicks, and the bot keeps walking. */
	void tick() {
		Navigator navigator = this.bot.navigator();
		if (!this.bot.rule(Gamerule.DOORS) || this.bot.controls().busy() || this.bot.player().isUsingItem() || !this.isWalking() || !navigator.isUpToDate(this.bot.now())) {
			return;
		}

		BlockPos door = navigator.closedDoorAhead(this.bot.terrain());
		if (door == null) {
			return;
		}

		Level level = this.bot.player().level();
		Vec3 middle = level.getBlockState(door).getShape(level, door).bounds().getCenter().add(Vec3.atLowerCornerOf(door));
		if (!this.bot.player().getEyePosition().closerThan(middle, REACH)) {
			return;
		}

		this.bot.lookAt(middle);
		this.footwork.walk(navigator.waypoint().subtract(this.bot.position()), this.bot.keys().jump());
		if (this.bot.controls().crosshair() instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(door) && this.bot.mayOpen(door)) {
			this.bot.controls().useOn(door, hit.getDirection());
		}
	}

	private boolean isWalking() {
		return this.bot.keys().forward() || this.bot.keys().backward() || this.bot.keys().left() || this.bot.keys().right();
	}
}