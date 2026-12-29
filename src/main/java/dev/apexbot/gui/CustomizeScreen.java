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
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** How the menu looks and what is drawn over the game, which is only on this computer, and the item to select builds with, which is kept on the server. */
final class CustomizeScreen extends EditScreen {
	/** As they are on this screen, applied or not. */
	private MenuSize size = MenuSize.chosen();
	private boolean isAnimated = Glide.isOn();
	private final Set<Extra> extras = EnumSet.noneOf(Extra.class);
	/** The item that was chosen but not applied. */
	private @Nullable Item newTool;
	private Item knownTool = Items.AIR;

	private final Button sizeButton = Button.builder(CommonComponents.EMPTY, button -> {
		this.size = this.size.next();
		this.display();
	}).width(LayoutScreen.BUTTON_WIDTH).build();
	private final Button animationsButton = Button.builder(CommonComponents.EMPTY, button -> {
		this.isAnimated = !this.isAnimated;
		this.display();
	}).tooltip(Tooltip.create(Component.literal("Whether things in this menu move smoothly, or change at once"))).width(LayoutScreen.BUTTON_WIDTH).build();
	private final Map<Extra, Button> extraButtons = new EnumMap<>(Extra.class);

	private final ToolButton toolButton = new ToolButton();
	/** Without a world, there is no server to ask, only the file. */
	private final @Nullable Selections file = Minecraft.getInstance().level == null ? new Selections(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("build_tool.json")) : null;

	CustomizeScreen(final SettingsScreen lastScreen) {
		super(lastScreen, "Customize");
		for (Extra extra : Extra.values()) {
			this.extraButtons.put(extra, this.extraButton(extra));
		}

		this.discardEdits();
	}

	private Button extraButton(final Extra extra) {
		Button made = Button.builder(CommonComponents.EMPTY, button -> {
			if (!this.extras.remove(extra)) {
				this.extras.add(extra);
			}

			this.display();
		}).tooltip(Tooltip.create(Component.literal(
			extra.explanation + (extra.otherMod().isEmpty() ? "" : "\n\nYou have the mod " + extra.otherMod() + ", which already does this.")
		))).width(LayoutScreen.BUTTON_WIDTH).build();
		made.active = extra.otherMod().isEmpty();
		return made;
	}

	private String extraText(final Extra extra) {
		return extra.label + ": " + (this.extras.contains(extra) ? "On" : "Off");
	}

	private String sizeText() {
		return "Size: " + this.size.label;
	}

	private String animationsText() {
		return "Animations: " + (this.isAnimated ? "On" : "Off");
	}

	@Override
	public List<String> edits() {
		List<String> all = new ArrayList<>();
		if (this.size != MenuSize.chosen()) {
			all.add(this.sizeText());
		}

		if (this.isAnimated != Glide.isOn()) {
			all.add(this.animationsText());
		}

		Arrays.stream(Extra.values()).filter(this::isEdited).map(this::extraText).forEach(all::add);
		if (this.newTool != null) {
			all.add(ToolButton.LABEL + new ItemStack(this.newTool).getHoverName().getString());
		}

		return all;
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
	public void added() {
		super.added();
		if (this.file != null) {
			this.show(new Tool(Optional.empty(), BuiltInRegistries.ITEM.getKey(this.file.tool()).toString()));
		} else if (!MainMenu.ask(new Ask(Action.TOOL, "", ""))) {
			this.show(new Tool(Optional.of("The tool is kept on the server, and this one does not have the same version of ApexBot."), ""));
		}
	}

	/** What the server says. */
	void show(final Tool tool) {
		this.toolButton.active = tool.problem().isEmpty();
		this.toolButton.setTooltip(Tooltip.create(tool.problem().map(SettingText::warning).orElse(Component.literal(
			"The item you select builds with: left-click one corner, right-click the opposite one. It is the same for every operator."
		))));
		this.knownTool = BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(tool.item())).orElse(Items.AIR);
		this.display();
	}

	private void chooseTool(final String item) {
		Item chosen = BuiltInRegistries.ITEM.getValue(Identifier.parse(item));
		this.newTool = chosen == this.knownTool ? null : chosen;
		this.minecraft.gui.setScreen(this);
		this.display();
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.addChild(this.sizeButton);
		buttons.addChild(this.animationsButton);
		this.extraButtons.values().forEach(buttons::addChild);
		buttons.addChild(this.toolButton);
		this.display();
	}

	/** Also after the window has changed, because then other sizes may fit. */
	@Override
	protected void repositionElements() {
		super.repositionElements();
		this.display();
	}

	private void display() {
		this.animationsButton.setMessage(Component.literal(this.animationsText()));
		this.extraButtons.forEach((extra, button) -> button.setMessage(Component.literal(this.extraText(extra))));
		this.toolButton.show(this.newTool == null ? this.knownTool : this.newTool);
		this.sizeButton.active = MenuSize.SMALLER.fits() || MenuSize.BIGGER.fits();
		this.sizeButton.setMessage(Component.literal(this.sizeText()));
		this.sizeButton.setTooltip(Tooltip.create(Component.literal(
			"How big this menu is, compared with the GUI scale in your video settings. That one stays as it is."
				+ (MenuSize.SMALLER.fits() ? "" : "\n\nThere is no smaller size.") + (MenuSize.BIGGER.fits() ? "" : "\n\nYour window has no room for a bigger one.")
		)));
		this.changed();
	}

	/** "Tool:", then the item and its name. */
	private final class ToolButton extends DrawnButton {
		private static final String LABEL = "Tool: ";
		private static final int ICON_SIZE = 16;
		private static final int GAP = 4;
		private static final int MARGIN = 6;

		private ItemStack item = ItemStack.EMPTY;

		private ToolButton() {
			super(LayoutScreen.BUTTON_WIDTH, 20, Component.literal(LABEL));
			// Until it is known
			this.active = false;
		}

		/** @param tool air if it is not known */
		private void show(final Item tool) {
			this.item = new ItemStack(tool);
			this.setMessage(Component.literal(LABEL + (this.item.isEmpty() ? "" : this.item.getHoverName().getString())));
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			CustomizeScreen.this.minecraft.gui.setScreen(new IconScreen(CustomizeScreen.this, "Tool to select builds with", CustomizeScreen.this::chooseTool));
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			Font font = CustomizeScreen.this.font;
			int labelWidth = font.width(LABEL);
			String name = this.item.isEmpty() ? "..." : Box.shorten(this.item.getHoverName().getString(), this.getWidth() - 2 * MARGIN - labelWidth - ICON_SIZE - GAP);
			int x = this.getX() + (this.getWidth() - labelWidth - ICON_SIZE - GAP - font.width(name)) / 2;
			int y = this.getY() + (this.getHeight() - font.lineHeight) / 2 + 1;
			int color = this.active ? Box.WHITE : Box.GRAY;
			graphics.text(font, LABEL, x, y, color);
			graphics.item(this.item, x + labelWidth, this.getY() + 2);
			graphics.text(font, name, x + labelWidth + ICON_SIZE + GAP, y, color);
		}
	}
}
