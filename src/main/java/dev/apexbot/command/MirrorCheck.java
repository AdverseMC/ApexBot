package dev.apexbot.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.FakePlayersMod;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /bot verify}: spawns a bot next to you that copies your keys and view direction for 15 seconds, then
 * compares what each of you managed. Works against any real client, including over the internet.
 *
 * <p>Your own numbers arrive in network packets, so expect small timing noise. The exact, tick-by-tick comparison is
 * the automated test in {@code src/gametest}.
 */
public final class MirrorCheck {
	private static final int DURATION = 15 * 20;
	/** Long enough that one packet arriving a tick early or late hardly changes the measured speed. */
	private static final int SPEED_TICKS = 2 * 20;
	private static final List<MirrorCheck> RUNNING = new ArrayList<>();

	private final ServerPlayer real;
	private final BotBody bot;
	private final Measurement realResult;
	private final Measurement botResult;
	private boolean realWasOnGround;
	private int ticks;

	private MirrorCheck(final ServerPlayer real, final BotBody bot) {
		this.real = real;
		this.bot = bot;
		this.realResult = new Measurement(real);
		this.botResult = new Measurement(bot.player());
	}

	static int start(final CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		Vec3 side = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F).scale(3.0);
		try {
			BotBody bot = FakePlayersMod.bodies(source.getServer())
				.spawn(BotSpawnRequest.of("Mirror" + player.getId(), player.level(), player.position().add(side), player.getYRot(), player.getXRot()));
			ApexBots.of(source.getServer()).manager().spawned(bot, false);
			RUNNING.add(new MirrorCheck(player, bot));
		} catch (BotSpawnException e) {
			throw CommandText.error(e.getMessage());
		}

		player.sendSystemMessage(Component.literal("On flat ground, sprint in a line for 3 seconds, then stand still and jump, then sneak. The bot copies you for 15 seconds."));
		return 1;
	}

	public static void tickAll(final MinecraftServer server) {
		Iterator<MirrorCheck> iterator = RUNNING.iterator();
		while (iterator.hasNext()) {
			MirrorCheck check = iterator.next();
			if (check.real.level().getServer() != server || check.tick()) {
				iterator.remove();
			}
		}
	}

	private boolean tick() {
		if (this.real.hasDisconnected() || !this.bot.isSpawned()) {
			this.bot.despawn(Component.literal("Check cancelled"));
			return true;
		}

		// A quick tap on the jump key can start and end between two server ticks, so also look at the player's feet
		boolean leftGround = this.realWasOnGround && !this.real.onGround() && this.real.getY() > this.realResult.groundY;
		this.realWasOnGround = this.real.onGround();
		Input input = this.real.getLastClientInput();
		this.bot
			.controls()
			.setInput(new Input(input.forward(), input.backward(), input.left(), input.right(), input.jump() || leftGround, input.shift(), input.sprint()));
		this.bot.controls().look(this.real.getYRot(), this.real.getXRot());
		this.realResult.tick();
		this.botResult.tick();
		if (++this.ticks < DURATION) {
			return false;
		}

		this.report("Standing width", this.realResult.standingWidth, this.botResult.standingWidth, 0.0);
		this.report("Standing height", this.realResult.standingHeight, this.botResult.standingHeight, 0.0);
		this.report("Sneaking height", this.realResult.sneakingHeight, this.botResult.sneakingHeight, 0.0);
		this.report("Jump height", this.realResult.jumpHeight, this.botResult.jumpHeight, 0.01);
		this.report("Ticks in the air", this.realResult.airTicks, this.botResult.airTicks, 1.0);
		this.report("Top speed (blocks/s)", this.realResult.topSpeed, this.botResult.topSpeed, 0.2);
		this.bot.despawn(Component.literal("Check finished"));
		return true;
	}

	private void report(final String label, final double expected, final double actual, final double tolerance) {
		boolean ok = Math.abs(expected - actual) <= tolerance;
		String line = String.format(Locale.ROOT, "%s: you %.4f, bot %.4f - %s", label, expected, actual, ok ? "match" : "DIFFERENT");
		this.real.sendSystemMessage(Component.literal(line).withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED));
	}

	private static final class Measurement {
		private final ServerPlayer player;
		private final Deque<Vec3> recentPositions = new ArrayDeque<>();
		private double groundY;
		private int currentAirTicks;
		private double standingWidth;
		private double standingHeight;
		private double sneakingHeight;
		private double jumpHeight;
		private double airTicks;
		private double topSpeed;

		Measurement(final ServerPlayer player) {
			this.player = player;
			this.groundY = player.getY();
		}

		void tick() {
			if (this.player.isCrouching()) {
				this.sneakingHeight = this.player.getBbHeight();
			} else {
				this.standingWidth = this.player.getBbWidth();
				this.standingHeight = this.player.getBbHeight();
			}

			if (this.player.onGround()) {
				this.groundY = this.player.getY();
				this.currentAirTicks = 0;
			} else {
				this.jumpHeight = Math.max(this.jumpHeight, this.player.getY() - this.groundY);
				this.airTicks = Math.max(this.airTicks, ++this.currentAirTicks);
			}

			this.recentPositions.addLast(this.player.position());
			if (this.recentPositions.size() > SPEED_TICKS) {
				this.topSpeed = Math.max(this.topSpeed, this.player.position().subtract(this.recentPositions.removeFirst()).horizontalDistance() * 20.0 / SPEED_TICKS);
			}
		}
	}
}
