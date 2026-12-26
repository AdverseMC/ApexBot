package dev.apexbot.health;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * Everyone's health below their name. This is vanilla's own scoreboard, as if set up with {@code /scoreboard}, so clients
 * need nothing, and vanilla keeps the numbers up to date.
 */
public final class HealthDisplay {
	private static final String OBJECTIVE = "apexbot_health";

	private final MinecraftServer server;
	private boolean on = true;

	public HealthDisplay(final MinecraftServer server) {
		this.server = server;
	}

	public boolean isOn() {
		return this.on;
	}

	/** What the world was saved with. Takes effect with {@link #start}. */
	public void load(final boolean on) {
		this.on = on;
	}

	/** Leaves the place below the names to whatever a map or another mod already shows there. */
	public void start() {
		Scoreboard scoreboard = this.server.getScoreboard();
		if (!this.on) {
			this.removeObjective();
		} else if (scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME) == null || this.isShown()) {
			this.show();
		}
	}

	public void set(final boolean on) {
		this.on = on;
		if (on) {
			this.show();
			return;
		}

		if (this.isShown()) {
			this.server.getScoreboard().setDisplayObjective(DisplaySlot.BELOW_NAME, null);
		}

		this.removeObjective();
	}

	/** Also true for one that somebody made with vanilla's commands. */
	private boolean isShown() {
		Objective shown = this.server.getScoreboard().getDisplayObjective(DisplaySlot.BELOW_NAME);
		return shown != null && shown.getCriteria() == ObjectiveCriteria.HEALTH;
	}

	private void show() {
		if (!this.isShown()) {
			Scoreboard scoreboard = this.server.getScoreboard();
			this.removeObjective();
			Component heart = Component.literal("\u2764").withStyle(ChatFormatting.RED);
			Objective objective = scoreboard.addObjective(OBJECTIVE, ObjectiveCriteria.HEALTH, heart, ObjectiveCriteria.HEALTH.getDefaultRenderType(), false, null);
			scoreboard.setDisplayObjective(DisplaySlot.BELOW_NAME, objective);
		}

		this.server.getPlayerList().getPlayers().forEach(HealthDisplay::update);
	}

	/** For as long as the mod is off. Does not change what {@link #isOn} says. */
	public void hide() {
		this.removeObjective();
	}

	private void removeObjective() {
		Objective objective = this.server.getScoreboard().getObjective(OBJECTIVE);
		if (objective != null) {
			this.server.getScoreboard().removeObjective(objective);
		}
	}

	/** Vanilla only does this when the health changes. Until then, a new objective or a new name would show 0. */
	public static void update(final ServerPlayer player) {
		int health = Mth.ceil(player.getHealth() + player.getAbsorptionAmount());
		player.level().getScoreboard().forAllObjectives(ObjectiveCriteria.HEALTH, player, score -> score.set(health));
	}
}
