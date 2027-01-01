package dev.apexbot.gui;

import dev.apexbot.build.Selections;
import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Tool;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** How the menu looks and what is drawn over the game, which is only on this computer, and the item to select builds with, which is kept on the server. */
final class CustomizePart extends SettingsPart {
	private static final String TOOL = "Tool: ";

	private final RowList list = new RowList(BoxRow.HEIGHT + WidgetRow.GAP);
	/** As they are here, applied or not. */
	private MenuSize size = MenuSize.chosen();
	private boolean isAnimated = Glide.isOn();
	private final Set<Extra> extras = EnumSet.noneOf(Extra.class);
	/** The item that was chosen but not applied. */
	private @Nullable Item newTool;
	private Item knownTool = Items.AIR;

	private final Map<MenuSize, ChoiceButton> sizeButtons = new EnumMap<>(MenuSize.class);
	private final ToggleBox animationsBox = new ToggleBox(Items.FEATHER, "Animations", "Things move smoothly", "Whether things in this menu move smoothly, or change at once", () -> {
		this.isAnimated = !this.isAnimated;
		this.display();
	});
	private final Map<Extra, ToggleBox> extraBoxes = new EnumMap<>(Extra.class);
	private final MenuButton toolButton = new MenuButton("Change...", 58, () -> BoxesPage.open(new IconScreen(this.screen, "Tool to select builds with", this::chooseTool)));
	private final Shape sizeBox;
	private final Shape toolBox;
	/** Without a world, there is no server to ask, only the file. */
	private final @Nullable Selections file = Minecraft.getInstance().level == null ? new Selections(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("build_tool.json")) : null;

	CustomizePart(final SettingsScreen screen) {
		super(screen, "Customize");
		// From small to big
		for (MenuSize some : List.of(MenuSize.SMALLER, MenuSize.SAME, MenuSize.BIGGER)) {
			String text = some == MenuSize.SAME ? "Same" : some.label;
			this.sizeButtons.put(some, new ChoiceButton(text, Minecraft.getInstance().font.width(text) + 8, "", () -> {
				this.size = some;
				this.display();
			}));
		}

		for (Extra extra : Extra.values()) {
			this.extraBoxes.put(extra, this.extraBox(extra));
		}

		ItemStack comparator = MenuItems.of(Items.COMPARATOR);
		List<ChoiceButton> sizes = List.of(this.sizeButtons.get(MenuSize.SMALLER), this.sizeButtons.get(MenuSize.SAME), this.sizeButtons.get(MenuSize.BIGGER));
		this.sizeBox = box((graphics, x, y, width, height) -> Style.entry(graphics, x, y, width - BoxRow.width(sizes), comparator, "Size", "Of this menu", false));
		this.toolBox = box((graphics, x, y, width, height) -> {
			ItemStack tool = MenuItems.of(this.newTool == null ? this.knownTool : this.newTool);
			Style.entry(graphics, x, y, width - BoxRow.width(List.of(this.toolButton)), tool, "Tool", tool.isEmpty() ? "To select builds with" : tool.getHoverName().getString(), false);
		});
		// Until it is known
		this.toolButton.active = false;

		List<BoxRow> rows = new ArrayList<>(List.of(new BoxRow(this.sizeBox, sizes), new BoxRow(this.animationsBox, List.of()), new BoxRow(this.toolBox, List.of(this.toolButton))));
		this.extraBoxes.values().forEach(extra -> rows.add(new BoxRow(extra, List.of())));
		this.list.show(rows, CommonComponents.EMPTY);
		this.discardEdits();
	}

	private static Shape box(final Shape.Drawing drawing) {
		Shape box = new Shape((graphics, x, y, width, height) -> {
			Style.panel(graphics, x, y, width, height);
			drawing.draw(graphics, x, y, width, height);
		});
		box.setSize(0, BoxRow.HEIGHT);
		return box;
	}

	private ToggleBox extraBox(final Extra extra) {
		boolean isFree = extra.otherMod().isEmpty();
		ToggleBox box = new ToggleBox(
			extra.icon, extra.label, isFree ? extra.text : "You have " + extra.otherMod(), extra.explanation + (isFree ? "" : "\n\nYou have the mod " + extra.otherMod() + ", which already does this."),
			() -> {
				if (!this.extras.remove(extra)) {
					this.extras.add(extra);
				}

				this.display();
			}
		);
		box.active = isFree;
		return box;
	}

