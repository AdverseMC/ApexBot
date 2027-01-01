package dev.apexbot.build;

import dev.apexbot.api.BotBody;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

/**
 * The boxes of blocks that are shown to somebody: what they have selected, and how much room a build takes. Only they see them.
 * With the mod, their game draws them and is only told when something changes. Without it, they get white dots.
 */
public final class Outlines {
	/** Dots fade, so they have to be drawn again and again. */
	private static final int DOTS_TICKS = 10;
	/** Sooner for a box that moves wherever the player looks. */
	private static final int MOVING_DOTS_TICKS = 5;

	/**
	 * One box.
	 *
	 * @param first empty as long as it is not chosen, as is the other one. At least one of them is
	 * @param isSelection whether it matters which corner is which
	 */
	public record Box(Optional<BlockPos> first, Optional<BlockPos> second, boolean isSelection) {
	}

	private final Predicate<ServerPlayer> hasMod;
	private final BiConsumer<ServerPlayer, List<Box>> sender;
	/** Collected during a tick. */
	private final Map<ServerPlayer, List<Box>> shown = new HashMap<>();
	/** What the games of players with the mod draw right now. Whoever is not in here sees nothing. */
	private final Map<UUID, List<Box>> sent = new HashMap<>();

	/**
	 * @param hasMod whether the game of a player can draw boxes
	 * @param sender tells it all boxes that it should draw from now on
	 */
	public Outlines(final Predicate<ServerPlayer> hasMod, final BiConsumer<ServerPlayer, List<Box>> sender) {
		this.hasMod = hasMod;
		this.sender = sender;
	}

	/** For this tick. What is not shown again in the next one disappears. */
	void show(final ServerPlayer player, final Box box) {
		if (!(player instanceof BotBody)) {
			this.shown.computeIfAbsent(player, key -> new ArrayList<>()).add(box);
		}
	}

	/** After everything for this tick is shown. */
	public void tick(final int now, final PlayerList players) {
		if (this.shown.isEmpty() && this.sent.isEmpty()) {
			return;
		}

		this.sent.keySet().removeIf(id -> {
			ServerPlayer player = players.getPlayer(id);
			if (player != null && this.shown.containsKey(player)) {
				return false;
			}

			if (player != null) {
				this.sender.accept(player, List.of());
			}

			return true;
		});
		this.shown.forEach((player, boxes) -> {
			if (!this.hasMod.test(player)) {
				drawDots(player, boxes, now);
			} else if (!boxes.equals(this.sent.put(player.getUUID(), boxes))) {
				this.sender.accept(player, boxes);
			}
		});
		this.shown.clear();
	}

	private static void drawDots(final ServerPlayer player, final List<Box> boxes, final int now) {
		for (Box box : boxes) {
			if (now % (box.isSelection ? DOTS_TICKS : MOVING_DOTS_TICKS) == 0 && box.first.isPresent() && box.second.isPresent()) {
				Dots.draw(player, Selection.between(player.level(), box.first.get(), box.second.get()));
			}
		}
	}
}
