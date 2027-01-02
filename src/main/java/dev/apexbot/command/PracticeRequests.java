package dev.apexbot.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.network.Answer;
import dev.apexbot.network.PracticePackets.Action;
import dev.apexbot.network.PracticePackets.Ask;
import dev.apexbot.network.PracticePackets.PracticeList;
import dev.apexbot.network.PracticePackets.State;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.spawn.PracticeBots;
import dev.apexbot.spawn.PracticeBots.Target;
import dev.apexbot.text.Paint;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/** Does what players ask for on the Practice page. The same as {@code /apexbot practice}, for the same people. */
public final class PracticeRequests {
	private PracticeRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. @return null if there is nothing to say */
	public static @Nullable CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "practice against bots");
		if (refusal != null) {
			return ask.action() == Action.LIST ? new PracticeList(Optional.of(refusal), List.of()) : new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		try {
			if (ask.action() == Action.LIST) {
				return list(ApexBots.of(source.getServer()));
			}

			Target target = PracticeCommand.target(source, ask.target());
			if (ask.action() == Action.SET) {
				MenuRequests.tellOthers(player, set(source, target, ask.detail()).text());
				return list(ApexBots.of(source.getServer()));
			} else if (ask.action() == Action.EDIT_ITEMS) {
				PracticeItemsMenu.open(player, target, PracticeItemsMenu.From.MENU);
				return null;
			}

			String done = carryOut(source, ask, target).text();
			CommandText.reply(source, done);
			return new Answer(true, Paint.text(done, Paint.PLAIN).getString());
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	static PracticeList list(final ApexBots mod) {
		PracticeBots bots = mod.practiceBots();
		return new PracticeList(
			Optional.empty(),
			Stream.concat(Arrays.stream(Practice.values()).map(Practice::id), bots.all().stream().map(ApexBot::name)).map(bots::find).map(PracticeRequests::state).toList()
		);
	}

	private static State state(final Target target) {
		return new State(
			target.id(), target.practice().id(), target.bot() != null, target.isWaiting(),
			target.practice().settings().stream().collect(Collectors.toMap(PracticeSetting::id, target.setup()::get)), target.setup().items().items()
		);
	}

	private static Done set(final CommandSourceStack source, final Target target, final String change) throws CommandSyntaxException {
		String[] parts = change.split("=", 2);
		PracticeSetting setting = PracticeCommand.setting(target.practice(), parts[0]);
		try {
			return PracticeCommand.set(source, target, setting, Integer.parseInt(parts[parts.length - 1]));
		} catch (NumberFormatException e) {
			throw CommandText.error("That is not a number");
		}
	}

	private static Done carryOut(final CommandSourceStack source, final Ask ask, final Target target) throws CommandSyntaxException {
		return switch (ask.action()) {
			case SPAWN -> PracticeCommand.spawn(source, target.practice(), ApexBotCommand.findSpot(source));
			case REMOVE -> PracticeCommand.remove(source, target);
			case APPLY -> PracticeCommand.apply(source, target);
			case USE_KIT -> PracticeCommand.useKit(source, target, ask.detail());
			case RESET -> PracticeCommand.reset(source, target);
			case LIST, SET, EDIT_ITEMS -> throw new IllegalArgumentException("Not something to carry out: " + ask.action());
		};
	}
}
