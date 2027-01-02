package dev.apexbot.command;

import dev.apexbot.ApexBots;
import dev.apexbot.kit.Kit;
import dev.apexbot.network.PracticePackets;
import dev.apexbot.spawn.PracticeBots.Target;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** What a bot for practising carries, or those that are still to be spawned. These are copies, which count once the screen is closed. */
final class PracticeItemsMenu extends InvseeMenu {
	/** Where somebody has opened it, which decides what happens once it is closed. */
	enum From {
		/** The settings open again, where the player can apply the change. */
		MENU,
		/** The player is told how to apply the change. */
		COMMAND,
		/** The bot has the change at once, as everybody else whose inventory is opened like that. */
		INVSEE
	}

	private final ServerPlayer viewer;
	/** It may be another bot of that name by the time this is closed. */
	private final String id;
	private final From from;
	private final SimpleContainer items;
	private final List<ItemStack> before;

	private PracticeItemsMenu(final int containerId, final Inventory inventory, final ServerPlayer viewer, final String id, final From from, final SimpleContainer items) {
		super(containerId, inventory, items, viewer);
		this.viewer = viewer;
		this.id = id;
		this.from = from;
		this.items = items;
		this.before = copy(items);
	}

	static void open(final ServerPlayer viewer, final Target target, final From from) {
		SimpleContainer items = new SimpleContainer(Kit.SIZE);
		List<ItemStack> now = target.setup().items().items();
		for (int slot = 0; slot < Kit.SIZE; slot++) {
			items.setItem(slot, now.get(slot).copy());
		}

		viewer.openMenu(new SimpleMenuProvider((id, inventory, player) -> new PracticeItemsMenu(id, inventory, viewer, target.id(), from, items), Component.literal(target.label() + ": inventory")));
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
		ApexBots mod = ApexBots.ifRunning();
		Target target = mod == null ? null : mod.practiceBots().find(this.id);
		if (target == null) {
			return;
		}

		List<ItemStack> now = copy(this.items);
		if (!IntStream.range(0, Kit.SIZE).allMatch(slot -> ItemStack.matches(now.get(slot), this.before.get(slot)))) {
			this.save(mod, target, new Kit(now));
		}

		if (this.from == From.MENU && this.viewer.isAlive() && !this.viewer.hasDisconnected() && ServerPlayNetworking.canSend(this.viewer, PracticePackets.Edit.TYPE)) {
			ServerPlayNetworking.send(this.viewer, new PracticePackets.Edit(this.id, PracticeRequests.list(mod)));
		}
	}

	private void save(final ApexBots mod, final Target target, final Kit kit) {
		if (this.from == From.INVSEE && target.bot() != null) {
			ServerPlayer bot = target.bot().body().player();
			kit.giveTo(bot);
			mod.practiceBots().onItemsGiven(bot, kit);
			return;
		}

		mod.practiceBots().change(target, setup -> setup.setItems(kit));
		if (this.from == From.COMMAND && target.isWaiting()) {
			this.viewer.sendSystemMessage(Paint.text("Changed what " + Paint.name(target.label()) + " carries" + PracticeCommand.hint(target), Paint.DONE));
		}
	}
}
