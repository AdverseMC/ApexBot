package dev.apexbot.test;

import static dev.apexbot.test.CombatGameTest.arena;
import static dev.apexbot.test.CombatGameTest.dummy;
import static dev.apexbot.test.CombatGameTest.remove;

import dev.apexbot.ai.ApexBot;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** {@code /invsee}, with a bot looking into another one. The screen itself is checked by {@link InGameTest}. */
public final class InvseeGameTest {
	private static final int HELMET = 36;
	private static final int OFFHAND = 41;
	private static final int VIEWER_HOTBAR = 81;

	private static void look(final ServerPlayer viewer, final String target) {
		MinecraftServer server = viewer.level().getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withLevel(viewer.level()).withEntity(viewer).withPosition(viewer.position()), "invsee " + target);
	}

	/** How many of an item both have together, including what is on the viewer's cursor. */
	private static int total(final Item item, final ServerPlayer viewer, final ServerPlayer target) {
		ItemStack carried = viewer.containerMenu.getCarried();
		return IntStream.of(count(viewer.getInventory(), item), count(target.getInventory(), item), carried.is(item) ? carried.getCount() : 0).sum();
	}

	private static int count(final Inventory inventory, final Item item) {
		return IntStream.rangeClosed(0, Inventory.SLOT_OFFHAND).mapToObj(inventory::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
	}

	@GameTest
	public void showsAndChangesTheRealInventory(final GameTestHelper helper) {
		Vec3 corner = arena(helper, 5500, 10);
		ApexBot viewerBot = dummy(helper, "SeeViewer", corner.add(3.5, 0, 5.5), "sword");
		ApexBot targetBot = dummy(helper, "SeeTarget", corner.add(5.5, 0, 5.5), "sword");
		ServerPlayer viewer = viewerBot.body().player();
		ServerPlayer target = targetBot.body().player();
		Inventory mine = viewer.getInventory();
		Inventory theirs = target.getInventory();
		mine.clearContent();
		theirs.clearContent();
		theirs.setItem(0, new ItemStack(Items.DIAMOND, 10));
		theirs.setItem(9, new ItemStack(Items.EMERALD, 64));
		theirs.setItem(35, new ItemStack(Items.STICK, 5));
		theirs.setItem(39, new ItemStack(Items.IRON_HELMET));
		theirs.setItem(36, new ItemStack(Items.IRON_BOOTS));
		theirs.setItem(Inventory.SLOT_OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));

		look(viewer, "@a");
		look(viewer, "SeeViewer");
		look(viewer, "Nobody123");
		helper.assertTrue(viewer.containerMenu == viewer.inventoryMenu, "opened for a wrong target");
		look(viewer, "seetarget");
		AbstractContainerMenu menu = viewer.containerMenu;
		helper.assertTrue(menu != viewer.inventoryMenu && menu.slots.size() == 90, "not opened");
		helper.assertTrue(menu.getSlot(0).getItem().is(Items.EMERALD) && menu.getSlot(26).getItem().is(Items.STICK) && menu.getSlot(27).getItem().is(Items.DIAMOND), "wrong layout");
		helper.assertTrue(menu.getSlot(HELMET).getItem().is(Items.IRON_HELMET) && menu.getSlot(39).getItem().is(Items.IRON_BOOTS), "armor is in the wrong place");
		helper.assertTrue(menu.getSlot(OFFHAND).getItem().is(Items.TOTEM_OF_UNDYING), "no totem in the offhand");

		// Half a stack onto the cursor, one of them back, the rest into the own inventory
		menu.clicked(27, 1, ContainerInput.PICKUP, viewer);
		helper.assertTrue(menu.getCarried().getCount() == 5 && theirs.getItem(0).getCount() == 5, "right click");
		menu.clicked(1, 1, ContainerInput.PICKUP, viewer);
		helper.assertTrue(theirs.getItem(10).is(Items.DIAMOND) && theirs.getItem(10).getCount() == 1, "put one back");
		menu.clicked(VIEWER_HOTBAR, 0, ContainerInput.PICKUP, viewer);
		helper.assertTrue(mine.getItem(0).getCount() == 4 && menu.getCarried().isEmpty(), "put into the own inventory");
		helper.assertValueEqual(total(Items.DIAMOND, viewer, target), 10, "diamonds");

		// Shift-click both ways, number key, double click
		menu.clicked(0, 0, ContainerInput.QUICK_MOVE, viewer);
		helper.assertTrue(count(mine, Items.EMERALD) == 64 && theirs.getItem(9).isEmpty(), "shift-click out");
		int emeralds = IntStream.range(54, 90).filter(slot -> menu.getSlot(slot).getItem().is(Items.EMERALD)).findFirst().orElseThrow();
		menu.clicked(emeralds, 0, ContainerInput.QUICK_MOVE, viewer);
		helper.assertTrue(count(theirs, Items.EMERALD) == 64 && count(mine, Items.EMERALD) == 0, "shift-click in");
		menu.clicked(OFFHAND, 3, ContainerInput.SWAP, viewer);
		helper.assertTrue(mine.getItem(3).is(Items.TOTEM_OF_UNDYING) && theirs.getItem(Inventory.SLOT_OFFHAND).isEmpty(), "number key");
		menu.clicked(VIEWER_HOTBAR, 0, ContainerInput.PICKUP, viewer);
		menu.clicked(VIEWER_HOTBAR, 0, ContainerInput.PICKUP_ALL, viewer);
		helper.assertValueEqual(menu.getCarried().getCount(), 10, "double click");
		helper.assertValueEqual(total(Items.DIAMOND, viewer, target), 10, "diamonds after the double click");

		// Diamonds are no helmet, and helmets go on one at a time
		menu.clicked(HELMET, 0, ContainerInput.PICKUP, viewer);
		helper.assertTrue(theirs.getItem(39).is(Items.IRON_HELMET) && menu.getCarried().is(Items.DIAMOND), "wears diamonds");
		menu.clicked(5, 0, ContainerInput.PICKUP, viewer);
		menu.clicked(HELMET, 0, ContainerInput.QUICK_MOVE, viewer);
		helper.assertTrue(theirs.getItem(39).isEmpty() && count(mine, Items.IRON_HELMET) == 1, "helmet not taken off");

		// Glass stays where it is, whatever one tries, also in creative mode
		viewer.setGameMode(GameType.CREATIVE);
		for (int slot : new int[] {40, 42, 45, 53}) {
			for (ContainerInput input : new ContainerInput[] {ContainerInput.PICKUP, ContainerInput.QUICK_MOVE, ContainerInput.SWAP, ContainerInput.CLONE, ContainerInput.THROW, ContainerInput.PICKUP_ALL}) {
				menu.clicked(slot, input == ContainerInput.CLONE ? 2 : 1, input, viewer);
			}
		}

		helper.assertTrue(menu.getCarried().isEmpty() && total(Items.STAINED_GLASS_PANE.gray(), viewer, target) == 0, "took the glass");
		helper.assertTrue(menu.getSlot(53).getItem().is(Items.STAINED_GLASS_PANE.gray()) && menu.getSlot(53).getItem().has(DataComponents.CUSTOM_NAME), "glass is gone");
		viewer.setGameMode(GameType.SURVIVAL);

		// The target leaves while something is on the cursor
		menu.clicked(5, 0, ContainerInput.PICKUP, viewer);
		remove(targetBot);
		helper.assertTrue(!menu.stillValid(viewer), "still open for someone who left");
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(viewer.containerMenu == viewer.inventoryMenu, "the screen did not close");
			helper.assertValueEqual(count(mine, Items.DIAMOND), 10, "diamonds from the cursor");
			remove(viewerBot);
			helper.succeed();
		});
	}
}
