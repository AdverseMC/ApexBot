package dev.apexbot.config;

/** Settings for the mod as a whole, as opposed to how a bot fights. */
public final class ServerSettings {
	@Group("Server")
	@Setting(label = "Enable ApexBot", value = "Whether the mod does anything at all. To turn it on again without Mod Menu, change this in config.json and use /reload",
		effect = "Off: no bots and none of the commands, until it is on again.")
	public boolean enabled = true;
	@Setting(label = "Look up skins", value = "Gives new bots the skin of the account with their name, which sends the name to Mojang",
		effect = "Off: default skins, and nothing is sent.")
	public boolean lookUpSkins = true;
	@Setting(label = "Hide crowds on locator bar", value = "Takes the dots of bots off everyone's locator bar while there are more than 50 bots. Real players keep theirs",
		effect = "Off: a dot for every bot, which costs FPS in large fights.")
	public boolean hideCrowdsOnLocatorBar = true;
	@Setting(label = "Pathfinding budget per tick", value = "How many positions all bots together may check per tick to find their way", slider = 50000, min = 100,
		effect = "Lower: less lag, but bots in crowds react later.")
	public int pathNodesPerTick = 6000;
	@Setting(label = "Time between looks for targets", value = "How often a bot checks which target is nearest", slider = 100, min = 1, max = 200, unit = Unit.TICKS,
		effect = "Lower: notices closer targets sooner, for a little more lag.")
	public int lookAroundTicks = 5;
	@Setting(label = "Time between saves", value = "How often teams, gamerules and bots are saved", slider = 6000, min = 1, max = 72000, unit = Unit.TICKS,
		effect = "A crash loses at most this much. Higher: saves less often.")
	public int saveInterval = 100;
	@Setting(label = "Log what bots do", value = "Writes to the log whenever a bot starts doing something else. Only for finding problems",
		effect = "On: many lines per second in a fight.")
	public boolean logBotStates = false;
}
