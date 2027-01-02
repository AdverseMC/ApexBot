package dev.apexbot.command;

import static dev.apexbot.command.CommandText.error;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.build.Build;
import dev.apexbot.build.BuildLimits;
import dev.apexbot.build.BuildSite;
import dev.apexbot.build.BuildSites;
import dev.apexbot.build.Builds;
import dev.apexbot.build.Builds.Summary;
import dev.apexbot.build.Placements;
import dev.apexbot.build.Placements.Placement;
import dev.apexbot.build.Selection;
import dev.apexbot.build.Selections;
import dev.apexbot.network.Answer;
import dev.apexbot.network.BuildPackets.Action;
import dev.apexbot.network.BuildPackets.Ask;
import dev.apexbot.network.BuildPackets.BuildList;
import dev.apexbot.network.BuildPackets.Entry;
import dev.apexbot.network.BuildPackets.Materials;
import dev.apexbot.network.BuildPackets.Placed;
import dev.apexbot.network.BuildPackets.Placing;
import dev.apexbot.network.BuildPackets.Preview;
import dev.apexbot.network.BuildPackets.Progress;
import dev.apexbot.network.BuildPackets.Site;
import dev.apexbot.network.BuildPackets.Sites;
import dev.apexbot.network.BuildPackets.Small;
import dev.apexbot.network.BuildPackets.Start;
import dev.apexbot.network.BuildPackets.Tool;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;

/** Does what players ask for on the builds page. The same as {@code /bot build}, for the same people. */
public final class BuildRequests {
	private static final String WHAT = "manage builds";

	private BuildRequests() {
	}

	/** Nothing in the request can be trusted, because any client can send it. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Ask ask) {
		String refusal = ApexBotCommand.refusal(player, WHAT);
		if (refusal != null) {
			if (ApexBots.ifRunning() instanceof ApexBots mod) {
				mod.placements().end(player);
			}

			return switch (ask.action()) {
				case LIST -> new BuildList(Optional.of(refusal), List.of(), "", "");
				case PLACE, PLACE_LATER -> new Placing("");
				case TOOL, SET_TOOL -> new Tool(Optional.of(refusal), "");
				default -> new Answer(false, refusal);
			};
		}

		CommandSourceStack source = player.createCommandSourceStack();
		if (ask.action() == Action.PLACE) {
			return place(player, source);
		}

		try {
			return switch (ask.action()) {
				case LIST -> list(player);
				case MATERIALS -> materials(source, ask.build());
				case PREVIEW -> new Preview(ask.build(), BuildActions.get(source, ask.build()));
				case SMALL -> small(player, ask.build());
				case SITES -> sites(source, ask.build());
				case HELP -> {
					int[] numbers = numbers(ask.detail(), 2);
					BuildSite site = site(source, numbers[0]);
					CommandText.reply(source, BuildActions.help(source, site, site.mode(), numbers[1]).text());
					yield sites(source, ask.build());
				}
				case FEWER -> {
					int[] numbers = numbers(ask.detail(), 2);
					BuildSite site = site(source, numbers[0]);
					CommandText.reply(source, BuildActions.sendAway(source, site.name(), List.of(site), numbers[1]).text());
					yield sites(source, ask.build());
				}
				case STOP -> {
					BuildSite site = site(source, numbers(ask.detail(), 1)[0]);
					CommandText.reply(source, BuildActions.stop(source, site.name(), List.of(site)).text());
					yield sites(source, ask.build());
				}
				case PLACE_LATER -> placeLater(player);
				case TOOL -> tool(source);
				case SET_TOOL -> {
					KitCommand.checkItem(ask.detail());
					CommandText.reply(source, BuildActions.setTool(source, BuiltInRegistries.ITEM.getValue(Identifier.parse(ask.detail()))).text());
					yield tool(source);
				}
				default -> done(source, carryOut(source, ask));
			};
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	/** The same for having something built. */
	public static CustomPacketPayload answer(final ServerPlayer player, final Start start) {
		String refusal = ApexBotCommand.refusal(player, WHAT);
		if (refusal != null) {
			return new Answer(false, refusal);
		}

		CommandSourceStack source = player.createCommandSourceStack();
		Rotation turn = Rotation.values()[Math.floorMod(start.quarterTurns(), Rotation.values().length)];
		try {
			if (!start.isShown()) {
				return done(source, BuildActions.start(source, start.build(), player.level(), start.center(), turn, mode(start.isCreative()), start.bots()));
			}

			Build build = BuildActions.get(source, start.build()).turned(turn);
			ApexBots.of(source.getServer()).placements().start(player, new Placement(player.level(), start.build(), build, turn, start.isCreative(), start.bots()));
			return new Placing(start.build());
		} catch (CommandSyntaxException e) {
			return new Answer(false, e.getRawMessage().getString());
		}
	}

	private static Answer done(final CommandSourceStack source, final Done done) {
		CommandText.reply(source, done.text());
		return new Answer(true, Paint.text(done.text(), Paint.PLAIN).getString());
	}

	private static Done carryOut(final CommandSourceStack source, final Ask ask) throws CommandSyntaxException {
		return switch (ask.action()) {
			case SAVE -> BuildActions.saveNew(source, ask.build());
			case SAVE_AGAIN -> BuildActions.saveAgain(source, ask.build());
			case RENAME -> BuildActions.rename(source, ask.build(), ask.detail());
			case SET_ICON -> BuildActions.setIcon(source, ask.build(), ask.detail());
			case DELETE -> BuildActions.delete(source, ask.build());
			default -> throw new IllegalArgumentException("Not something to carry out: " + ask.action());
		};
	}

