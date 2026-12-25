package dev.apexbot.api;

/** A bot could not be created. The message is meant to be shown to the person who asked for it. */
public class BotSpawnException extends Exception {
	private static final long serialVersionUID = 1L;

	public BotSpawnException(final String message) {
		super(message);
	}
}
