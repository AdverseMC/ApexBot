package dev.apexbot.command;

/**
 * What came of a command, or of a click in the menu.
 *
 * @param count what the command returns, such as how many bots it was about
 * @param text what to tell the player
 */
record Done(int count, String text) {
}