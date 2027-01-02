package dev.apexbot.gui;

import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Contents;
import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.KitPackets.KitList;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** All kits, and what is in the selected one. */
final class KitsPage extends IconsPage<Entry> {
	private static final int COLUMNS = 6;
	/** Between the armor and the other items. */
	private static final int ARMOR_GAP = 4;

	private final MenuButton previewButton = new MenuButton("Preview", 0, this::preview).explain("Shows what is in this kit, and where");
	private final MenuButton editButton = new MenuButton("Edit...", 0, () -> open(new EditKitScreen(this, this.selected()))).explain("Edit this kit");
	/** What is in the selected kit, or the one before until the server has answered. */
	private @Nullable Contents contents;

	KitsPage(final MainScreen screen) {
		super(screen, "Kits", Items.NETHERITE_CHESTPLATE, "+ Create a kit", "Makes a kit from the items in your inventory", 92);
		this.addButtons(new MenuButton("Equip kit", 0, () -> MainMenu.ask(Action.EQUIP, this.selected().name(), "")).explain("Replaces everything in your inventory with this kit").main(() -> true));
		this.addButtons(new MenuButton("Give kit to...", 0, this::give).explain("Gives this kit to players and bots, in place of everything they have"));
		this.addButtons(this.previewButton, this.editButton);
	}

	/** Asks the server for the kits, which calls {@link #show} with them. */
	@Override
	void refresh() {
		if (MainMenu.canAsk()) {
			MainMenu.ask(Action.LIST, "", "");
		} else {
			this.showAll(Optional.of("Kits are kept on the server, and this one does not have the same version of ApexBot."), List.of(), "");
		}
	}

	void show(final KitList list) {
		this.showAll(list.problem(), list.kits(), "There are no kits yet. Take the items you want in one, then create it with the button above.");
		if (this.isKnown()) {
			this.count(list.kits().size(), "kit");
		}
	}

	void show(final Contents now) {
		this.contents = now;
	}

	@Override
	void selectedAgain() {
		Entry kit = this.selected();
		if (kit != null && kit.problem().isEmpty()) {
			MainMenu.ask(Action.PREVIEW, kit.name(), "");
		}
	}

	private boolean hasContents(final Entry kit) {
		return this.contents != null && this.contents.kit().equals(kit.name());
	}

	private void preview() {
		Entry kit = this.selected();
		if (kit != null && this.hasContents(kit)) {
			open(new KitPreviewScreen(this.screen, this.contents));
		}
	}

	private void give() {
		String kit = this.selected().name();
		open(new ChooseWhoScreen(
			this, "Give kit " + this.selected().title() + " to", "Give", "Replaces everything they have with this kit", () -> ChooseWhoScreen.players(player -> true), who -> MainMenu.ask(Action.GIVE, kit, who)
		));
	}

	/** Those the server has told of. */
	List<Entry> kits() {
		return this.entries();
	}

	@Override
	Screen createScreen() {
		return new CreateKitScreen(this);
	}

	@Override
	boolean canUse(final MenuButton button, final Entry kit) {
		return button == this.editButton || super.canUse(button, kit);
	}

	@Override
	String name(final Entry kit) {
		return kit.name();
	}

	@Override
	String title(final Entry kit) {
		return kit.title();
	}

	@Override
	String kind() {
		return "kit";
	}

	@Override
	ItemStack icon(final Entry kit) {
		return KitBox.icon(kit);
	}

	@Override
	boolean isOfWorld(final Entry kit) {
		return kit.isOfWorld();
	}

	@Override
	Optional<String> problem(final Entry kit) {
		return kit.problem();
	}

	@Override
	IconBox box(final Entry kit, final BooleanSupplier isSelected, final Runnable selecting) {
		return new KitBox(kit, isSelected, selecting);
	}

	@Override
	String subtitle(final Entry kit) {
		return "";
	}

	/** Armor and the offhand item in one row, then everything else, as far as there is room. */
	@Override
	void drawDetails(final GuiGraphicsExtractor graphics, final Entry kit, final int x, final int y, final int bottom, final int mouseX, final int mouseY) {
		if (!this.hasContents(kit)) {
			return;
		}

		List<ItemStack> items = this.contents.items();
		for (int slot = KitItems.HELMET; slot >= KitItems.BOOTS; slot--) {
			KitItems.drawSlot(graphics, items.get(slot), x + (KitItems.HELMET - slot) * Style.SLOT_SIZE, y, mouseX, mouseY);
		}

		KitItems.drawSlot(graphics, items.get(KitItems.OFFHAND), x + (COLUMNS - 1) * Style.SLOT_SIZE, y, mouseX, mouseY);
		int top = y + Style.SLOT_SIZE + ARMOR_GAP;
		List<ItemStack> others = IntStream.range(0, KitItems.BOOTS).mapToObj(items::get).filter(item -> !item.isEmpty()).toList();
		int slots = Math.min(Math.ceilDiv(others.size(), COLUMNS), (bottom - top) / Style.SLOT_SIZE) * COLUMNS;
		for (int i = 0; i < slots; i++) {
			int left = x + i % COLUMNS * Style.SLOT_SIZE;
			int slotTop = top + i / COLUMNS * Style.SLOT_SIZE;
			if (i == slots - 1 && others.size() > slots) {
				// The preview has them all
				Style.slot(graphics, left, slotTop, false);
				graphics.centeredText(Minecraft.getInstance().font, "+" + (others.size() - i), left + Style.SLOT_SIZE / 2, slotTop + 5, Style.LILAC);
			} else {
				KitItems.drawSlot(graphics, i < others.size() ? others.get(i) : ItemStack.EMPTY, left, slotTop, mouseX, mouseY);
			}
		}
	}
}