	@Override
	DrawnList list() {
		return this.list;
	}

	@Override
	public List<String> edits() {
		List<String> all = new ArrayList<>();
		if (this.size != MenuSize.chosen()) {
			all.add("Size: " + this.size.label);
		}

		if (this.isAnimated != Glide.isOn()) {
			all.add("Animations: " + onOrOff(this.isAnimated));
		}

		Arrays.stream(Extra.values()).filter(this::isEdited).map(extra -> extra.label + ": " + onOrOff(this.extras.contains(extra))).forEach(all::add);
		if (this.newTool != null) {
			all.add(TOOL + MenuItems.of(this.newTool).getHoverName().getString());
		}

		return all;
	}

	private static String onOrOff(final boolean isOn) {
		return isOn ? "On" : "Off";
	}

	private boolean isEdited(final Extra extra) {
		return this.extras.contains(extra) != extra.isOn();
	}

	@Override
	public void applyEdits() {
		if (this.isAnimated != Glide.isOn()) {
			Glide.toggle();
		}

		Arrays.stream(Extra.values()).filter(this::isEdited).forEach(Extra::toggle);
		if (this.newTool != null) {
			this.applyTool(this.newTool);
			this.knownTool = this.newTool;
			this.newTool = null;
		}

		if (this.size != MenuSize.chosen()) {
			MenuSize.choose(this.size);
		}

		this.display();
	}

	private void applyTool(final Item tool) {
		if (this.file != null) {
			this.file.setTool(tool);
		} else {
			MainMenu.ask(new Ask(Action.SET_TOOL, "", BuiltInRegistries.ITEM.getKey(tool).toString()));
		}
	}

	@Override
	public void discardEdits() {
		this.size = MenuSize.chosen();
		this.isAnimated = Glide.isOn();
		this.extras.clear();
		Arrays.stream(Extra.values()).filter(Extra::isOn).forEach(this.extras::add);
		this.newTool = null;
		this.display();
	}

	@Override
	void refresh() {
		if (this.file != null) {
			this.show(new Tool(Optional.empty(), BuiltInRegistries.ITEM.getKey(this.file.tool()).toString()));
		} else if (!MainMenu.ask(new Ask(Action.TOOL, "", ""))) {
			this.show(new Tool(Optional.of("The tool is kept on the server, and this one does not have the same version of ApexBot."), ""));
		}
	}

	/** What the server says. */
	void show(final Tool tool) {
		this.toolButton.active = tool.problem().isEmpty();
		Tooltip tooltip = Tooltip.create(tool.problem().map(SettingText::warning).orElse(Component.literal(
			"The item you select builds with: left-click one corner, right-click the opposite one. It is the same for every operator."
		)));
		this.toolBox.setTooltip(tooltip);
		this.toolButton.setTooltip(tooltip);
		this.knownTool = BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(tool.item())).orElse(Items.AIR);
		this.display();
	}

	private void chooseTool(final String item) {
		Item chosen = BuiltInRegistries.ITEM.getValue(Identifier.parse(item));
		this.newTool = chosen == this.knownTool ? null : chosen;
		BoxesPage.open(this.screen);
		this.display();
	}

	/** Also after the window has changed, because then other sizes may fit. */
	@Override
	void place(final ScreenRectangle area) {
		this.list.place(area);
		this.display();
	}

	private void display() {
		this.animationsBox.show(this.isAnimated);
		this.extraBoxes.forEach((extra, box) -> box.show(this.extras.contains(extra)));
		String missing = (MenuSize.SMALLER.fits() ? "" : "\n\nThere is no smaller size.") + (MenuSize.BIGGER.fits() ? "" : "\n\nYour window has no room for a bigger one.");
		Tooltip tooltip = Tooltip.create(Component.literal("How big this menu is, compared with the GUI scale in your video settings. That one stays as it is." + missing));
		this.sizeBox.setTooltip(tooltip);
		this.sizeButtons.forEach((some, button) -> {
			button.setChosen(some == this.size);
			button.active = some.fits();
			button.setTooltip(tooltip);
		});
		Item tool = this.newTool == null ? this.knownTool : this.newTool;
		this.toolBox.setMessage(Component.literal(TOOL + (tool == Items.AIR ? "" : MenuItems.of(tool).getHoverName().getString())));
		this.sizeBox.setMessage(Component.literal("Size: " + this.size.label));
		this.screen.changed();
	}
}
