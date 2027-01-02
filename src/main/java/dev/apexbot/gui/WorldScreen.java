package dev.apexbot.gui;

import dev.apexbot.network.Answer;
import dev.apexbot.network.WorldPackets.Action;
import dev.apexbot.network.WorldPackets.Ask;
import dev.apexbot.network.WorldPackets.Part;
import dev.apexbot.network.WorldPackets.State;
import dev.apexbot.world.Kind;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jspecify.annotations.Nullable;

/** What this world has of its own, so that people who download it as a map get it too. */
final class WorldScreen extends LayoutScreen {
	private @Nullable State state;
	private Component news = Component.empty();
	private @Nullable MultiLineTextWidget text;
	private @Nullable MenuButton exportButton;
	private @Nullable MenuButton importButton;
	private @Nullable MenuButton deleteButton;

	WorldScreen(final Screen lastScreen) {
		super(lastScreen, "World");
	}

	@Override
	void fill() {
		this.text = this.addText(Component.empty());
		this.exportButton = this.addButton("Export to world", "Copies your kits, moves, builds and settings into the folder of this world. Whoever downloads the world as a map has them too", () -> this.open(Action.EXPORT)).main(() -> true);
		this.importButton = this.addButton("Import from world", "Copies what this world has to your own, so that you can use it in all your worlds", () -> this.open(Action.IMPORT));
		this.deleteButton = this.addButton("Delete all data from world", "Takes out of this world what was exported to it. Your own stay", () -> this.open(Action.DELETE));
		this.footer.addChild(this.backButton("Back"));
		this.update();
	}

	@Override
	public void added() {
		super.added();
		if (!MainMenu.ask(new Ask(Action.LIST, ""))) {
			this.show(new State(Optional.of("This server does not have the same version of ApexBot."), List.of(), 0, 0));
		}
	}

	void show(final State now) {
		this.state = now;
		this.update();
		this.repositionElements();
	}

	private void update() {
		if (this.text == null) {
			return;
		}

		boolean isKnown = this.state != null && this.state.problem().isEmpty();
		this.exportButton.active = isKnown;
		this.importButton.active = isKnown && this.state.parts().stream().anyMatch(part -> part.inWorld() > 0);
		this.deleteButton.active = isKnown;
		this.text.setMessage(this.describe());
	}

	private Component describe() {
		if (this.state == null) {
			return Component.literal("...");
		} else if (this.state.problem().isPresent()) {
			return SettingText.warning(this.state.problem().get());
		}

		String parts = this.state.parts().stream().filter(part -> part.inWorld() > 0).map(part -> describe(part.id(), part.inWorld(), part.bytesInWorld())).collect(Collectors.joining(", "));
		MutableComponent all = parts.isEmpty()
			? Component.literal("This world has no kits, moves, builds or settings of its own. Everyone who plays it uses theirs.").withColor(Style.LILAC)
			: Component.literal("This world has: ").withColor(Style.LILAC).append(Component.literal(parts).withColor(Style.PALE));
		return this.news.getString().isEmpty() ? all : all.append("\n\n").append(this.news);
	}

	/** Such as "3 kits (4.2 KB)". */
	static String describe(final String kind, final int count, final long bytes) {
		String size = bytes < 1024 * 1024 ? String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0) : String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0);
		Kind known = Kind.byId(kind);
		String text = known == null ? count + " " + kind : known.describe(count);
		return Character.toUpperCase(text.charAt(0)) + text.substring(1) + (bytes == 0 ? "" : " (" + size + ")");
	}

	private void open(final Action action) {
		this.minecraft.gui.setScreen(new WorldPartsScreen(this, action, this.state));
	}

	/** Back here, because this is what gets the answer. */
	void carryOut(final Action action, final String what) {
		this.minecraft.gui.setScreen(this);
		MainMenu.ask(new Ask(action, what));
	}

	void answered(final Answer answer) {
		if (answer.worked()) {
			this.news = Component.literal(answer.text()).withColor(Style.GREEN);
			MainMenu.ask(new Ask(Action.LIST, ""));
		} else {
			QuestionScreen.tell(this, "That did not work", SettingText.warning(answer.text()));
		}
	}

	/** Parts that there is nothing of are left out. */
	static boolean has(final Part part, final Action action) {
		return (action == Action.EXPORT ? part.own() : part.inWorld()) > 0;
	}
}
