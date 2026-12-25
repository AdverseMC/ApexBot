package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.teach.Act;
import dev.apexbot.teach.Recorder;
import dev.apexbot.teach.Recorders;
import dev.apexbot.teach.Recording;
import dev.apexbot.text.Paint;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * {@code /apexbot move record}: writes down what a player does. What bots do with it is in {@link MoveCommand}. A person records one
 * thing at a time.
 */
public final class RecordCommand {
	/** The bot that moves are practised on. It appears with the recording, and leaves with it. */
	private static final String APPRENTICE = "Apprentice";
	private static final Component FINISHED = Component.literal("Recording finished");

	private RecordCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("record")
			.then(Commands.argument("name", Arguments.word()).executes(RecordCommand::start))
			.then(Commands.literal("stop").executes(RecordCommand::stop))
			.then(Commands.literal("cancel").executes(RecordCommand::cancel));
	}

	private static int start(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer person = context.getSource().getPlayerOrException();
		Recorder before = mod(context).recorders().of(person);
		if (before != null) {
			dismiss(before);
		}

		mod(context).recorders().start(person, text(context, "name"), spawnApprentice(context, person));
		reply(
			context.getSource(),
			"Recording move " + name(text(context, "name")) + " against " + name(APPRENTICE) + ", who takes no damage. Do it once, from the distance it is meant for, then use "
				+ command("/apexbot move record stop") + ". The longest is " + Recorders.LONGEST_MOVE / 20 + " seconds"
		);
		return 1;
	}

	/**
	 * Where the person looks. Hits push it as they would push anyone, but do nothing else to it. Explosions do not even push it, or wind charges and
	 * Wind Burst would throw it out of reach. No armor for that, which would hide its skin.
	 */
	private static ServerPlayer spawnApprentice(final CommandContext<CommandSourceStack> context, final ServerPlayer person) throws CommandSyntaxException {
		ApexBots mod = mod(context);
		BotBody old = mod.bodies().get(APPRENTICE);
		if (old != null) {
			if (mod.recorders().isOpponent(old.player(), person)) {
				throw error("Someone else is recording a move with " + APPRENTICE + " right now");
			}

			old.despawn(FINISHED);
		}

		try {
			BotSpawnRequest request = BotSpawnRequest.of(APPRENTICE, person.level(), ApexBotCommand.findSpot(context.getSource()), person.getYRot() + 180.0F, 0.0F);
			BotBody apprentice = mod.bodies().spawn(request.withSkin(Optional.of(ApprenticeSkin.SKIN)));
			mod.manager().spawned(apprentice, false);
			apprentice.player().addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 255, false, false));
			apprentice.player().getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(1.0);
			return apprentice.player();
		} catch (BotSpawnException e) {
			throw error(e.getMessage());
		}
	}

	private static void dismiss(final Recorder recorder) {
		if (recorder.foe() instanceof BotBody bot && bot.name().equals(APPRENTICE)) {
			bot.despawn(FINISHED);
		}
	}

	private static int stop(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer person = context.getSource().getPlayerOrException();
		Recorder recorder = mod(context).recorders().of(person);
		Recording recording = mod(context).recorders().stop(person);
		if (recorder == null || recording == null) {
			throw error("You are not recording anything. Start with /apexbot move record <name>");
		}

		dismiss(recorder);
		String problem = save(mod(context), recorder, recording);
		if (problem != null) {
			throw error(problem);
		}

		reply(context.getSource(), saved(recorder, recording));
		return 1;
	}

	private static int cancel(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer person = context.getSource().getPlayerOrException();
		Recorder recorder = mod(context).recorders().of(person);
		if (recorder == null) {
			throw error("You are not recording anything");
		}

		mod(context).recorders().stop(person);
		dismiss(recorder);

		reply(context.getSource(), "Stopped recording. Nothing was saved");
		return 1;
	}

	/** For recordings that ended by themselves. */
	public static void saveAndTell(final ApexBots mod, final Recorder recorder, final Recording recording) {
		dismiss(recorder);
		String problem = save(mod, recorder, recording);
		recorder.person().sendSystemMessage(Paint.text("The recording has ended. " + (problem == null ? saved(recorder, recording) : Paint.warning(problem)), Paint.DONE));
	}

	/** @return why it is not worth saving, or null if it was saved */
	private static @Nullable String save(final ApexBots mod, final Recorder recorder, final Recording recording) {
		if (recording.acts().stream().allMatch(act -> act.kind() == Act.Kind.HOLD)) {
			return "Nothing was saved, because you did not hit, use or place anything";
		}

		return mod.moves().put(recorder.name(), recording) ? null : "The recording could not be saved. The server log says why";
	}

	private static String saved(final Recorder recorder, final Recording recording) {
		return String.format(Locale.ROOT, "Saved move %s, %.1f seconds. ", name(recorder.name()), recording.seconds())
			+ "Teach it with " + command("/apexbot move teach " + recorder.name() + " <bots>");
	}
}
