package dev.apexbot.gui;

import dev.apexbot.config.ApprenticeRule;
import dev.apexbot.config.ApprenticeRules;
import dev.apexbot.network.ApprenticePackets.Ask;
import dev.apexbot.network.ApprenticePackets.Rules;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jspecify.annotations.Nullable;

/** What the Apprentice is like, the opponent while the player records a move. Looks like the {@link GamerulesPage}. */
final class ApprenticePart extends SettingsPart {
	/** A list leaves this free above its first row. */
	private static final int LIST_PADDING = 4;

	private final RuleEdits edits = new RuleEdits();
	private final GameruleList list = new GameruleList(ApprenticeRule::byId, this::change);
	/** Without a world, there is no server to ask, only the file. */
	private final @Nullable ApprenticeRules file = Minecraft.getInstance().level == null ? new ApprenticeRules(FabricLoader.getInstance().getConfigDir().resolve("apexbot").resolve("apprentice.json")) : null;
	/** What the server says. */
	private Rules known = new Rules(Optional.empty(), List.of());

	ApprenticePart(final SettingsScreen screen) {
		super(screen, "Apprentice config");
	}

	@Override
	DrawnList list() {
		return this.list;
	}

	@Override
	void place(final ScreenRectangle area) {
		this.list.place(new ScreenRectangle(area.left(), area.top() - LIST_PADDING, area.width(), area.height() + LIST_PADDING));
	}

	@Override
	void refresh() {
		this.send(Map.of());
	}

	/** The answer comes to {@link #show}. */
	private void send(final Map<String, Boolean> changes) {
		if (this.file != null) {
			Map<ApprenticeRule, Boolean> values = new EnumMap<>(ApprenticeRule.class);
			changes.forEach((id, value) -> values.put(ApprenticeRule.byId(id), value));
			if (!values.isEmpty()) {
				this.file.set(values);
			}

			this.show(Rules.of(this.file));
		} else if (!MainMenu.ask(new Ask(changes))) {
			this.show(Rules.refusal("The Apprentice is on the server, and this one does not have the same version of ApexBot."));
		}
	}

	void show(final Rules rules) {
		this.known = rules;
		this.display();
	}

	private void display() {
		this.list.show(this.known.rules().stream().map(this.edits::edit).toList(), this.edits.values().keySet(), this.known.problem().map(SettingText::warning));
		this.screen.changed();
	}

	private void change(final String id, final Optional<Boolean> value) {
		this.known.rules().stream().filter(state -> state.rule().equals(id)).findFirst().ifPresent(state -> this.edits.set(state, value));
		this.display();
	}

	@Override
	public List<String> edits() {
		return RuleBox.describe(this.edits, ApprenticeRule::byId);
	}

	@Override
	public void applyEdits() {
		Map<String, Boolean> changes = new HashMap<>();
		this.edits.values().forEach((id, value) -> changes.put(id, value.orElse(false)));
		this.edits.clear();
		this.screen.changed();
		this.send(changes);
	}

	@Override
	public void discardEdits() {
		this.edits.clear();
		this.display();
	}
}
