package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.position;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandBlocks.once;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.title;
import static dev.apexbot.text.Paint.value;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.kit.Kit;
import dev.apexbot.practice.Practice;
import dev.apexbot.practice.PracticeSetting;
import dev.apexbot.practice.PracticeSetup;
import dev.apexbot.text.Paint;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** {@code /apexbot practice}: bots to practise against. The same as the Practice page of the menu. */
final class PracticeCommand {
	private PracticeCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("practice")
			.then(Commands.literal("list").executes(PracticeCommand::list))
			.then(
				Commands.literal("spawn").then(
					practices().executes(once(context -> report(context, spawn(context.getSource(), practice(context), ApexBotCommand.findSpot(context.getSource())))))
						.then(Commands.argument("position", Vec3Argument.vec3()).executes(once(context -> report(context, spawn(context.getSource(), practice(context), position(context))))))
				)
			)
			.then(Commands.literal("remove").then(practices().executes(context -> report(context, remove(context.getSource(), practice(context))))))
			.then(Commands.literal("show").then(practices().executes(PracticeCommand::showSettings)))
			.then(
				Commands.literal("set").then(
					practices().then(
						word("setting", server -> Arrays.stream(PracticeSetting.values()).map(PracticeSetting::id).toList())
							.then(word("value", server -> List.of("true", "false")).executes(context -> report(context, set(context.getSource(), practice(context), text(context, "setting"), text(context, "value")))))
					)
				)
			)
			.then(Commands.literal("items").then(practices().executes(once(context -> {
				PracticeItemsMenu.open(CommandBlocks.person(context.getSource()), practice(context));
				return 1;
			}))))
			.then(
				Commands.literal("kit").then(
					practices().then(word("kit", KitCommand::kitNames).executes(context -> report(context, useKit(context.getSource(), practice(context), text(context, "kit")))))
				)
			)
			.then(Commands.literal("reset").then(practices().executes(context -> report(context, reset(context.getSource(), practice(context))))));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, String> practices() {
		return word("practice", server -> Arrays.stream(Practice.values()).map(Practice::id).toList());
	}

	private static Practice practice(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return practice(text(context, "practice"));
	}

	static Practice practice(final String id) throws CommandSyntaxException {
		Practice practice = Practice.byId(id);
		if (practice == null) {
			throw error("There is no practice " + id);
		}

		return practice;
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		show(context.getSource(), title("Practice: ") + Arrays.stream(Practice.values()).map(practice -> name(practice.id()) + " " + note("against " + practice.botName())).collect(Collectors.joining(", ")));
		return Practice.values().length;
	}

	private static int showSettings(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Practice practice = practice(context);
		PracticeSetup setup = mod(context).practices().of(practice);
		show(context.getSource(), title(practice.label() + ", against " + practice.botName()) + practice.settings().stream()
			.map(setting -> "\n" + name(setting.id()) + ": " + value(setting.show(setup.get(setting)))).collect(Collectors.joining()));
		return practice.settings().size();
	}

	static Done spawn(final CommandSourceStack source, final Practice practice, final Vec3 place) throws CommandSyntaxException {
		// Facing whoever has spawned it
		float yaw = source.getRotation().y + (source.getEntity() instanceof LivingEntity ? 180.0F : 0.0F);
		try {
			ApexBots.of(source.getServer()).practiceBots().spawn(practice, source.getLevel(), place, yaw);
		} catch (BotSpawnException e) {
			throw error(e.getMessage());
		}

		return new Done(1, "Spawned " + name(practice.botName()));
	}

	static Done remove(final CommandSourceStack source, final Practice practice) throws CommandSyntaxException {
		if (!ApexBots.of(source.getServer()).practiceBots().remove(practice)) {
			throw error(practice.botName() + " is not there");
		}

		return new Done(1, "Removed " + name(practice.botName()));
	}

	/** @param typed a value as somebody types it, such as 2.5 for seconds */
	private static Done set(final CommandSourceStack source, final Practice practice, final String id, final String typed) throws CommandSyntaxException {
		PracticeSetting setting = setting(practice, id);
		Integer value = setting.parse(typed);
		if (value == null) {
			throw error(setting.label() + " can be " + setting.range());
		}

		return set(source, practice, setting, value);
	}

	static PracticeSetting setting(final Practice practice, final String id) throws CommandSyntaxException {
		PracticeSetting setting = PracticeSetting.byId(id);
		if (setting == null || !practice.settings().contains(setting)) {
			throw error(practice.label() + " has no setting " + id);
		}

		return setting;
	}

	static Done set(final CommandSourceStack source, final Practice practice, final PracticeSetting setting, final int value) {
		boolean saved = ApexBots.of(source.getServer()).practices().set(practice, Map.of(setting, value));
		return new Done(1, name(practice.botName()) + ": " + setting.label() + " is now " + value(setting.show(setting.clamp(value))) + notSaved(saved));
	}

	static Done useKit(final CommandSourceStack source, final Practice practice, final String kitName) throws CommandSyntaxException {
		Kit kit = KitCommand.kit(source, kitName);
		boolean saved = ApexBots.of(source.getServer()).practices().setItems(practice, kit);
		return new Done(1, name(practice.botName()) + " now has kit " + name(kitName) + notSaved(saved));
	}

	static Done reset(final CommandSourceStack source, final Practice practice) {
		boolean saved = ApexBots.of(source.getServer()).practices().reset(practice);
		return new Done(1, name(practice.botName()) + " has its first settings and items again" + notSaved(saved));
	}

	private static String notSaved(final boolean saved) {
		return saved ? "" : Paint.warning(KitCommand.NOT_SAVED);
	}
}
