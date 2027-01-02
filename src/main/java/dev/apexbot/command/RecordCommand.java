package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.report;
import static dev.apexbot.text.Paint.command;
import static dev.apexbot.text.Paint.name;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.api.BotBody;
import dev.apexbot.api.BotSpawnException;
import dev.apexbot.api.BotSpawnRequest;
import dev.apexbot.config.ApprenticeRule;
import dev.apexbot.config.ApprenticeRules;
import dev.apexbot.network.MovePackets;
import dev.apexbot.teach.Act;
import dev.apexbot.teach.Recorder;
import dev.apexbot.teach.Recorders;
import dev.apexbot.teach.Recorders.Finished;
import dev.apexbot.teach.Recording;
import dev.apexbot.text.Paint;
import java.util.Locale;
import java.util.Optional;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
	private static final String MENU_KEY = "key.apexbot.menu";
	private static final Component FINISHED = Component.literal("Recording finished");

	private RecordCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("record")
			.then(Commands.argument("name", Arguments.word()).executes(CommandBlocks.once(context -> report(context, start(context.getSource(), text(context, "name"))))))
			.then(Commands.literal("stop").executes(RecordCommand::stop))
			.then(Commands.literal("cancel").executes(RecordCommand::cancel));
	}

	/** For somebody with the mod, the key of the menu ends it too, see {@link #finish}. */
	static Done start(final CommandSourceStack source, final String move) throws CommandSyntaxException {
		ServerPlayer person = CommandBlocks.person(source);
		Recorders recorders = ApexBots.of(source.getServer()).recorders();
		Recorder before = recorders.of(person);
		if (before != null) {
			dismiss(before);
		}

		boolean hasMenu = MovePackets.hasMenu(person);
		Component hint = hasMenu ? Component.literal(". Press ").append(Component.keybind(MENU_KEY)).append(" when you are done") : Component.empty();
		recorders.start(person, move, spawnApprentice(source, person), hint);
		tellMenu(person, move);
		return new Done(
			1,
			"Recording " + MoveActions.which(source, move) + " against " + name(APPRENTICE) + ", who takes no damage. Do it once, from the distance it is meant for, then "
				+ (hasMenu ? "press the key of the menu" : "use " + command("/apexbot move record stop")) + ". The longest is " + Recorders.LONGEST_MOVE / 20 + " seconds"
		);
	}

	/** @param move empty if they are no longer recorded */
	private static void tellMenu(final ServerPlayer person, final String move) {
		if (MovePackets.hasMenu(person)) {
			ServerPlayNetworking.send(person, new MovePackets.Recording(move));
		}
	}

	/**
	 * Where the person looks. Nothing hurts it. The rest is up to the {@link ApprenticeRules}. No armor against knockback, which would hide its skin.
	 */
	private static ServerPlayer spawnApprentice(final CommandSourceStack source, final ServerPlayer person) throws CommandSyntaxException {
		ApexBots mod = ApexBots.of(source.getServer());
		BotBody old = mod.bodies().get(APPRENTICE);
		if (old != null) {
			if (mod.recorders().isOpponent(old.player(), person)) {
				throw error("Someone else is recording a move with " + APPRENTICE + " right now");
			}

			old.despawn(FINISHED);
		}

		try {
			BotSpawnRequest request = BotSpawnRequest.of(APPRENTICE, person.level(), ApexBotCommand.findSpot(person.level(), person), person.getYRot() + 180.0F, 0.0F);
			BotBody apprentice = mod.bodies().spawn(request.withSkin(Optional.of(ApprenticeSkin.SKIN)));
			mod.manager().spawned(apprentice, false);
			apprentice.player().addEffect(new MobEffectInstance(MobEffects.RESISTANCE, MobEffectInstance.INFINITE_DURATION, 255, false, false));
			useRules(apprentice.player(), mod.apprentice());
			return apprentice.player();
		} catch (BotSpawnException e) {
			throw error(e.getMessage());
		}
	}

	private static void useRules(final ServerPlayer apprentice, final ApprenticeRules rules) {
		apprentice.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(rules.isOn(ApprenticeRule.KNOCKBACK_RESISTANCE) ? 1.0 : 0.0);
		apprentice.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE).setBaseValue(rules.isOn(ApprenticeRule.EXPLOSION_RESISTANCE) ? 1.0 : 0.0);
		apprentice.setNoGravity(rules.isOn(ApprenticeRule.NO_GRAVITY));
		apprentice.setGlowingTag(rules.isOn(ApprenticeRule.GLOWING));
	}

	private static void dismiss(final Recorder recorder) {
		tellMenu(recorder.person(), "");
		if (recorder.foe() instanceof BotBody bot && bot.name().equals(APPRENTICE)) {
			bot.despawn(FINISHED);
		}
	}

	private static int stop(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer person = CommandBlocks.person(context.getSource());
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

		reply(context.getSource(), saved(mod(context), recorder.name(), recording) + teachHint(recorder.name()));
		return 1;
	}

	private static int cancel(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer person = CommandBlocks.person(context.getSource());
		Recorder recorder = mod(context).recorders().of(person);
		if (recorder == null) {
			throw error("You are not recording anything");
		}

		mod(context).recorders().stop(person);
		dismiss(recorder);
		reply(context.getSource(), "Stopped recording. Nothing was saved");
		return 1;
	}

	// ---- In the menu ----

	/** Ends a recording, and keeps it until they {@link #save} or {@link #discard} it. */
	static MovePackets.Recorded finish(final CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer person = CommandBlocks.person(source);
		Recorders recorders = ApexBots.of(source.getServer()).recorders();
		Recorder recorder = recorders.of(person);
		Recording recording = recorders.stop(person);
		if (recorder == null || recording == null) {
			throw error("You are not recording anything any more");
		}

		dismiss(recorder);
		recorders.keep(new Finished(recorder, recording));
		return new MovePackets.Recorded(recorder.name(), (float)recording.seconds(), Optional.ofNullable(problem(recording)));
	}

	static Done save(final CommandSourceStack source) throws CommandSyntaxException {
		ApexBots mod = ApexBots.of(source.getServer());
		Finished finished = waiting(source);
		String problem = save(mod, finished.recorder(), finished.recording());
		if (problem != null) {
			throw error(problem);
		}

		mod.recorders().forget(CommandBlocks.person(source));
		return new Done(1, saved(mod, finished.recorder().name(), finished.recording()));
	}

	static Done discard(final CommandSourceStack source) throws CommandSyntaxException {
		String move = waiting(source).recorder().name();
		ApexBots.of(source.getServer()).recorders().forget(CommandBlocks.person(source));
		return new Done(1, "Discarded the recording of " + MoveActions.nameOf(source, move));
	}

	private static Finished waiting(final CommandSourceStack source) throws CommandSyntaxException {
		Finished finished = ApexBots.of(source.getServer()).recorders().waiting(CommandBlocks.person(source));
		if (finished == null) {
			throw error("There is no recording to decide about");
		}

		return finished;
	}

	// ---- Saving ----

	/** For recordings that ended by themselves. */
	public static void saveAndTell(final ApexBots mod, final Recorder recorder, final Recording recording) {
		dismiss(recorder);
		String problem = save(mod, recorder, recording);
		recorder.person().sendSystemMessage(Paint.text("The recording has ended. " + (problem == null ? saved(mod, recorder.name(), recording) + teachHint(recorder.name()) : Paint.warning(problem)), Paint.DONE));
	}

	/** Why it is not worth saving, or null. */
	private static @Nullable String problem(final Recording recording) {
		return recording.acts().stream().allMatch(act -> act.kind() == Act.Kind.HOLD) ? "There is nothing to save, because you did not hit, use or place anything" : null;
	}

	/** @return why it was not saved, or null if it was */
	private static @Nullable String save(final ApexBots mod, final Recorder recorder, final Recording recording) {
		String problem = problem(recording);
		return problem != null ? problem : mod.moves().put(recorder.name(), recording) ? null : "The recording could not be saved. The server log says why";
	}

	private static String saved(final ApexBots mod, final String move, final Recording recording) {
		return String.format(Locale.ROOT, "Saved %s, %.1f seconds", KitCommand.which(mod.moves().shelves(), "move", move), recording.seconds());
	}

	private static String teachHint(final String move) {
		return ". Teach it with " + command("/apexbot move teach " + move + " <bots>");
	}
}
