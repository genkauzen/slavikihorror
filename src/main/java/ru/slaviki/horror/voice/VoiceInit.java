package ru.slaviki.horror.voice;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

/** Голос и рации. Классов голосового чата здесь нет: он подключается сам через chat.ChatPlugin. */
public final class VoiceInit implements ModInitializer {
	@Override
	public void onInitialize() {
		Radios.init();
		RadioNet.init();
		ServerLifecycleEvents.SERVER_STARTING.register(Voice::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> Voice.stop());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Voice voice = Voice.current();
			if (voice != null) {
				voice.tick();
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(Commands.literal("voices")
				.then(Commands.literal("info").executes(context -> info(context.getSource())))
				.then(Commands.literal("forget").executes(context -> forget(context.getSource())))));
	}

	private static int info(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		Voice voice = Voice.current();
		if (voice == null || voice.chat() == null) {
			source.sendFailure(Component.translatable("message.slaviki_radio.no_chat"));
			return 0;
		}
		var count = voice.store.count(player.getUUID());
		int total = count.values().stream().mapToInt(Long::intValue).sum();
		MutableComponent text = Component.translatable("message.slaviki_radio.phrases", total, PhraseStore.MAX);
		count.forEach((mood, n) -> text.append("\n  ").append(Component.translatable("mood.slaviki_radio." + mood.name().toLowerCase(java.util.Locale.ROOT))).append(": " + n));
		source.sendSuccess(() -> text, false);
		return total;
	}

	private static int forget(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		Voice voice = Voice.current();
		int gone = voice == null ? 0 : voice.forget(player.getUUID());
		source.sendSuccess(() -> Component.translatable("message.slaviki_radio.forgotten", gone), false);
		return 1;
	}
}
