package dev.apexbot.command;

import static dev.apexbot.text.Paint.name;

import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.config.Gamerule;
import dev.apexbot.config.Gamerules;
import dev.apexbot.team.BotTeams;
import java.util.Objects;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.jspecify.annotations.Nullable;

/**
 * Whose gamerules are meant: those of a team, of a bot, or with neither, those for all. What a bot does not have itself comes from its
 * team, and what that does not have from those for all. Friendly fire is special, because Minecraft's own teams carry it out.
 */
record GameruleScope(ApexBots mod, @Nullable PlayerTeam team, @Nullable ApexBot bot) {
	static GameruleScope all(final ApexBots mod) {
		return new GameruleScope(mod, null, null);
	}

	static GameruleScope of(final ApexBots mod, final PlayerTeam team) {
		return new GameruleScope(mod, team, null);
	}

	static GameruleScope of(final ApexBots mod, final ApexBot bot) {
		return new GameruleScope(mod, null, bot);
	}

	private Gamerules rules() {
		return this.bot != null ? this.bot.rules() : this.team != null ? this.mod.teams().rules(this.team) : this.mod.manager().globalRules();
	}

	private boolean isFriendlyFire(final Gamerule rule) {
		return this.team != null && rule.isForTeams();
	}

	/** Whether the rule means anything here. */
	boolean has(final Gamerule rule) {
		return this.bot == null || !rule.isForTeams();
	}

	/** Whether it was set here, and not somewhere above. For all bots, whether it is not the default. */
	boolean isSet(final Gamerule rule) {
		if (this.bot == null && this.team == null) {
			return !Objects.equals(this.get(rule), rule.defaultValue());
		}

		return this.isFriendlyFire(rule) ? this.mod.teams().ownFriendlyFire(this.team) != null : this.rules().isSet(rule);
	}

	/** What counts here, wherever it comes from. Null means automatic. */
	@Nullable Boolean get(final Gamerule rule) {
		return this.isFriendlyFire(rule) ? (Boolean)this.team.isAllowFriendlyFire() : this.rules().get(rule);
	}

	void set(final Gamerule rule, final @Nullable Boolean value) {
		if (this.isFriendlyFire(rule)) {
			this.mod.teams().setFriendlyFire(this.team, value);
		} else {
			this.rules().set(rule, value);
		}
	}

	/** Back to what is above, or to the default. */
	void reset(final Gamerule rule) {
		if (this.isFriendlyFire(rule)) {
			this.mod.teams().setFriendlyFire(this.team, null);
		} else {
			this.rules().reset(rule);
		}
	}

	void resetAll() {
		this.rules().reset();
		if (this.team != null) {
			this.mod.teams().setFriendlyFire(this.team, null);
		}
	}

	/** What would count if it was not set here. Null means automatic. */
	@Nullable Boolean inherited(final Gamerule rule) {
		if (this.bot != null && BotTeams.of(this.bot.body().player()) instanceof Team its) {
			return this.mod.teams().rules(its).get(rule);
		}

		return this.bot == null && this.team == null ? rule.defaultValue() : this.mod.manager().globalRules().get(rule);
	}

	/** Where a rule that is not set here comes from. Empty for the default. */
	String origin(final Gamerule rule) {
		if (this.bot != null && BotTeams.of(this.bot.body().player()) instanceof Team its && this.mod.teams().rules(its).isSet(rule)) {
			return "team " + BotTeams.displayName(its);
		}

		return this.bot == null && this.team == null ? "" : rule.isForTeams() ? "all teams" : "all bots";
	}

	/** For the end of a message. */
	String where() {
		return this.bot != null ? " for " + name(this.bot.label()) : this.team != null ? " for team " + name(BotTeams.displayName(this.team)) : "";
	}
}
