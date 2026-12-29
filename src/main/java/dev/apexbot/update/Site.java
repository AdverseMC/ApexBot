package dev.apexbot.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A website that has the mod.
 *
 * @param page for players
 * @param api answers with all versions, for the mod
 * @param reader finds those that are finished, and made for a Minecraft version
 */
public record Site(String name, URI page, URI api, Reader reader) {
	private static final String GITHUB = "AdverseMC/ApexBot";
	/** The last part of the address of the mod's page on Modrinth. As long as it is empty, Modrinth is not asked, and there is no button for it. */
	private static final String MODRINTH = "";

	/** Turns what a website answers into releases. */
	interface Reader {
		List<Release> read(JsonArray answer, String minecraft, URI page);
	}

	/** Players download from the first one that has the newest version. */
	public static List<Site> all(final String minecraft) {
		List<Site> sites = new ArrayList<>();
		if (!MODRINTH.isEmpty()) {
			sites.add(modrinth(URI.create("https://modrinth.com/mod/" + MODRINTH), "https://api.modrinth.com/v2/project/" + MODRINTH, minecraft));
		}

		sites.add(gitHub(URI.create("https://github.com/" + GITHUB), "https://api.github.com/repos/" + GITHUB));
		return sites;
	}

	public static URI bugReports() {
		return URI.create("https://github.com/" + GITHUB + "/issues");
	}

	static Site gitHub(final URI page, final String api) {
		return new Site("GitHub", page, URI.create(api + "/releases?per_page=30"), Site::readGitHub);
	}

	static Site modrinth(final URI page, final String api, final String minecraft) {
		String query = "?loaders=" + list("fabric") + "&game_versions=" + list(minecraft);
		return new Site("Modrinth", page, URI.create(api + "/version" + query), Site::readModrinth);
	}

	private static String list(final String only) {
		return URLEncoder.encode("[\"" + only + "\"]", StandardCharsets.UTF_8);
	}

	/** Which Minecraft version a jar is for is only in its name. */
	private static List<Release> readGitHub(final JsonArray answer, final String minecraft, final URI page) {
		return objects(answer)
			.filter(release -> !release.get("draft").getAsBoolean() && !release.get("prerelease").getAsBoolean())
			.filter(release -> objects(release.getAsJsonArray("assets")).anyMatch(file -> file.get("name").getAsString().endsWith("+mc" + minecraft + ".jar")))
			.map(release -> new Release(text(release, "tag_name").replaceFirst("^v", ""), text(release, "body"), URI.create(page + "/releases")))
			.toList();
	}

	private static List<Release> readModrinth(final JsonArray answer, final String minecraft, final URI page) {
		return objects(answer)
			.filter(version -> text(version, "version_type").equals("release"))
			.filter(version -> StreamSupport.stream(version.getAsJsonArray("game_versions").spliterator(), false).anyMatch(game -> game.getAsString().equals(minecraft)))
			.map(version -> new Release(text(version, "version_number").replaceFirst("^v", ""), text(version, "changelog"), URI.create(page + "/versions")))
			.toList();
	}

	private static Stream<JsonObject> objects(final JsonArray array) {
		return StreamSupport.stream(array.spliterator(), false).map(JsonElement::getAsJsonObject);
	}

	/** Empty if there is none. */
	private static String text(final JsonObject object, final String key) {
		JsonElement value = object.get(key);
		return value == null || value.isJsonNull() ? "" : value.getAsString();
	}
}
