package dev.apexbot.gui;

import dev.apexbot.config.JunkRules;
import dev.apexbot.network.JunkPackets.Ask;
import dev.apexbot.network.JunkPackets.Rules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Every item in the game. A click decides whether bots throw it away or keep it, instead of deciding themselves. */
final class JunkPart extends SettingsPart {
	private static final String ALL = "All items";
	private static final String CHOSEN = "Chosen";
	private static final String JUNK = "Junk";
	private static final String KEPT = "Kept";
	private static final int RED = 0xFFFF5555;

	/** Without a world, there is no server to ask, only the file. */
	private final @Nullable JunkRules file = Minecraft.getInstance().level == null ? new JunkRules(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("junk.json")) : null;
	private final List<ItemButton> items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).map(ItemButton::new).toList();
	private final WidgetGrid grid = new WidgetGrid(Style.SLOT_SIZE, Style.SLOT_SIZE, false);
	/** What the server says. */
	private Rules known = new Rules(Optional.empty(), Map.of());
	/** What was changed but not applied. Nothing means that bots decide again. */
	private final Map<String, Optional<Boolean>> changes = new TreeMap<>();
	private String search = "";
	private String shown = ALL;
	private final DrawnTextBox searchBox = new DrawnTextBox(SideList.WIDTH, Component.literal("Search items"));
	private final CycleMenuButton shownButton = new CycleMenuButton("Show", SideList.WIDTH, ALL, name -> name, chosen -> {
		this.shown = chosen;
		this.showFromTop();
	});
	private final MenuButton resetButton = new MenuButton("Reset all", SideList.WIDTH, this::askToResetAll).explain("Lets bots decide about every item themselves again");

	JunkPart(final SettingsScreen screen) {
		super(screen, "Junk config");
		this.shownButton.setValues(List.of(ALL, CHOSEN, JUNK, KEPT));
		this.shownButton.explain(
			"Click on an item to change what bots do with it:\n\nRed: junk. They throw it away in a fight, even if they could use it.\nGreen: they always keep it.\nNeither: they decide themselves, as before.\n\nThis needs the gamerule Junk management."
		);
		this.searchBox.setHint(Component.literal("Search...").withColor(Style.DULL));
		this.searchBox.setResponder(text -> {
			this.search = text.toLowerCase(Locale.ROOT).trim();
			this.showFromTop();
		});
	}

	@Override
	DrawnList list() {
		return this.grid;
	}

	@Override
	void place(final ScreenRectangle area) {
		this.grid.place(area);
	}

	@Override
	List<AbstractWidget> sideWidgets() {
		return List.of(this.searchBox, this.shownButton, this.resetButton);
	}

	@Override
	void placeSide(final int x, final int y, final ScreenRectangle area) {
		this.searchBox.setPosition(x, y);
		this.shownButton.setPosition(x, y + MenuButton.HEIGHT + 2);
		Page.placeInFooter(this.resetButton, area, 0);
	}

	@Override
	void refresh() {
		this.send(Map.of());
	}

	/** The answer comes to {@link #show}. */
	private void send(final Map<String, Optional<Boolean>> wanted) {
		if (this.file != null) {
			if (!wanted.isEmpty()) {
				this.file.set(wanted);
			}

			this.show(new Rules(Optional.empty(), Map.copyOf(this.file.all())));
		} else if (!MainMenu.ask(new Ask(Map.copyOf(wanted)))) {
			this.show(Rules.refusal("What is junk is decided on the server, and this one does not have the same version of ApexBot."));
		}
	}

	void show(final Rules rules) {
		this.known = rules;
		this.changes.entrySet().removeIf(change -> change.getValue().equals(this.applied(change.getKey())));
		this.display();
	}

	private Optional<Boolean> applied(final String id) {
		return Optional.ofNullable(this.known.items().get(id));
	}

	private Optional<Boolean> value(final String id) {
		return this.changes.getOrDefault(id, this.applied(id));
	}

	private void showFromTop() {
		this.display();
		this.grid.setScrollAmount(0.0);
	}

	private void display() {
		this.items.forEach(ItemButton::explain);
		List<ItemButton> found = this.known.problem().isPresent() ? List.of() : this.items.stream().filter(this::isShown).toList();
		this.grid.show(found, this.known.problem().map(SettingText::warning).orElse(Component.literal(this.search.isEmpty() ? "There is no such item yet. Show all items, and click on some." : "No item is called that")));
		this.changed();
	}

	private boolean isShown(final ItemButton item) {
		Optional<Boolean> value = this.value(item.id);
		return item.searchText.contains(this.search) && switch (this.shown) {
			case CHOSEN -> value.isPresent();
			case JUNK -> value.orElse(false);
			case KEPT -> !value.orElse(true);
			default -> true;
		};
	}

	private void changed() {
		this.shownButton.active = this.known.problem().isEmpty();
		this.resetButton.active = !this.known.items().isEmpty() || !this.changes.isEmpty();
		this.screen.changed();
	}

	private void set(final String id, final Optional<Boolean> value) {
		if (value.equals(this.applied(id))) {
			this.changes.remove(id);
		} else {
			this.changes.put(id, value);
		}
	}

	private void askToResetAll() {
		QuestionScreen.ask(this.screen, "Reset all junk settings?", "Bots decide about every item themselves again. This only counts once you apply it.", "Reset", () -> {
			this.changes.clear();
			this.known.items().keySet().forEach(id -> this.set(id, Optional.empty()));
			this.display();
		});
	}

	private static String word(final Optional<Boolean> value) {
		return value.map(isJunk -> isJunk ? "junk" : "keep").orElse("bots decide");
	}

	@Override
	public List<String> edits() {
		List<String> all = new ArrayList<>();
		this.changes.forEach((id, value) -> {
			String name = this.items.stream().filter(item -> item.id.equals(id)).findFirst().map(item -> item.getMessage().getString()).orElse(id);
			all.add(name + ": " + word(value));
		});
		return all;
	}

	@Override
	public void applyEdits() {
		Map<String, Optional<Boolean>> wanted = Map.copyOf(this.changes);
		this.changes.clear();
		this.screen.changed();
		this.send(wanted);
	}

	@Override
	public void discardEdits() {
		this.changes.clear();
		this.display();
	}

	private final class ItemButton extends DrawnButton {
		private final ItemStack item;
		private final String id;
		private final String searchText;

		private ItemButton(final Item item) {
			super(Style.SLOT_SIZE, Style.SLOT_SIZE, MenuItems.of(item).getHoverName());
			this.item = MenuItems.of(item);
			this.id = BuiltInRegistries.ITEM.getKey(item).toString();
			// In the player's language, and as in commands
			this.searchText = this.getMessage().getString().toLowerCase(Locale.ROOT) + " " + this.id;
		}

		private void explain() {
			String what = JunkPart.this.value(this.id).map(isJunk -> isJunk ? "Junk: bots throw it away" : "Bots always keep it").orElse("Bots decide themselves");
			this.setTooltip(Tooltip.create(Component.empty().append(this.getMessage()).append("\n").append(Component.literal(what).withColor(Style.LILAC))));
		}

		/** Bots decide, junk, keep, and again from the start. It stays where it is, even if it no longer belongs to what is shown. */
		@Override
		public void onPress(final InputWithModifiers input) {
			Optional<Boolean> value = JunkPart.this.value(this.id);
			JunkPart.this.set(this.id, value.isEmpty() ? Optional.of(true) : value.get() ? Optional.of(false) : Optional.empty());
			this.explain();
			JunkPart.this.changed();
		}

		@Override
		void drawBackground(final GuiGraphicsExtractor graphics) {
			Style.slot(graphics, this.getX(), this.getY(), this.isLit());
			JunkPart.this.value(this.id).ifPresent(isJunk -> {
				int color = isJunk ? RED : Style.GREEN;
				graphics.fill(this.getX() + 1, this.getY() + 1, this.getRight() - 1, this.getBottom() - 1, Style.fade(color, 0.35));
				graphics.outline(this.getX(), this.getY(), Style.SLOT_SIZE, Style.SLOT_SIZE, color);
			});
		}

		@Override
		void draw(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
			graphics.item(this.item, this.getX() + 1, this.getY() + 1);
		}
	}
}
