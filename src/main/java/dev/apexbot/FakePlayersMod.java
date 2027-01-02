package dev.apexbot;

import dev.apexbot.api.BotBodies;
import dev.apexbot.command.BotCommand;
import dev.apexbot.command.ApprenticeRequests;
import dev.apexbot.command.JunkRequests;
import dev.apexbot.command.BuildRequests;
import dev.apexbot.command.ConfigCommand;
import dev.apexbot.command.DifficultyRequests;
import dev.apexbot.command.GameruleRequests;
import dev.apexbot.command.HealCommand;
import dev.apexbot.command.HealthDisplayCommand;
import dev.apexbot.command.InvseeCommand;
import dev.apexbot.command.KitCommand;
import dev.apexbot.command.KitRequests;
import dev.apexbot.command.MirrorCheck;
import dev.apexbot.command.MoveRequests;
import dev.apexbot.command.NickCommand;
import dev.apexbot.command.PracticeRequests;
import dev.apexbot.command.WorldRequests;
import dev.apexbot.command.ApexBotCommand;
import dev.apexbot.command.SkinCommand;
import dev.apexbot.command.TeamRequests;
import dev.apexbot.config.Config;
import dev.apexbot.crowd.Crowds;
import dev.apexbot.entity.Geysers;
import dev.apexbot.network.Answer;
import dev.apexbot.network.ApprenticePackets;
import dev.apexbot.network.JunkPackets;
import dev.apexbot.network.BuildPackets;
import dev.apexbot.network.ConfigPackets;
import dev.apexbot.network.DifficultyPackets;
import dev.apexbot.network.FoodPackets;
import dev.apexbot.network.GamerulePackets;
import dev.apexbot.network.KitPackets;
import dev.apexbot.network.MovePackets;
import dev.apexbot.network.PracticePackets;
import dev.apexbot.network.WorldPackets;
import dev.apexbot.network.TeamPackets;
import dev.apexbot.teach.Recorder;
import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/** Connects the mod to Fabric's events. Nothing else in the mod knows about them. */
public final class FakePlayersMod implements ModInitializer {
	@Override
	public void onInitialize() {
		Geysers.install();
		Crowds.register();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> ApexBots.start(server));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> ifRunning(ApexBots::started));
		ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> ifRunning(mod -> mod.worldSaved(flush || force)));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ifRunning(ApexBots::stopping));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ApexBots.stopped());
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success) {
				ApexBots.turnOnOrOff(server);
			}

			ifRunning(ApexBots::dataReloaded);
		});
		ServerPlayerEvents.JOIN.register(player -> ifRunning(ApexBots::markChanged));
		ServerPlayerEvents.LEAVE.register(player -> ifRunning(mod -> mod.playerLeft(player)));
		ServerPlayerEvents.LEAVE.register(FoodPackets::forget);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> ifRunning(mod -> {
			mod.manager().onDamage(entity, source);
			mod.practiceBots().onDamage(entity, source, taken, blocked);
		}));
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, damage) -> {
			ApexBots mod = ApexBots.ifRunning();
			return mod == null || mod.practiceBots().mayDie(entity, source, damage);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> ifRunning(mod -> {
			mod.teams().onDeath(entity, source);
			mod.manager().onDeath(entity);
		}));
		ServerTickEvents.END_SERVER_TICK.register(server -> ifRunning(ApexBots::tick));
		ServerTickEvents.END_SERVER_TICK.register(MirrorCheck::tickAll);
		ServerTickEvents.END_SERVER_TICK.register(FoodPackets::tick);
		selectBlocks();
		recordWhatPlayersDo();
		ConfigPackets.register();
		FoodPackets.register();
		Answer.register();
		KitPackets.register();
		TeamPackets.register();
		MovePackets.register();
		BuildPackets.register();
		GamerulePackets.register();
		DifficultyPackets.register();
		ApprenticePackets.register();
		JunkPackets.register();
		PracticePackets.register();
		WorldPackets.register();
		ServerPlayNetworking.registerGlobalReceiver(WorldPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(WorldRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(PracticePackets.Ask.TYPE, (ask, context) -> {
			CustomPacketPayload answer = PracticeRequests.answer(context.player(), ask);
			if (answer != null) {
				context.responseSender().sendPacket(answer);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(ApprenticePackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(ApprenticeRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(JunkPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(JunkRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(BuildPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(BuildRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(BuildPackets.Start.TYPE, (start, context) -> context.responseSender().sendPacket(BuildRequests.answer(context.player(), start)));
		ServerPlayNetworking.registerGlobalReceiver(MovePackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(MoveRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(TeamPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(TeamRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(DifficultyPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(DifficultyRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(GamerulePackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(GameruleRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(KitPackets.Ask.TYPE, (ask, context) -> context.responseSender().sendPacket(KitRequests.answer(context.player(), ask)));
		ServerPlayNetworking.registerGlobalReceiver(
			ConfigPackets.Save.TYPE, (save, context) -> context.responseSender().sendPacket(new ConfigPackets.Answer(ConfigCommand.save(context.player(), save)))
		);
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			if (!Config.isEnabled(ApexBots.FOLDER)) {
				return;
			}

			ApexBotCommand.register(dispatcher);
			BotCommand.register(dispatcher, registryAccess);
			KitCommand.register(dispatcher);
			HealCommand.register(dispatcher);
			NickCommand.register(dispatcher);
			SkinCommand.register(dispatcher);
			HealthDisplayCommand.register(dispatcher);
			InvseeCommand.register(dispatcher);
		});
	}

	/** For {@code /bot build save}. While somebody selects blocks, their clicks do nothing else. */
	private static void selectBlocks() {
		AttackBlockCallback.EVENT.register((player, level, hand, pos, face) -> select(player, pos, true));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> select(player, hit.getBlockPos(), false));
	}

	private static InteractionResult select(final Player player, final BlockPos pos, final boolean isFirst) {
		// This runs on the client as well. If the server is another computer, it may not have the mod, so leave it to that
		ApexBots running = ApexBots.ifRunning();
		if (running == null || !running.selections().isSelecting(player)) {
			return InteractionResult.PASS;
		}

		if (player instanceof ServerPlayer person) {
			running.selections().select(person, pos, isFirst);
		}

		return InteractionResult.SUCCESS;
	}

	/** For {@code /apexbot move record}. These only watch: {@code PASS} lets the game go on as usual. */
	private static void recordWhatPlayersDo() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> notice(player, recorder -> recorder.useBlock(hand, hit)));
		UseItemCallback.EVENT.register((player, level, hand) -> notice(player, recorder -> recorder.useItem(hand)));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> notice(player, recorder -> recorder.useEntity(hand, entity)));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> notice(player, recorder -> recorder.attack(entity)));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, face) -> notice(player, recorder -> recorder.startDigging(pos, face)));
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> notice(player, recorder -> recorder.broke(pos)));
	}

	/** Called by the mixin, because there is no event for it. */
	public static void noticeStab(final Player player) {
		notice(player, Recorder::stab);
	}

	private static InteractionResult notice(final Player player, final Consumer<Recorder> what) {
		if (player instanceof ServerPlayer) {
			ifRunning(mod -> mod.recorders().notice(player, what));
		}

		return InteractionResult.PASS;
	}

	private static void ifRunning(final Consumer<ApexBots> action) {
		ApexBots mod = ApexBots.ifRunning();
		if (mod != null) {
			action.accept(mod);
		}
	}

	public static BotBodies bodies(final MinecraftServer server) {
		return ApexBots.of(server).bodies();
	}
}
