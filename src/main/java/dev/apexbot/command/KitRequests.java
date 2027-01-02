package dev.apexbot.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.kit.Kits;
import dev.apexbot.network.Answer;
import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.KitPackets.Ask;
import dev.apexbot.network.KitPackets.Contents;
import dev.apexbot.network.KitPackets.Entry;
import dev.apexbot.network.KitPackets.KitList;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Does what players ask for on the kits screen. The same as {@code /kit}, for the same people. */
public final class KitRequests {
	private KitRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, "use kits");
		if (refusal != null) {
			return ask.action() == Action.LIST ? new KitList(Optional.of(refusal), List.of()) : new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		try {
			return switch (ask.action()) {
				case LIST -> list(ApexBots.of(source.getServer()).kits());
				case PREVIEW -> new Contents(ask.kit(), KitCommand.kit(source, ask.kit()).items());
				default -> {
					String done = carryOut(source, ask);
					CommandText.reply(source, done);
					yield new Answer(true, Paint.text(done, Paint.PLAIN).getString());
				}
			};
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	private static KitList list(final Kits kits) {
		return new KitList(Optional.empty(), List.copyOf(kits.names()).stream().map(name -> new Entry(name, kits.icon(name), kits.shelves().isInWorld(name), Optional.ofNullable(kits.problem(name)))).toList());
	}

	private static String carryOut(final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		String kit = ask.kit();
		Kits kits = ApexBots.of(source.getServer()).kits();
		return switch (ask.action()) {
			case CREATE -> {
				String name = kits.shelves().newName(kit);
				KitCommand.checkNewName(kits, name);
				yield KitCommand.create(source, name);
			}
			case OVERWRITE -> {
				KitCommand.checkExists(kits, kit);
				yield KitCommand.create(source, kit);
			}
			case RENAME -> KitCommand.rename(source, kit, ask.detail());
			case DUPLICATE -> KitCommand.duplicate(source, kit, ask.detail());
			case DELETE -> KitCommand.delete(source, kit);
			case SET_ICON -> KitCommand.setIcon(source, kit, ask.detail());
			case EQUIP -> KitCommand.equip(source, kit);
			case GIVE -> KitCommand.gave(source, kit, KitCommand.give(source, kit, CommandArguments.someone(source, ask.detail())));
			case LIST, PREVIEW -> throw new IllegalArgumentException("Not something to carry out: " + ask.action());
		};
	}
}
