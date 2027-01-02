package dev.apexbot.gui;

import dev.apexbot.ApexBots;
import dev.apexbot.config.ConfigEditor;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Turns the mod on and off, and has all other settings in several {@link SettingsPart}s, one of them open. */
final class SettingsScreen extends LayoutScreen {
	private static final String FOR_OWN_WORLDS = " for your own worlds, not this server";
	private static final String OF_WORLD = " (this world has its own)";
	private static final String OF_SERVER = " of this server";
	private static final int DIVIDER_LEFT = SideList.WIDTH + 4;
	private static final int RED = 0xFFFF5555;

	/** Whose settings these are, behind the title. Empty if that is clear. */
	private final String whose;
	/** Null until the server has sent what is in its file. */
	private @Nullable ConfigEditor editor;
	private Consumer<ConfigEditor> saving = this::saveHere;
	private boolean isWaiting;
	/** The mod was turned on or off here, but that is not saved yet. */
	private boolean isSwitching;
	private final MenuButton applyButton = new MenuButton("", 0, this::apply).main(() -> true);
	private final MenuButton doneButton = new MenuButton("Done", MainScreen.DONE_WIDTH, this::onClose).main(() -> !this.hasEdits());
	private final EnableButton enableButton = new EnableButton();
	private final Shape divider = new Shape(Style::divider);
	private final CustomizePart customize;
	private final ConfigPart config;
	private final ApprenticePart apprentice;
	private final JunkPart junk;
	private final List<SettingsPart> parts;
	private final SideList side;
	private final ListStack lists;
	/** The open one. Null while the screen is being made. */
	private @Nullable SettingsPart part;

	private SettingsScreen(final @Nullable Screen lastScreen, final String whose, final @Nullable ConfigEditor editor) {
		super(lastScreen, "ApexBot settings" + whose);
		this.whose = whose;
		this.editor = editor;
		this.customize = new CustomizePart(this);
		this.config = new ConfigPart(this);
		this.apprentice = new ApprenticePart(this);
		this.junk = new JunkPart(this);
		this.parts = List.of(this.customize, this.config, this.apprentice, this.junk);
		this.side = new SideList(this.parts.stream().map(some -> some.name).toList(), this::chosen);
		this.lists = new ListStack(this.parts.stream().map(SettingsPart::list).toList());
		this.part = this.customize;
	}

	/** For the file on this computer. */
	static SettingsScreen ofThisComputer(final @Nullable Screen lastScreen) {
		IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
		ConfigEditor editor = server == null ? new ConfigEditor(FabricLoader.getInstance().getConfigDir().resolve("apexbot")) : ApexBots.editor(server);
		return new SettingsScreen(lastScreen, isOnOtherServer() ? FOR_OWN_WORLDS : editor.isOfWorld() ? OF_WORLD : "", editor);
	}

	/** For the file of the server. Asks for it, and needs {@link #receive} once it is there. */
	static SettingsScreen ofServer(final @Nullable Screen lastScreen) {
		return new SettingsScreen(lastScreen, isOnOtherServer() ? OF_SERVER : "", null);
	}

	/** The file is on this computer, so it says nothing about a server somewhere else. */
	static boolean isOnOtherServer() {
		return Minecraft.getInstance().level != null && Minecraft.getInstance().getSingleplayerServer() == null;
	}

	CustomizePart customize() {
		return this.customize;
	}

	ApprenticePart apprentice() {
		return this.apprentice;
	}

	JunkPart junk() {
		return this.junk;
	}

	/** @param newSaving sends it to the server, which has to call {@link #setWaiting} */
	void receive(final ConfigEditor newEditor, final Consumer<ConfigEditor> newSaving) {
		this.editor = newEditor;
		this.saving = newSaving;
		this.config.show(newEditor);
		this.changed();
	}

	@Override
	void fill() {
		this.contents.addChild(this.divider);
		this.side.addTo(this.contents);
		this.parts.forEach(some -> some.sideWidgets().forEach(this.contents::addChild));
		this.contents.addChild(this.enableButton);
		this.contents.addChild(this.applyButton);
		this.contents.addChild(this.doneButton);
		// These are drawn while they slide
		this.parts.forEach(some -> this.addWidget(some.list()));
		this.fillWith(this::place);
		this.showSideWidgets();
		this.config.show(this.editor);
	}

	private void place(final ScreenRectangle area) {
		this.side.place(area.left(), area.top());
		this.divider.place(area.left() + DIVIDER_LEFT, area.top(), 2, area.height());
		this.enableButton.setPosition(area.left(), area.bottom() - this.enableButton.getHeight());
		ScreenRectangle rest = new ScreenRectangle(area.left() + Page.SIDE_WIDTH, area.top(), area.width() - Page.SIDE_WIDTH, area.height());
		for (SettingsPart some : this.parts) {
			some.place(rest);
			some.placeSide(area.left(), area.top() + this.parts.size() * SideList.STEP + Page.GAP, area);
		}

		Page.placeApplyButton(this.applyButton, area);
		Page.placeInFooter(this.doneButton, area, area.width() - MainScreen.DONE_WIDTH);
	}

	@Override
	void drawMore(final GuiGraphicsExtractor graphics, final Consumer<AbstractWidget> drawing) {
		this.lists.draw(graphics, drawing);
	}

	/** Nothing is selected until somebody uses the keyboard for it. */
	@Override
	protected void setInitialFocus() {
	}

	@Override
	public void added() {
		super.added();
		if (this.editor == null) {
			this.minecraft.player.connection.sendCommand("apexbot config");
		} else if (!this.isWaiting && (this.isSwitching || !this.editor.hasUnsavedChanges() && !this.config.hasMistakes())) {
			// Somebody else may have changed the file, or it could not be saved that the mod is on or off
			this.isSwitching = false;
			this.reopen();
		}

		this.parts.forEach(SettingsPart::refresh);
		this.changed();
	}

