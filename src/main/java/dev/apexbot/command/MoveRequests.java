package dev.apexbot.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.ai.MoveBook;
import dev.apexbot.ai.TaughtMoves;
import dev.apexbot.network.Answer;
import dev.apexbot.network.MovePackets.Action;
import dev.apexbot.network.MovePackets.Ask;
import dev.apexbot.network.MovePackets.Bot;
import dev.apexbot.network.MovePackets.Details;
import dev.apexbot.network.MovePackets.Entry;
import dev.apexbot.network.MovePackets.MoveList;
import dev.apexbot.network.MovePackets.Preview;
import dev.apexbot.network.MovePackets.Pupil;
import dev.apexbot.network.MovePackets.Pupils;
import dev.apexbot.network.MovePackets.Recording;
import dev.apexbot.team.BotTeams;
import dev.apexbot.text.Paint;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.Team;

/** Does what players ask for on the moves page. The same as {@code /apexbot move}, for the same people. */
public final class MoveRequests {
	private MoveRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "manage moves");
		if (refusal != null) {
			return ask.action() == Action.LIST ? new MoveList(Optional.of(refusal), List.of(), List.of()) : new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		try {
			return switch (ask.action()) {
				case LIST -> list(source);
				case PREVIEW -> {
					MoveActions.checkUsable(source, ask.move());
					yield new Preview(ask.move(), ApexBots.of(source.getServer()).moves().get(ask.move()));
				}
				case DETAILS -> details(source, ask.move());
				case PUPILS -> {
					MoveActions.checkUsable(source, ask.move());
					yield pupils(source.getServer(), ask.move());
				}
				case TEACH, FORGET -> {
					changePupils(player, source, ask);
					yield pupils(source.getServer(), ask.move());
				}
				case FREQUENCY -> {
					changeFrequency(player, source, ask);
					yield pupils(source.getServer(), ask.move());
				}
				case RECORD, RECORD_AGAIN -> {
					String move = ask.action() == Action.RECORD ? ApexBots.of(source.getServer()).moves().shelves().newName(ask.move()) : ask.move();
					if (ask.action() == Action.RECORD) {
						MoveActions.checkNewName(source, move);
					}

					MoveActions.checkValidName(move);
					CommandText.reply(source, RecordCommand.start(source, move).text());
					yield new Recording(move);
				}
				case FINISH -> RecordCommand.finish(source);
				default -> {
					String done = carryOut(source, ask).text();
					CommandText.reply(source, done);
					yield new Answer(true, Paint.text(done, Paint.PLAIN).getString());
				}
			};
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	private static Done carryOut(final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		return switch (ask.action()) {
			case SAVE -> RecordCommand.save(source);
			case DISCARD -> RecordCommand.discard(source);
			case USE -> MoveActions.use(source, ask.move(), MoveActions.bots(source, ask.detail()));
			case GIVE -> MoveActions.give(source, ask.move(), MoveActions.bots(source, ask.detail()));
			case RENAME -> MoveActions.rename(source, ask.move(), ask.detail());
			case SET_ICON -> MoveActions.setIcon(source, ask.move(), ask.detail());
			case DELETE -> MoveActions.delete(source, ask.move());
			default -> throw new IllegalArgumentException("Not something to carry out: " + ask.action());
		};
	}

	private static MoveList list(final CommandSourceStack source) {
		ApexBots mod = ApexBots.of(source.getServer());
		MoveBook book = mod.manager().moveBook();
		Map<String, Integer> pupils = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		Difficulties.bots(mod, null).forEach(bot -> bot.moves().names().forEach(move -> pupils.merge(move, 1, Integer::sum)));
		List<Entry> moves = mod.moves().names().stream().map(move -> {
			String problem = book.problem(move);
			String icon = mod.moves().icon(move);
			dev.apexbot.teach.Recording recording = mod.moves().get(move);
			return new Entry(
				move, icon == null ? book.mainItem(move) : icon, recording == null ? 0.0F : (float)recording.seconds(), problem == null ? MoveActions.items(source, move) : "", pupils.getOrDefault(move, 0), mod.moves().shelves().isInWorld(move), Optional.ofNullable(problem)
			);
		}).toList();
		return new MoveList(Optional.empty(), moves, bots(mod));
	}

	private static List<Bot> bots(final ApexBots mod) {
		return Difficulties.bots(mod, null).stream()
			.map(bot -> new Bot(bot.name(), BotTeams.of(bot.body().player()) instanceof Team team ? BotTeams.displayName(team) : ""))
			.sorted((one, other) -> String.CASE_INSENSITIVE_ORDER.compare(one.name(), other.name()))
			.toList();
	}

	private static Pupils pupils(final MinecraftServer server, final String move) {
		return new Pupils(move, bots(ApexBots.of(server)), MoveActions.pupils(server, move).stream().map(bot -> pupil(bot.name(), bot.moves(), move)).toList());
	}

	private static Pupil pupil(final String name, final TaughtMoves moves, final String move) {
		int seconds = moves.frequency(move);
		boolean isAutomatic = seconds == TaughtMoves.AUTOMATIC;
		return new Pupil(name, isAutomatic ? moves.automaticSeconds() : seconds, isAutomatic);
	}

	private static Details details(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		MoveActions.checkUsable(source, move);
		return new Details(
			move,
			ApexBots.of(source.getServer()).manager().moveBook().describe(move),
			MoveActions.items(source, move),
			MoveActions.pupils(source.getServer(), move).stream().map(bot -> bot.label() + " (" + MoveActions.describe(bot, move) + ")").toList()
		);
	}

	/** Whoever has left in the meantime is skipped. */
	private static void changePupils(final ServerPlayer player, final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		MoveActions.checkUsable(source, ask.move());
		Set<String> names = new HashSet<>(ask.detail().lines().toList());
		Set<ApexBot> pupils = new HashSet<>(MoveActions.pupils(source.getServer(), ask.move()));
		boolean isTeaching = ask.action() == Action.TEACH;
		List<ApexBot> bots = Difficulties.bots(ApexBots.of(source.getServer()), null).stream().filter(bot -> names.contains(bot.name()) && pupils.contains(bot) != isTeaching).toList();
		if (!bots.isEmpty()) {
			MenuRequests.tellOthers(player, (isTeaching ? MoveActions.teach(source, ask.move(), bots) : MoveActions.forget(source, ask.move(), bots)).text());
		}
	}

	/** Whoever has left or forgotten it in the meantime is skipped. */
	private static void changeFrequency(final ServerPlayer player, final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		MoveActions.checkUsable(source, ask.move());
		List<String> lines = ask.detail().lines().toList();
		Set<String> names = lines.stream().skip(1).collect(Collectors.toSet());
		List<ApexBot> bots = MoveActions.pupils(source.getServer(), ask.move()).stream().filter(bot -> names.contains(bot.name())).toList();
		if (!bots.isEmpty()) {
			String seconds = lines.getFirst().equals("0") ? MoveActions.AUTOMATIC : lines.getFirst();
			MenuRequests.tellOthers(player, MoveActions.setFrequency(source, ask.move(), seconds, bots).text());
		}
	}
}
