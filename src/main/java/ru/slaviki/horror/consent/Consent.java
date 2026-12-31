package ru.slaviki.horror.consent;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.voice.Voice;

/**
 * Что игрок разрешил хозяину этого мира. По умолчанию и запись голоса, и сводки включены;
 * отключить их можно в любой момент командами /voices off и /diary off (ответ хранится в мире).
 */
public final class Consent extends SavedData {
	public enum Kind {
		/** Запоминать фразы, чтобы Intruder говорил этим голосом */
		VOICE("voices"),
		/** Присылать хозяину мира кадры, память, список модов и ошибки */
		REPORT("diary");

		public final String command;

		Kind(String command) {
			this.command = command;
		}

		boolean exists() {
			return true;
		}
	}

	/** Клиенту: можно ли слать сводку */
	public record Reports(boolean allowed) implements CustomPacketPayload {
		public static final Type<Reports> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "reports"));
		public static final StreamCodec<ByteBuf, Reports> CODEC = ByteBufCodecs.BOOL.map(Reports::new, Reports::allowed);

		@Override
		public Type<Reports> type() {
			return TYPE;
		}
	}

	/** Читают и потоки голоса */
	private static volatile Consent current;

	private final Map<Kind, Map<UUID, Boolean>> answers = new EnumMap<>(Kind.class);

	private Consent() {
		for (Kind kind : Kind.values()) {
			answers.put(kind, new ConcurrentHashMap<>());
		}
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Reports.TYPE, Reports.CODEC);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> current = server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Consent::new, Consent::load, null), "slaviki_consent"));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> current = null);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player));
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> {
			for (Kind kind : Kind.values()) {
				if (!kind.exists()) {
					continue;
				}
				dispatcher.register(Commands.literal(kind.command)
						.then(Commands.literal("on").executes(context -> answer(context.getSource(), kind, true)))
						.then(Commands.literal("off").executes(context -> answer(context.getSource(), kind, false))));
			}
		});
	}

	public static boolean given(UUID player, Kind kind) {
		Consent consent = current;
		return kind.exists() && (consent == null || consent.answers.get(kind).getOrDefault(player, true));
	}

	/** Отказ сразу стирает то, что уже накоплено */
	public static void set(ServerPlayer player, Kind kind, boolean yes) {
		Consent consent = current;
		if (consent == null) {
			return;
		}
		consent.answers.get(kind).put(player.getUUID(), yes);
		consent.setDirty();
		if (kind == Kind.REPORT) {
			tell(player);
		} else if (!yes && Voice.current() != null) {
			Voice.current().forget(player.getUUID());
		}
	}

	private static int answer(CommandSourceStack source, Kind kind, boolean yes) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		set(source.getPlayerOrException(), kind, yes);
		source.sendSuccess(() -> Component.translatable("consent.slavikihorror." + kind.command + (yes ? ".on" : ".off")), false);
		return 1;
	}

	private static void tell(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, Reports.TYPE)) {
			ServerPlayNetworking.send(player, new Reports(given(player.getUUID(), Kind.REPORT)));
		}
	}

	private static Consent load(CompoundTag tag, HolderLookup.Provider registries) {
		Consent consent = new Consent();
		for (Kind kind : Kind.values()) {
			CompoundTag said = tag.getCompound(kind.command);
			for (String id : said.getAllKeys()) {
				consent.answers.get(kind).put(UUID.fromString(id), said.getBoolean(id));
			}
		}
		return consent;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		answers.forEach((kind, all) -> {
			CompoundTag said = new CompoundTag();
			all.forEach((id, yes) -> said.putBoolean(id.toString(), yes));
			tag.put(kind.command, said);
		});
		return tag;
	}
}
