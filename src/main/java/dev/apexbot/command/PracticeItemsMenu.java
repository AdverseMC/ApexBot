package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.Practice;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** What the bot of a practice carries, whether it is in the world or not. These are copies, which the bot gets once the screen is closed. */
final class PracticeItemsMenu extends InvseeMenu {
	private final Practice practice;
	private final SimpleContainer items;
	private final List<ItemStack> before;

	private PracticeItemsMenu(final int containerId, final Inventory viewer, final ServerPlayer person, final Practice practice, final SimpleContainer items) {
		super(containerId, viewer, items, person);
		this.practice = practice;
		this.items = items;
		this.before = copy(items);
	}

	static void open(final ServerPlayer viewer, final Practice practice) {
		SimpleContainer items = new SimpleContainer(Kit.SIZE);
		List<ItemStack> now = ApexBots.of(viewer.level().getServer()).practices().of(practice).items().items();
		for (int slot = 0; slot < Kit.SIZE; slot++) {
			items.setItem(slot, now.get(slot).copy());
		}

		viewer.openMenu(new SimpleMenuProvider((id, inventory, player) -> new PracticeItemsMenu(id, inventory, viewer, practice, items), Component.literal(practice.botName() + "'s inventory")));
	}

	private static List<ItemStack> copy(final SimpleContainer items) {
		return IntStream.range(0, Kit.SIZE).mapToObj(slot -> items.getItem(slot).copy()).toList();
	}

	@Override
	public boolean stillValid(final Player player) {
		return true;
	}

	@Override
	public void removed(final Player player) {
		super.removed(player);
		List<ItemStack> now = copy(this.items);
		boolean isSame = IntStream.range(0, Kit.SIZE).allMatch(slot -> ItemStack.matches(now.get(slot), this.before.get(slot)));
		ApexBots mod = ApexBots.ifRunning();
		if (!isSame && mod != null) {
			mod.practices().setItems(this.practice, new Kit(now));
		}
	}
}
