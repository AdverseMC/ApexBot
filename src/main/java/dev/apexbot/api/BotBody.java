package dev.apexbot.api;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** A bot that exists in the world. This is the seam between bot logic and the player emulation behind it. */
public interface BotBody {
	/** The vanilla player object, for reading state and for vanilla calls such as {@code attack}. */
	ServerPlayer player();

	BotControls controls();

	/**
	 * How fast the bot is really moving, in blocks per tick: the velocity its next tick starts with. Not the same as the player
	 * object's, which is what the server knows about it.
	 */
	Vec3 velocity();

	/** Removes the bot from the world, the player list and the scoreboard. Safe to call twice. */
	void despawn(Component reason);

	boolean isSpawned();

	/** Call this if the bot never comes back once it leaves. Then nothing is saved about it, which takes a while. */
	void forgetWhenGone();

	/** Whether what the bot carries (not what it wears) vanishes when it dies, instead of littering the ground. */
	void setItemsVanishOnDeath(boolean vanish);

	/** The bot's own name, which it keeps when it gets a nickname. */
	String name();

	/** For messages: the name everyone sees, and its own if that is a different one. */
	default String label() {
		String shown = this.player().getGameProfile().name();
		return shown.equals(this.name()) ? shown : shown + " (" + this.name() + ")";
	}

	default UUID uuid() {
		return this.player().getUUID();
	}
}
