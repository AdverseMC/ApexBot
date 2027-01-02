package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.position;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.title;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.ai.ApexBot;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import dev.apexbot.spawn.PracticeBots;
import dev.apexbot.spawn.PracticeBots.Target;
import dev.apexbot.text.Paint;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /apexbot practice}: bots to practise against. The same as the Practice page of the menu. Most of it is either about one bot, by its name, or
 * with the id of a practice about all those that are still to be spawned.
 */
final class PracticeCommand {
	private PracticeCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("practice")
			.then(Commands.literal("list").executes(PracticeCommand::list))
			.then(
				Commands.literal("spawn").then(
					word("practice", server -> practiceIds().toList()).executes(once(context -> report(context, spawn(context.getSource(), practice(context), ApexBotCommand.findSpot(context.getSource())))))
						.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> report(context, spawn(context.getSource(), practice(context), position(context))))))
				)
			)
			.then(Commands.literal("remove").then(targets().executes(context -> report(context, remove(context.getSource(), target(context))))))
			.then(Commands.literal("apply").then(targets().executes(context -> report(context, apply(context.getSource(), target(context))))))
			.then(Commands.literal("show").then(targets().executes(PracticeCommand::showSettings)))
			.then(
				Commands.literal("set").then(
					targets().then(
						word("setting", server -> Arrays.stream(PracticeSetting.values()).map(PracticeSetting::id).toList())
							.then(word("value", server -> List.of("true", "false")).executes(context -> report(context, withHint(target(context), set(context.getSource(), target(context), text(context, "setting"), text(context, "value"))))))
					)
				)
			)
			.then(Commands.literal("items").then(targets().executes(once(context -> {
				PracticeItemsMenu.open(CommandBlocks.person(context.getSource()), target(context), PracticeItemsMenu.From.COMMAND);
				return 1;
			}))))
			.then(
				Commands.literal("kit").then(
					targets().then(word("kit", KitCommand::kitNames).executes(context -> report(context, withHint(target(context), useKit(context.getSource(), target(context), text(context, "kit"))))))
				)
			)
			.then(Commands.literal("reset").then(targets().executes(context -> report(context, withHint(target(context), reset(context.getSource(), target(context)))))));
	}

	private static Stream<String> practiceIds() {
		return Arrays.stream(Practice.values()).map(Practice::id);
	}

	private static List<String> targetIds(final MinecraftServer server) {
		return Stream.concat(bots(server).all().stream().map(ApexBot::name), practiceIds()).toList();
	}

	private static RequiredArgumentBuilder<CommandSourceStack, String> targets() {
		return word("bot", PracticeCommand::targetIds);
	}

	private static Target target(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return target(context.getSource(), text(context, "bot"));
	}

	static Target target(final CommandSourceStack source, final String id) throws CommandSyntaxException {
		Target target = bots(source.getServer()).find(id);
		if (target == null) {
			throw error("There is no bot for practicing named " + id);
		}

		return target;
	}

	private static Practice practice(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String id = text(context, "practice");
		Practice practice = Practice.byId(id);
		if (practice == null) {
			throw error("There is no practice " + id);
		}

		return practice;
	}

	private static PracticeBots bots(final MinecraftServer server) {
		return ApexBots.of(server).practiceBots();
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		PracticeBots bots = mod(context).practiceBots();
		show(context.getSource(), title("Practice: ") + Arrays.stream(Practice.values()).map(practice -> {
			List<ApexBot> there = bots.all(practice);
			return name(practice.id()) + " " + note("against " + practice.botName()) + (there.isEmpty() ? "" : ": " + Paint.names(there.stream().map(ApexBot::name).toList()));
		}).collect(Collectors.joining("\n")));
		return Practice.values().length;
	}

	private static int showSettings(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Target target = target(context);
		List<PracticeSetting> settings = target.practice().settings();
		show(context.getSource(), title(target.label() + ", for " + target.practice().label()) + settings.stream()
			.map(setting -> "\n" + name(setting.id()) + ": " + value(setting.show(target.setup().get(setting)))).collect(Collectors.joining()) + hint(target));
		return settings.size();
	}

	static Done spawn(final CommandSourceStack source, final Practice practice, final Vec3 place) throws CommandSyntaxException {
		// Facing whoever has spawned it
		float yaw = source.getRotation().y + (source.getEntity() instanceof LivingEntity ? 180.0F : 0.0F);
		try {
			return new Done(1, "Spawned " + name(bots(source.getServer()).spawn(practice, source.getLevel(), place, yaw).name()));
		} catch (BotSpawnException e) {
			throw error(e.getMessage());
		}
	}

	/** One bot, or all of a practice. */
	static Done remove(final CommandSourceStack source, final Target target) throws CommandSyntaxException {
		if (target.bot() != null) {
			bots(source.getServer()).remove(target.bot());
			return new Done(1, "Removed " + name(target.id()));
		}

		int removed = bots(source.getServer()).removeAll(target.practice());
		if (removed == 0) {
			throw notThere(target.practice());
		}

		return new Done(removed, "Removed " + count(removed, target.practice()));
	}

	/** One bot, or all of a practice. */
	static Done apply(final CommandSourceStack source, final Target target) throws CommandSyntaxException {
		PracticeBots bots = bots(source.getServer());
		List<ApexBot> again = target.bot() != null ? List.of(target.bot()) : bots.all(target.practice());
		if (again.isEmpty()) {
			throw notThere(target.practice());
		}

		try {
			for (ApexBot bot : again) {
				bots.respawn(bot);
			}
		} catch (BotSpawnException e) {
			throw error(e.getMessage());
		}

		return new Done(again.size(), "Respawned " + (target.bot() != null ? name(target.id()) : count(again.size(), target.practice())) + " with all changes");
	}

	private static CommandSyntaxException notThere(final Practice practice) {
		return error(practice.botName() + " is not there");
	}

	private static String count(final int number, final Practice practice) {
		return number + " " + name(practice.botName() + (number == 1 ? "" : "s"));
	}

	/** @param typed a value as somebody types it, such as 2.5 for seconds */
	private static Done set(final CommandSourceStack source, final Target target, final String id, final String typed) throws CommandSyntaxException {
		PracticeSetting setting = setting(target.practice(), id);
		Integer value = setting.parse(typed);
		if (value == null) {
			throw error(setting.label() + " can be " + setting.range());
		}

		return set(source, target, setting, value);
	}

	static PracticeSetting setting(final Practice practice, final String id) throws CommandSyntaxException {
		PracticeSetting setting = PracticeSetting.byId(id);
		if (setting == null || !practice.settings().contains(setting)) {
			throw error(practice.label() + " has no setting " + id);
		}

		return setting;
	}

	static Done set(final CommandSourceStack source, final Target target, final PracticeSetting setting, final int value) {
		boolean saved = bots(source.getServer()).change(target, setup -> setup.set(setting, value));
		return new Done(1, name(target.label()) + ": " + setting.label() + " is set to " + value(setting.show(setting.clamp(value))) + notSaved(saved));
	}

	static Done useKit(final CommandSourceStack source, final Target target, final String kitName) throws CommandSyntaxException {
		Kit kit = KitCommand.kit(source, kitName);
		boolean saved = bots(source.getServer()).change(target, setup -> setup.setItems(kit));
		return new Done(1, name(target.label()) + ": the items are those of " + KitCommand.which(ApexBots.of(source.getServer()).kits().shelves(), "kit", kitName) + notSaved(saved));
	}

	static Done reset(final CommandSourceStack source, final Target target) {
		boolean saved = bots(source.getServer()).change(target, PracticeSetup::reset);
		return new Done(1, name(target.label()) + ": settings and items are as they were at first" + notSaved(saved));
	}

	private static String notSaved(final boolean saved) {
		return saved ? "" : Paint.warning(KitCommand.NOT_SAVED);
	}

	/** In the menu, there is a button for it. */
	private static Done withHint(final Target target, final Done done) {
		return new Done(done.count(), done.text() + hint(target));
	}

	/** Empty if the bot has everything already. */
	static String hint(final Target target) {
		return target.isWaiting() ? "\n" + note("It has that after ") + command("/apexbot practice apply " + target.id()) : "";
	}
}
