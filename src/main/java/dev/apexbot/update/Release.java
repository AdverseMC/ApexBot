package dev.apexbot.update;

import java.net.URI;

/**
 * A published version of the mod.
 *
 * @param version only the number, such as 0.1.2
 * @param changelog as it was written for the website, in Markdown
 * @param page where players can download it
 */
public record Release(String version, String changelog, URI page) {
}
