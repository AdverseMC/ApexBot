package dev.apexbot.config;

import java.util.Collection;
import org.jspecify.annotations.Nullable;

/** Things of one kind that people have saved under a name, all in the same place. */
public interface Shelf {
	Collection<String> names();

	/** As it is really written, whichever case was typed. Null if there is none. */
	@Nullable String realName(String name);
}