	/** Without what was changed but not saved. */
	void reopen() {
		if (this.editor != null) {
			this.editor = this.editor.reopened();
			this.config.show(this.editor);
		}
	}

	/** After a click on the name of a part. */
	private void chosen(final String name) {
		SettingsPart before = this.part;
		SettingsPart next = this.parts.stream().filter(some -> some.name.equals(name)).findFirst().orElseThrow();
		// Only there once the questions are answered
		this.side.goTo(before.name);
		Edits.leave(this, before, () -> {
			if (next == this.config) {
				this.unlessDamaged(() -> this.open(next));
			} else {
				this.open(next);
			}
		});
	}

	private void open(final SettingsPart next) {
		this.part = next;
		this.side.goTo(next.name);
		this.lists.open(next.list());
		this.showSideWidgets();
		this.changed();
	}

	private void showSideWidgets() {
		this.parts.forEach(some -> some.sideWidgets().forEach(widget -> GuiParts.setVisible(widget, some == this.part)));
	}

	private boolean hasEdits() {
		return this.part != null && !this.part.edits().isEmpty();
	}

	private void apply() {
		if (this.part != null) {
			this.part.applyEdits();
		}
	}

	/** Call this after every change. */
	void changed() {
		if (this.part == null) {
			return;
		}

		Edits.update(this.applyButton, this.part);
		boolean isKnown = this.editor != null;
		this.enableButton.active = isKnown && !this.isWaiting;
		this.enableButton.show(isKnown, isKnown && this.editor.isModEnabled());
	}

	/** Asks first if the file cannot be read, because saving replaces it. */
	private void unlessDamaged(final Runnable action) {
		if (this.editor == null || this.editor.problem() == null) {
			action.run();
			return;
		}

		QuestionScreen.ask(
			this, "The ApexBot settings cannot be read",
			this.editor.problem() + "\n\nStart over with the defaults? Once you apply something, the damaged file is kept as a copy next to the new one.",
			"Continue", action
		);
	}

	private void askToSwitch() {
		// Without a world, there is nothing to lose
		if (this.minecraft.level == null || !this.editor.isModEnabled()) {
			this.switchMod();
			return;
		}

		QuestionScreen.ask(
			this, "Turn ApexBot off?",
			"All bots leave, and the commands of ApexBot are gone until you turn it on again. Bots, teams and settings are kept."
				+ (isOnOtherServer() && this.whose.equals(OF_SERVER) ? "\n\nOn this server, it can only be turned on again in its config.json." : ""),
			"Turn off", this::switchMod
		);
	}

	/** Only this, and not what was changed in the bot config but not applied. */
	private void switchMod() {
		Edits.leave(this, this.editor.problem() == null ? this.config : this.customize, () -> {
			this.isSwitching = true;
			this.editor.enableMod(!this.editor.isModEnabled());
			this.save();
		});
	}

	void save() {
		this.saving.accept(this.editor);
		this.isSwitching &= this.editor.hasUnsavedChanges();
		this.changed();
	}

	private void saveHere(final ConfigEditor changed) {
		if (!changed.save()) {
			QuestionScreen.tell(this.minecraft.gui.screen(), "The settings could not be saved", SettingText.warning("The reason is in the game's log."));
			return;
		}

		IntegratedServer server = this.minecraft.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> ApexBots.configSaved(server));
		}
	}

	/** While a server has not answered yet, nothing more can be saved. */
	void setWaiting(final boolean isWaitingNow) {
		this.isWaiting = isWaitingNow;
		this.isSwitching &= this.editor != null && this.editor.hasUnsavedChanges();
		this.changed();
	}

	boolean isWaiting() {
		return this.isWaiting;
	}

	@Override
	public void onClose() {
		Edits.leave(this, this.part, super::onClose);
	}

	/** "ApexBot is on", and a toggle. */
	private final class EnableButton extends DrawnButton {
		private final Glide knob = new Glide();
		private boolean isOn;
		private boolean isKnown;

		private EnableButton() {
			super(SideList.WIDTH, 16, CommonComponents.EMPTY);
		}

		private void show(final boolean isKnownNow, final boolean isOnNow) {
			if (!this.isKnown) {
				this.knob.jump(isOnNow ? 1.0 : 0.0);
			} else if (isOnNow != this.isOn) {
				this.knob.go(isOnNow ? 1.0 : 0.0);
			}

			this.isKnown = isKnownNow;
			this.isOn = isOnNow;
			this.setMessage(!isKnownNow ? Component.literal("ApexBot: ...") : Component.literal(isOnNow ? "ApexBot is on" : "ApexBot is off").withColor(isOnNow ? Style.GREEN : RED));
			this.setTooltip(Tooltip.create(Component.literal(!isKnownNow ? "The server has not sent its settings. If ApexBot is turned off there, it can only be turned on again in the server's config.json."
				: "Turns the whole mod off or on again.\n\nWhile it is off, there are no bots and none of its commands. All bots, teams and settings are kept, and come back when you turn it on.")));
		}

		@Override
		public void onPress(final InputWithModifiers input) {
			SettingsScreen.this.unlessDamaged(SettingsScreen.this::askToSwitch);
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.toggle(graphics, this.getRight() - Style.TOGGLE_WIDTH - 2, this.getY() + 2, this.isOn, this.knob.now());
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.text(SettingsScreen.this.font, this.getMessage(), this.getX() + 2, this.getY() + 4, Style.LILAC);
		}
	}
}
