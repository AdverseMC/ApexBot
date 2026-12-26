package dev.apexbot.test;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.apexbot.command.ApexBotCommand;
import dev.apexbot.command.BotCommand;
import dev.apexbot.command.HealCommand;
import dev.apexbot.command.HealthDisplayCommand;
import dev.apexbot.command.HelpCommand;
import dev.apexbot.command.HelpCommand.Topic;
import dev.apexbot.command.InvseeCommand;
import dev.apexbot.command.KitCommand;
import dev.apexbot.command.NickCommand;
import dev.apexbot.command.SkinCommand;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;

/** Checks {@code /apexbot help} and {@code /bot help}. */
public final class HelpGameTest {
	private static CommandNode<CommandSourceStack> node(final GameTestHelper helper, final String command) {
		CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
		List<Consumer<CommandDispatcher<CommandSourceStack>>> commands = List.of(ApexBotCommand::register, BotCommand::register, KitCommand::register, HealCommand::register,
			NickCommand::register, SkinCommand::register, HealthDisplayCommand::register, InvseeCommand::register);
		commands.forEach(one -> one.accept(dispatcher));
		CommandNode<CommandSourceStack> node = dispatcher.getRoot();
		for (String word : command.substring(1).split(" ")) {
			node = node.getChild(word);
			helper.assertTrue(node != null, "there is help for " + command + ", which does not exist");
		}

		return node;
	}

	private static Set<String> words(final CommandNode<CommandSourceStack> node) {
		return node.getChildren().stream().filter(LiteralCommandNode.class::isInstance).map(CommandNode::getName).filter(name -> !name.equals("help")).collect(Collectors.toSet());
	}

	private static void checkComplete(final GameTestHelper helper, final String root, final List<Topic> topics) {
		Set<String> explained = topics.stream().filter(topic -> topic.command().startsWith(root + " ")).map(Topic::name).collect(Collectors.toSet());
		helper.assertValueEqual(explained, words(node(helper, root)), "commands of " + root + " with help");
		for (Topic topic : topics) {
			String usages = topic.lines().stream().map(line -> " " + line.usage().replaceAll("[<>|\\[\\]]", " ") + " ").collect(Collectors.joining("\n"));
			for (String word : words(node(helper, topic.command()))) {
				helper.assertTrue(usages.contains(" " + word + " "), "the help for " + topic.command() + " does not mention " + word);
			}
		}
	}

	/** If this fails, a command was added, renamed or removed, but not in {@link HelpCommand}. */
	@GameTest
	public void explainsEveryCommand(final GameTestHelper helper) {
		checkComplete(helper, "/bot", HelpCommand.BOT);
		checkComplete(helper, "/apexbot", HelpCommand.APEXBOT);
		helper.succeed();
	}

	@GameTest
	public void showsHelp(final GameTestHelper helper) {
		String all = ConfigGameTest.run(helper, "apexbot help");
		String team = ConfigGameTest.run(helper, "apexbot help team");
		String build = ConfigGameTest.run(helper, "bot help build");
		System.out.println("[help]\n" + all + "\n" + ConfigGameTest.run(helper, "bot help") + "\n" + team + "\n" + build);
		helper.assertTrue(all.contains("/apexbot team ") && all.contains("/bot ") && all.contains("/kit "), "a command is missing in " + all);
		helper.assertTrue(team.contains("/apexbot team create <team> ") && !team.contains("/apexbot spawn"), "not the help for teams: " + team);
		helper.assertTrue(build.contains("/bot build start "), "not the help for building: " + build);
		helper.assertTrue(ConfigGameTest.run(helper, "apexbot help bot").contains("/bot build "), "/bot is not explained");
		helper.assertTrue(ConfigGameTest.run(helper, "bot help dropstack").contains("/bot dropStack"), "case matters");
		helper.assertTrue(ConfigGameTest.run(helper, "bot help nothing").contains("There is no command nothing"), "no error for a wrong command");
		ConfigGameTest.checkColor(helper, ConfigGameTest.answers(helper, "bot help go"), "/bot go <x y z> [bots]", ChatFormatting.GOLD);
		ConfigGameTest.checkColor(helper, ConfigGameTest.answers(helper, "bot help go"), " Finds its way there", ChatFormatting.WHITE);
		helper.succeed();
	}
}