	private static GameType mode(final boolean isCreative) {
		return isCreative ? GameType.CREATIVE : GameType.SURVIVAL;
	}

	/** Such as "3 20". */
	private static int[] numbers(final String detail, final int count) throws CommandSyntaxException {
		String[] words = detail.split(" ");
		int[] result = new int[count];
		try {
			for (int i = 0; i < count; i++) {
				result[i] = Integer.parseInt(words[i]);
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
			throw error("Those are no numbers: " + detail);
		}

		return result;
	}

	// ---- What is shown ----

	private static BuildList list(final ServerPlayer player) {
		ApexBots mod = ApexBots.of(player.level().getServer());
		List<Entry> builds = mod.builds().names().stream().map(name -> {
			Summary summary = mod.builds().summary(name);
			String icon = mod.builds().icon(name);
			Builds.Small small = icon == null ? mod.builds().small(name) : null;
			int number = small == null || small.build() == null ? 0 : small.number();
			Optional<Progress> progress = together(mod.buildSites(), mod.buildSites().of(name));
			boolean isOfWorld = mod.builds().shelves().isInWorld(name);
			return summary == null
				? new Entry(name, icon == null ? "" : icon, icon != null, number, "", 0, progress, isOfWorld, Optional.empty())
				: new Entry(name, icon == null ? summary.icon() : icon, icon != null, number, summary.size(), summary.blocks(), progress, isOfWorld, Optional.ofNullable(summary.problem()));
		}).toList();
		Selection selection = mod.selections().of(player);
		return new BuildList(Optional.empty(), builds, selection == null ? "" : Selections.describe(selection.size()), mod.selections().toolName());
	}

	private static CustomPacketPayload small(final ServerPlayer player, final String name) {
		Builds builds = ApexBots.of(player.level().getServer()).builds();
		Builds.Small small = builds.contains(name) ? builds.small(name) : null;
		return small == null || small.build() == null ? list(player) : new Small(small.number(), small.build());
	}

	private static Optional<Progress> together(final BuildSites all, final List<BuildSite> sites) {
		return sites.stream().map(site -> progress(all, site)).reduce((one, other) -> new Progress(one.done() + other.done(), one.all() + other.all(), one.bots() + other.bots()));
	}

	private static Progress progress(final BuildSites all, final BuildSite site) {
		return new Progress(site.done(), site.build().blocks().size(), all.builders(site));
	}

	private static Materials materials(final CommandSourceStack source, final String name) throws CommandSyntaxException {
		Build build = BuildActions.get(source, name);
		List<String> items = build.materials().entrySet().stream()
			.sorted((one, other) -> Integer.compare(other.getValue(), one.getValue()))
			.map(entry -> BuildLimits.number(entry.getValue()) + " " + new ItemStack(entry.getKey()).getHoverName().getString())
			.toList();
		// It is made to follow another sentence
		String warning = Paint.text(BuildLimits.warning(build), Paint.PLAIN).getString();
		return new Materials(name, items, warning.startsWith(". ") ? warning.substring(2) : warning);
	}

	private static Sites sites(final CommandSourceStack source, final String name) {
		BuildSites all = ApexBots.of(source.getServer()).buildSites();
		return new Sites(name, all.of(name).stream().map(site -> {
			String dimension = site.level() == source.getLevel() ? "" : " in " + site.level().dimension().identifier().getPath();
			return new Site(site.id(), site.center().toShortString() + dimension, progress(all, site), site.isClearingUp());
		}).toList());
	}

	private static Tool tool(final CommandSourceStack source) {
		return new Tool(Optional.empty(), BuiltInRegistries.ITEM.getKey(ApexBots.of(source.getServer()).selections().tool()).toString());
	}

	private static BuildSite site(final CommandSourceStack source, final int id) throws CommandSyntaxException {
		BuildSite site = ApexBots.of(source.getServer()).buildSites().get(id);
		if (site == null) {
			throw error("Nobody is building there any more");
		}

		return site;
	}

	// ---- In the world ----

	/** There is no menu open that could show what went wrong, so it goes to the chat. */
	private static CustomPacketPayload place(final ServerPlayer player, final CommandSourceStack source) {
		Placements placements = ApexBots.of(source.getServer()).placements();
		Placement placement = placements.of(player);
		if (placement == null) {
			return new Placing("");
		}

		try {
			BlockPos center = Placements.center(player);
			if (center == null) {
				throw error("Look at a block first");
			}

			CommandText.reply(source, BuildActions.start(source, placement.name(), placement.level(), center, placement.turn(), mode(placement.isCreative()), placement.bots()).text());
			placements.end(player);
			return new Placing("");
		} catch (CommandSyntaxException e) {
			source.sendFailure(Component.literal(e.getRawMessage().getString()));
			return new Placing(placement.name());
		}
	}

	private static CustomPacketPayload placeLater(final ServerPlayer player) {
		Placements placements = ApexBots.of(player.level().getServer()).placements();
		Placement placement = placements.of(player);
		if (placement == null) {
			return new Placing("");
		}

		BlockPos center = Placements.center(player);
		placements.end(player);
		return new Placed(placement.name(), center == null ? player.blockPosition() : center);
	}
}
