package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Entry;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** One kit on the {@link KitsPage}: its icon and name. */
final class KitBox extends IconBox {
	static final int HEIGHT = 52;

	/** @param editing null for a box without dots */
	KitBox(final Entry kit, final Runnable opening, final @Nullable Runnable editing) {
		super(HEIGHT, kit.name(), icon(kit), opening, "Edit this kit", editing);
		kit.problem().ifPresent(problem -> this.warn("This kit cannot be used, " + problem));
	}

	static ItemStack icon(final Entry kit) {
		return BigIcon.item(kit.icon(), kit.problem());
	}
}