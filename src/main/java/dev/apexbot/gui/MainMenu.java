package dev.apexbot.gui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apexbot.gui.TextScreen.Section;
import dev.apexbot.network.Answer;
import dev.apexbot.network.ApprenticePackets;
import dev.apexbot.network.BuildPackets;
import dev.apexbot.network.DifficultyPackets;
import dev.apexbot.network.GamerulePackets;
import dev.apexbot.network.JunkPackets;
import dev.apexbot.network.KitPackets;
import dev.apexbot.network.KitPackets.Action;
import dev.apexbot.network.MovePackets;
import dev.apexbot.network.PracticePackets;
import dev.apexbot.network.TeamPackets;
import dev.apexbot.network.WorldPackets;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** The key that opens the {@link MainScreen}, and what its screens send to the server and get back. */
public final class MainMenu implements ClientModInitializer {
	static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("apexbot", "main"));
	/** Players can change it in Minecraft's controls. */
	static final KeyMapping KEY = new KeyMapping("key.apexbot.menu", InputConstants.KEY_B, CATEGORY);

	/** So that a message to the server does not get too long. */
	private static final int NAMES_AT_ONCE = 1000;
	/** The name of the move that the player is recording, or empty. */
	private static String recording = "";
	/** Whether the player is looking for a place for a build. */
	private static boolean isPlacing;

	@Override
	public void onInitializeClient() {
		KeyMappingHelper.registerKeyMapping(KEY);
		GuiParts.drawOverGame(Identifier.fromNamespaceAndPath("apexbot", "closing_menu"), SlidingScreen::drawClosing);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			MenuSize.tick();
			while (KEY.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					if (isPlacing) {
						ask(new BuildPackets.Ask(client.player.isShiftKeyDown() ? BuildPackets.Action.PLACE_LATER : BuildPackets.Action.PLACE, "", ""));
					} else {
						client.gui.setScreen(recording.isEmpty() ? new MainScreen() : new RecordingScreen(new MainScreen(), recording));
					}
				}
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((connection, client) -> {
			recording = "";
			isPlacing = false;
			BuildIcon.keep(List.of());
		});
		// Whoever closed the menu in the meantime no longer needs the answer. What was done is in the chat too
		ClientPlayNetworking.registerGlobalReceiver(KitPackets.KitList.TYPE, (list, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.kits().show(list);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(GamerulePackets.Rules.TYPE, (rules, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.gamerules().show(rules);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(DifficultyPackets.Chosen.TYPE, (chosen, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.difficulties().show(chosen);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ApprenticePackets.Rules.TYPE, (rules, context) -> {
			if (context.client().gui.screen() instanceof SettingsScreen screen) {
				screen.apprentice().show(rules);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(JunkPackets.Rules.TYPE, (rules, context) -> {
			if (context.client().gui.screen() instanceof SettingsScreen screen) {
				screen.junk().show(rules);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TeamPackets.TeamList.TYPE, (list, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.teams().show(list);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TeamPackets.Members.TYPE, (members, context) -> {
			if (context.client().gui.screen() instanceof MembersScreen screen) {
				screen.show(members);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.MoveList.TYPE, (list, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.moves().show(list);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.Pupils.TYPE, (pupils, context) -> {
			if (context.client().gui.screen() instanceof TeachScreen screen) {
				screen.show(pupils);
			} else if (context.client().gui.screen() instanceof FrequencyScreen screen) {
				screen.show(pupils);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.Preview.TYPE, (preview, context) -> {
			if (context.client().gui.screen() instanceof MainScreen menu) {
				context.client().gui.setScreen(new MovePreviewScreen(menu, preview.move(), preview.recording()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.Details.TYPE, (details, context) -> {
			if (context.client().gui.screen() instanceof MovePreviewScreen menu) {
				List<String> steps = IntStream.range(0, details.steps().size()).mapToObj(i -> i + 1 + ". " + details.steps().get(i)).toList();
				context.client().gui.setScreen(new TextScreen(menu, "Move " + details.move(), List.of(
					new Section("Steps", steps), new Section("Needs", List.of(details.items())), new Section("Known by", details.pupils().isEmpty() ? List.of("nobody") : details.pupils())
				)));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.Recording.TYPE, (now, context) -> {
			recording = now.move();
			// They have to fight now
			if (!recording.isEmpty() && context.client().gui.screen() instanceof SlidingScreen menu) {
				menu.slideOut();
				context.client().gui.setScreen(null);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(MovePackets.Recorded.TYPE, (recorded, context) -> {
			if (context.client().gui.screen() instanceof RecordingScreen screen) {
				screen.show(recorded);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.BuildList.TYPE, (list, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.builds().show(list);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Materials.TYPE, (materials, context) -> {
			if (context.client().gui.screen() instanceof MainScreen menu) {
				Section needs = new Section("In survival mode, it takes", materials.items());
				List<Section> sections = materials.warning().isEmpty() ? List.of(needs) : List.of(new Section("Careful", List.of(materials.warning())), needs);
				context.client().gui.setScreen(new TextScreen(menu, "Materials for " + materials.build(), sections));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Preview.TYPE, (preview, context) -> {
			if (context.client().gui.screen() instanceof MainScreen menu) {
				context.client().gui.setScreen(new PreviewScreen(menu, preview.name(), preview.build()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Small.TYPE, (small, context) -> BuildIcon.show(small));
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Sites.TYPE, (sites, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.builds().show(sites);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Placing.TYPE, (now, context) -> {
			isPlacing = !now.build().isEmpty();
			// They have to look for a place now
			if (isPlacing && context.client().gui.screen() instanceof SlidingScreen menu) {
				menu.slideOut();
				context.client().gui.setScreen(null);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Placed.TYPE, (placed, context) -> {
			isPlacing = false;
			MainScreen screen = new MainScreen();
			screen.startWith(screen.builds());
			context.client().gui.setScreen(new StartBuildScreen(screen.builds(), placed.build(), placed.center()));
		});
		ClientPlayNetworking.registerGlobalReceiver(BuildPackets.Tool.TYPE, (tool, context) -> {
			if (context.client().gui.screen() instanceof SettingsScreen screen) {
				screen.customize().show(tool);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(KitPackets.Contents.TYPE, (contents, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.kits().show(contents);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PracticePackets.PracticeList.TYPE, (list, context) -> {
			if (context.client().gui.screen() instanceof MainScreen screen) {
				screen.practice().show(list);
			} else if (context.client().gui.screen() instanceof EditPracticeScreen screen) {
				screen.show(list);
			} else if (context.client().gui.screen() instanceof PracticeBotsScreen screen) {
				screen.show(list);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(PracticePackets.Edit.TYPE, (edit, context) -> {
			// Not if they have opened something else meanwhile
			if (context.client().gui.screen() == null) {
				MainScreen screen = new MainScreen();
				screen.startWith(screen.practice());
				screen.practice().show(edit.list());
				edit.list().states().stream().filter(state -> state.id().equals(edit.id()) && PracticePage.practice(state) != null).findFirst()
					.ifPresent(state -> context.client().gui.setScreen(new EditPracticeScreen(screen.practice(), screen, state)));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(WorldPackets.State.TYPE, (state, context) -> {
			if (context.client().gui.screen() instanceof WorldScreen screen) {
				screen.show(state);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Answer.TYPE, (answer, context) -> {
			// The one behind the icons knows what they are for
			Screen screen = context.client().gui.screen() instanceof IconScreen icons ? icons.parent() : context.client().gui.screen();
			if (screen instanceof MenuScreen menu) {
				menu.answered(answer);
			} else if (screen instanceof WorldScreen world) {
				world.answered(answer);
			} else if (screen instanceof MainScreen main) {
				main.answered(answer);
			}
		});
	}

	/** @return false if the server does not have this version of the mod */
	static boolean ask(final CustomPacketPayload ask) {
		boolean canAsk = ClientPlayNetworking.canSend(ask.type());
		if (canAsk) {
			ClientPlayNetworking.send(ask);
		}

		return canAsk;
	}

	/** As several requests if there are very many. @param ask makes one of some of the names, each on a line of its own */
	static void askInParts(final List<String> names, final Function<String, CustomPacketPayload> ask) {
		for (int from = 0; from < names.size(); from += NAMES_AT_ONCE) {
			ask(ask.apply(String.join("\n", names.subList(from, Math.min(from + NAMES_AT_ONCE, names.size())))));
		}
	}

	/** Whether the server has this version of the mod too. */
	static boolean canAsk() {
		return ClientPlayNetworking.canSend(KitPackets.Ask.TYPE);
	}

	/** The kit and the detail are as in {@link KitPackets.Ask}. */
	static void ask(final Action action, final String kit, final String detail) {
		if (canAsk()) {
			ClientPlayNetworking.send(new KitPackets.Ask(action, kit, detail));
		}
	}
}
