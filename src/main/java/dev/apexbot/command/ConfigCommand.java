package dev.apexbot.command;

import static dev.apexbot.command.CommandArguments.mod;
import static dev.apexbot.command.CommandArguments.text;
import static dev.apexbot.command.CommandArguments.word;
import static dev.apexbot.command.CommandText.error;
import static dev.apexbot.command.CommandText.reply;
import static dev.apexbot.command.CommandText.show;
import static dev.apexbot.text.Paint.name;
import static dev.apexbot.text.Paint.note;
import static dev.apexbot.text.Paint.title;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apexbot.ApexBots;
import dev.apexbot.config.Config;
import dev.apexbot.config.ConfigEditor;
import dev.apexbot.network.ConfigPackets;
import dev.apexbot.text.Paint;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/** {@code /apexbot config}: changes settings on a screen, looks them up, and reads the file again after it was edited. */
public final class ConfigCommand {
	private static final String NOT_ALLOWED = "Only operators can change the settings of this server";

	private ConfigCommand() {
	}

	static LiteralArgumentBuilder<CommandSourceStack> create() {
		return Commands.literal("config")
			.executes(CommandBlocks.once(ConfigCommand::openScreen))
			.then(Commands.literal("reload").executes(ConfigCommand::reload))
			.then(Commands.literal("show").then(word("setting", server -> Config.explanations().keySet()).executes(ConfigCommand::showSetting)));
	}

	private static int openScreen(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		// With /execute as, this can be somebody else than who typed it
		ServerPlayer player = CommandBlocks.person(context.getSource());
		if (!ApexBotCommand.isAllowedTo(player)) {
			throw error(NOT_ALLOWED);
		} else if (!ServerPlayNetworking.canSend(player, ConfigPackets.Open.TYPE)) {
			throw error("To change the settings on a screen, you need ApexBot in your own game too. Without it, edit config.json on the server and use /apexbot config reload");
		}

		ConfigEditor editor = mod(context).config().editor();
		ServerPlayNetworking.send(player, new ConfigPackets.Open(Config.fingerprint(), Optional.ofNullable(editor.problem()), editor.revision(), editor.everythingSet()));
		return 1;
	}

	/**
	 * What an operator has changed on the screen. Nothing in it can be trusted, because any client can send it.
	 *
	 * @return why nothing was saved, or empty if it was
	 */
	public static Optional<String> save(final ServerPlayer player, final ConfigPackets.Save save) {
		if (!ApexBotCommand.isAllowedTo(player)) {
			return Optional.of(NOT_ALLOWED);
		}

		ApexBots mod = ApexBots.ifRunning();
		if (mod == null) {
			return Optional.of("ApexBot is turned off on this server. To turn it on, change enabled in its config.json to true, and use /reload.");
		}

		ConfigEditor editor = mod.config().editor();
		if (editor.revision() != save.revision()) {
			return Optional.of("Somebody else has changed the settings since you opened them. To see theirs, leave this screen and use /apexbot config again.");
		}

		try {
			editor.apply(save.changes());
		} catch (IllegalArgumentException e) {
			return Optional.of("The server does not accept this: " + e.getMessage());
		}

		if (!editor.save()) {
			return Optional.of("The server could not write config.json. The reason is in its log.");
		}

		mod.reloadConfig();
		int count = save.changes().size();
		reply(player.createCommandSourceStack(), "Saved " + name("config.json") + (mod.config().isOfWorld() ? " of this world" : "") + " with " + count + (count == 1 ? " change" : " changes"));
		return Optional.empty();
	}

	private static int reload(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		List<String> problems = mod(context).reloadConfig();
		if (!problems.isEmpty()) {
			throw error("Some of config.json was not used:\n" + String.join("\n", problems));
		}

		reply(context.getSource(), "Reloaded " + name("config.json"));
		return 1;
	}

	private static int showSetting(final CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String setting = text(context, "setting").toLowerCase(Locale.ROOT);
		String explanation = Config.explanations().get(setting);
		if (explanation == null) {
			throw error("There is no setting " + setting);
		}

		Map<String, String> values = mod(context).config().values(setting);
		show(context.getSource(), title(setting) + ": " + note(explanation) + "\n"
			+ values.entrySet().stream().map(value -> "  " + name(value.getKey()) + " = " + Paint.value(value.getValue())).collect(Collectors.joining("\n")));
		return 1;
	}
}
