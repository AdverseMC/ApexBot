package dev.apexbot.gui;

import dev.apexbot.network.BuildPackets.Start;
import dev.apexbot.spawn.MassSpawner;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Has a build built: where, which way round, by how many bots, and in which mode. */
final class StartBuildScreen extends MenuScreen {
	private static final int GAP = 4;
	private static final int MAX_COORDINATE_LENGTH = 9;
	/** Each a quarter turn clockwise from the one before. */
	private static final List<String> DIRECTIONS = List.of("North", "East", "South", "West");
	private static final int DIRECTION_WIDTH = 46;

	/** As it was chosen last, until the game is closed. */
	private static String lastBots = "10";
	private static boolean lastIsCreative = true;

	private final String build;
	private final BlockPos firstPlace;
	/** For x, y and z. */
	private final List<EditBox> place = new ArrayList<>();
	private final List<ChoiceButton> modes = new ArrayList<>();
	private int quarterTurns;
	private @Nullable EditBox bots;
	private @Nullable Button buildButton;
	private @Nullable Button showButton;

	StartBuildScreen(final BoxesPage page, final Screen lastScreen, final String build, final BlockPos place) {
		super(page, lastScreen, "Build " + build);
		this.build = build;
		this.firstPlace = place;
	}

	@Override
	void fill() {
		this.layout.addTitleHeader(this.title, this.font);
		LinearLayout rows = this.layout.addToContents(LinearLayout.vertical().spacing(6));
		rows.defaultCellSetting().alignHorizontallyCenter();

		LinearLayout coordinates = row(rows);
		for (String axis : List.of("x", "y", "z")) {
			this.place.add(this.addBox(coordinates, axis, 56, MAX_COORDINATE_LENGTH, "Where the middle of the lowest layer goes"));
		}

		LinearLayout places = row(rows);
		places.addChild(Button.builder(Component.literal("Where I stand"), button -> this.setPlace(this.minecraft.player.blockPosition()))
			.tooltip(Tooltip.create(Component.literal("Fills in your own position"))).width(108).build());
		this.showButton = places.addChild(Button.builder(Component.literal("Show in the world"), button -> this.start(true))
			.tooltip(Tooltip.create(Component.literal("Closes the menu, and shows how much room it takes where you look. There you can have it built, or come back"))).width(108).build());

		LinearLayout crew = row(rows);
		this.bots = this.addBox(crew, "Bots", 40, 4, "From 1 to " + MassSpawner.MAX_COUNT + ". They come for this, and leave when it is finished");
		this.modes.add(this.addChoice(crew, "Creative", 66, "They fly, and need no blocks", () -> lastIsCreative = true));
		this.modes.add(this.addChoice(crew, "Survival", 66, "They get what they need, climb on scaffolding, and take it away in the end", () -> lastIsCreative = false));

		LinearLayout turning = rows.addChild(LinearLayout.vertical());
		turning.defaultCellSetting().alignHorizontallyCenter();
		turning.addChild(new StringWidget(Component.literal("North side faces"), this.font));
		ScrollWheel direction = turning.addChild(new ScrollWheel("North side faces", DIRECTIONS, false, 3 * DIRECTION_WIDTH, 20, DIRECTION_WIDTH, 1.0F, turn -> this.quarterTurns = turn));
		direction.setTooltip(Tooltip.create(Component.literal("Turns the build. North is as it was saved. The preview shows which side is north")));
		direction.setBoxSize(DIRECTION_WIDTH - GAP, 16);
		direction.show(this.quarterTurns);

		LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
		this.buildButton = footer.addChild(Button.builder(Component.literal("Build"), button -> this.start(false)).width(BUTTON_WIDTH / 2).build());
		footer.addChild(this.backButton(CommonComponents.GUI_CANCEL));

		this.setPlace(this.firstPlace);
		this.bots.setValue(lastBots);
		this.place.forEach(box -> box.setResponder(typed -> this.update()));
		this.bots.setResponder(typed -> this.update());
		this.update();
	}

	private static LinearLayout row(final LinearLayout rows) {
		LinearLayout row = rows.addChild(LinearLayout.horizontal().spacing(GAP));
		row.defaultCellSetting().alignVerticallyMiddle();
		return row;
	}

	private EditBox addBox(final LinearLayout row, final String name, final int width, final int maxLength, final String explanation) {
		row.addChild(new StringWidget(Component.literal(name), this.font));
		EditBox box = row.addChild(new EditBox(this.font, width, 20, Component.literal(name)));
		box.setMaxLength(maxLength);
		box.setTooltip(Tooltip.create(Component.literal(explanation)));
		return box;
	}

	private ChoiceButton addChoice(final LinearLayout row, final String name, final int width, final String explanation, final Runnable choosing) {
		ChoiceButton button = row.addChild(new ChoiceButton(name, explanation, () -> {
			choosing.run();
			this.update();
		}));
		button.setWidth(width);
		return button;
	}

	private void setPlace(final BlockPos pos) {
		this.place.get(0).setValue(Integer.toString(pos.getX()));
		this.place.get(1).setValue(Integer.toString(pos.getY()));
		this.place.get(2).setValue(Integer.toString(pos.getZ()));
	}

	private void update() {
		this.modes.get(0).setGray(!lastIsCreative);
		this.modes.get(1).setGray(lastIsCreative);

		if (this.bots != null && this.showButton != null && this.buildButton != null) {
			this.showButton.active = MassSpawner.isValidCount(this.bots.getValue());
			this.buildButton.active = this.showButton.active && this.place.stream().allMatch(box -> box.getValue().matches("-?[0-9]{1,8}"));
		}
	}

	private int coordinate(final int index) {
		return Integer.parseInt(this.place.get(index).getValue());
	}

	/** @param isShown only show it in the world */
	private void start(final boolean isShown) {
		if (this.bots != null) {
			lastBots = this.bots.getValue();
			BlockPos center = isShown ? BlockPos.ZERO : new BlockPos(this.coordinate(0), this.coordinate(1), this.coordinate(2));
			MainMenu.ask(new Start(this.build, isShown, center, this.quarterTurns, lastIsCreative, Integer.parseInt(lastBots)));
		}
	}
}
