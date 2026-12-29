package dev.apexbot.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** A box with an icon and a name, for {@link KitBox kits}, {@link MoveBox moves} and {@link BuildBox builds}. */
abstract class IconBox extends Box {
	static final int WIDTH = 76;
	private static final int ICON_TOP = 8;
	private static final int NAME_TOP = 38;
	private static final int MARGIN = 6;

	private final Runnable opening;
	private final @Nullable Runnable editing;
	private final ItemStack icon;
	private final String shownName;

	/**
	 * @param editText shown when the mouse is over the dots
	 * @param editing null for a box without dots
	 */
	IconBox(final int height, final String name, final ItemStack icon, final Runnable opening, final String editText, final @Nullable Runnable editing) {
		super(WIDTH, height, name, editing == null ? null : editText);
		this.opening = opening;
		this.editing = editing;
		this.icon = icon;
		this.shownName = shorten(name, WIDTH - 2 * MARGIN);
		if (!this.isNameWhole()) {
			this.setTooltip(Tooltip.create(this.getMessage()));
		}
	}

	/** Whether there is room for all of it. */
	final boolean isNameWhole() {
		return this.shownName.equals(this.getMessage().getString());
	}

	/** Why it cannot be used. */
	final void warn(final String problem) {
		Component warning = SettingText.warning(problem);
		this.setTooltip(Tooltip.create(warning));
	}

	@Override
	void open() {
		this.opening.run();
	}

	@Override
	void edit() {
		if (this.editing != null) {
			this.editing.run();
		}
	}

	void drawIcon(final GuiGraphicsExtractor graphics) {
		BigIcon.draw(graphics, this.icon, this.getX() + (WIDTH - BigIcon.SIZE) / 2, this.getY() + ICON_TOP);
	}

	@Override
	void drawContents(final GuiGraphicsExtractor graphics, final Font font) {
		this.drawIcon(graphics);
		graphics.centeredText(font, this.shownName, this.getX() + WIDTH / 2, this.getY() + NAME_TOP, WHITE);
	}
}