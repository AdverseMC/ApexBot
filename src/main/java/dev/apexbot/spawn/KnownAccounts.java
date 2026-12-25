package dev.apexbot.spawn;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.authlib.properties.Property;
import dev.apexbot.config.JsonFile;
import dev.apexbot.network.SkinLookup.Account;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * Accounts from earlier crowds, skins included, in a file. Bots with these can be spawned at once, without asking Mojang,
 * and even without internet.
 */
public final class KnownAccounts {
	private static final int MAX = 1000;

	private final JsonFile file;
	/** By name in lower case, oldest first. Null until it is needed. */
	private Map<String, Account> accounts;
	private boolean changed;
	/** One after the other, because they write the same file. */
	private CompletableFuture<Void> saving = CompletableFuture.completedFuture(null);

	public KnownAccounts(final Path path) {
		this.file = new JsonFile(path);
	}

	private Map<String, Account> accounts() {
		if (this.accounts == null) {
			this.saving.join();
			this.accounts = new LinkedHashMap<>();
			JsonObject json = this.file.read();
			if (json != null) {
				json.asMap().forEach((name, skin) -> {
					Property property = read(skin);
					if (property != null && name.matches("[A-Za-z0-9_]{1,16}")) {
						this.accounts.put(name.toLowerCase(Locale.ROOT), new Account(name, Optional.of(property)));
					}
				});
			}
		}

		return this.accounts;
	}

	private static Property read(final JsonElement skin) {
		if (skin instanceof JsonArray parts && parts.size() == 2 && parts.asList().stream().allMatch(JsonElement::isJsonPrimitive)) {
			return new Property("textures", parts.get(0).getAsString(), parts.get(1).getAsString());
		}

		return null;
	}

	/**
	 * Random ones for a crowd of that size. The more there are to choose from, the larger their share. The rest of the crowd should
	 * be new, so that it is not always the same names.
	 */
	List<Account> pick(final int count, final Predicate<String> isFree) {
		List<Account> free = new ArrayList<>(this.accounts().values().stream().filter(account -> isFree.test(account.name())).toList());
		Collections.shuffle(free, new Random());
		return free.subList(0, (int)((long)count * free.size() / (free.size() + count)));
	}

	void add(final Account account) {
		if (account.skin().isEmpty() || !account.skin().get().hasSignature()) {
			return;
		}

		Map<String, Account> all = this.accounts();
		if (!account.equals(all.put(account.name().toLowerCase(Locale.ROOT), account))) {
			this.changed = true;
		}

		Iterator<Account> oldest = all.values().iterator();
		while (all.size() > MAX) {
			oldest.next();
			oldest.remove();
		}
	}

	/** In the background. */
	void save() {
		if (!this.changed) {
			return;
		}

		this.changed = false;
		JsonObject json = new JsonObject();
		this.accounts().values().forEach(account -> account.skin().ifPresent(skin -> {
			JsonArray parts = new JsonArray();
			parts.add(skin.value());
			parts.add(skin.signature());
			json.add(account.name(), parts);
		}));
		this.saving = this.saving.thenRunAsync(() -> this.file.write(json));
	}
}
