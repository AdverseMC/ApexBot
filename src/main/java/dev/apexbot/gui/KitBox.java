package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Entry;
import java.util.function.BooleanSupplier;
import net.minecraft.world.item.ItemStack;

/** One kit: its icon and name. */
final class KitBox extends IconBox {
	KitBox(final Entry kit, final BooleanSupplier isSelected, final Runnable selecting) {
		super(kit.title(), icon(kit), isSelected, selecting);
		kit.problem().ifPresent(problem -> this.warn("This kit cannot be used, " + problem));
	}

	static ItemStack icon(final Entry kit) {
		return BigIcon.item(kit.icon(), kit.problem());
	}
}
