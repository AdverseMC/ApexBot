package dev.apexbot.gui;

import dev.apexbot.build.Selections;
import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.Tool;
import java.util.Optional;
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

/** How the menu looks and what is drawn over the game, which is only on this computer, and the item to select builds with, which is kept on the server. Every click counts at once. */
final class CustomizeScreen extends LayoutScreen {
	private final Button sizeButton = Button.builder(CommonComponents.EMPTY, button -> {
		MenuSize.chooseNext();
		this.showSize();
	}).width(BUTTON_WIDTH).build();
	private final Button animationsButton = Button.builder(CommonComponents.EMPTY, button -> {
		Glide.toggle();
		this.showAnimations();
	}).tooltip(Tooltip.create(Component.literal("Whether things in this menu move smoothly, or change at once"))).width(BUTTON_WIDTH).build();

	private final Button saturationButton = extraButton(Extra.SATURATION);
	private final Button timersButton = extraButton(Extra.EFFECT_TIMERS);
	private final Button zoomButton = extraButton(Extra.ZOOM);

	private final ToolButton toolButton = new ToolButton();
	/** Without a world, there is no server to ask, only the file. */
	private final @Nullable Selections file = Minecraft.getInstance().level == null ? new Selections(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("build_tool.json")) : null;

	CustomizeScreen(final SettingsScreen lastScreen) {
		super(lastScreen, "Customize");
	}

	private static Button extraButton(final Extra extra) {
		Button made = Button.builder(extraText(extra), button -> {
			extra.toggle();
			button.setMessage(extraText(extra));
		}).tooltip(Tooltip.create(Component.literal(
			extra.explanation + (extra.otherMod().isEmpty() ? "" : "\n\nYou have the mod " + extra.otherMod() + ", which already does this.")
		))).width(BUTTON_WIDTH).build();
		made.active = extra.otherMod().isEmpty();
		return made;
	}

	private static Component extraText(final Extra extra) {
		return Component.literal(extra.label + ": " + (extra.isOn() ? "On" : "Off"));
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
		this.toolButton.show(BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(tool.item())).orElse(Items.AIR));
	}

	private void chooseTool(final String item) {
		if (this.file != null) {
			this.file.setTool(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)));
		} else {
			// First, so that every answer from now on is about the new one
			MainMenu.ask(new Ask(Action.SET_TOOL, "", item));
		}

		this.minecraft.gui.setScreen(this);
	}

	@Override
	void fill() {
		this.addFrame();
		LinearLayout buttons = this.layout.addToContents(LinearLayout.vertical().spacing(4));
		buttons.addChild(this.sizeButton);
		buttons.addChild(this.animationsButton);
		buttons.addChild(this.saturationButton);
		buttons.addChild(this.timersButton);
		buttons.addChild(this.zoomButton);
		buttons.addChild(this.toolButton);
		this.showAnimations();
	}

	/** Also after the window has changed, because then other sizes may fit. */
	@Override
	protected void repositionElements() {
		super.repositionElements();
		this.showSize();
	}

	private void showSize() {
		this.sizeButton.active = MenuSize.SMALLER.fits() || MenuSize.BIGGER.fits();
		this.sizeButton.setMessage(Component.literal("Size: " + MenuSize.chosen().label));
		this.sizeButton.setTooltip(Tooltip.create(Component.literal(
			"How big this menu is, compared with the GUI scale in your video settings. That one stays as it is."
				+ (MenuSize.SMALLER.fits() ? "" : "\n\nThere is no smaller size.") + (MenuSize.BIGGER.fits() ? "" : "\n\nYour window has no room for a bigger one.")
		)));
	}

	private void showAnimations() {
		this.animationsButton.setMessage(Component.literal("Animations: " + (Glide.isOn() ? "On" : "Off")));
	}

	/** "Tool:", then the item and its name. */
	private final class ToolButton extends DrawnButton {
		private static final String LABEL = "Tool: ";
		private static final int ICON_SIZE = 16;
		private static final int GAP = 4;
		private static final int MARGIN = 6;

		private ItemStack item = ItemStack.EMPTY;

		private ToolButton() {
			super(BUTTON_WIDTH, 20, Component.literal(LABEL));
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
