package ru.slaviki.horror.voice.chat;

import java.util.UUID;
import java.util.function.Predicate;

import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.LocationalAudioChannel;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.voice.Chat;
import ru.slaviki.horror.voice.Radios;
import ru.slaviki.horror.voice.Voice;

/** Единственное место, где видны классы Simple Voice Chat. Загружает его сам чат через точку входа "voicechat". */
public final class ChatPlugin implements VoicechatPlugin {
	/** Пустая линия: слушатель отключился, пока мы собирались говорить */
	private static final Chat.Line NOWHERE = new Chat.Line() {
		@Override
		public void send(byte[] packet) {
		}

		@Override
		public void close() {
		}
	};

	@Override
	public String getPluginId() {
		return Radios.ID;
	}

	@Override
	public void registerEvents(EventRegistration events) {
		events.registerEvent(VoicechatServerStartedEvent.class, event -> Voice.connect(new Server(event.getVoicechat())));
		events.registerEvent(VoicechatServerStoppedEvent.class, event -> Voice.disconnect());
		events.registerEvent(MicrophonePacketEvent.class, ChatPlugin::microphone);
		events.registerEvent(EntitySoundPacketEvent.class, ChatPlugin::nearby);
	}

	private static void microphone(MicrophonePacketEvent event) {
		VoicechatConnection from = event.getSenderConnection();
		if (from != null) {
			Voice.microphone(from.getPlayer().getUuid(), event.getPacket().getOpusEncodedData(), event.getPacket().isWhispering());
		}
	}

	/** Смотрящий в камеру слышит этот голос из планшета: второй раз, напрямую, не надо */
	private static void nearby(EntitySoundPacketEvent event) {
		VoicechatConnection from = event.getSenderConnection(), to = event.getReceiverConnection();
		if (from != null && to != null && SoundPacketEvent.SOURCE_PROXIMITY.equals(event.getSource())
				&& Voice.already(from.getPlayer().getUuid(), to.getPlayer().getUuid(), event.getPacket().getDistance())) {
			event.cancel();
		}
	}

	private record Server(VoicechatServerApi api) implements Chat {
		@Override
		public boolean hears(ServerPlayer player) {
			VoicechatConnection connection = api.getConnectionOf(player.getUUID());
			return connection != null && connection.isConnected() && !connection.isDisabled();
		}

		@Override
		public double reach() {
			return api.getVoiceChatDistance();
		}

		@Override
		public Codec codec() {
			return new Opus(api);
		}

		@Override
		public Line at(ServerLevel level, Vec3 at, float distance, UUID listener) {
			LocationalAudioChannel channel = api.createLocationalAudioChannel(UUID.randomUUID(), api.fromServerLevel(level), api.createPosition(at.x, at.y, at.z));
			if (channel == null) {
				return NOWHERE;
			}
			channel.setDistance(distance);
			channel.setFilter(player -> player.getUuid().equals(listener));
			return new Point(channel, api);
		}

		@Override
		public Line ear(ServerPlayer listener) {
			VoicechatConnection connection = api.getConnectionOf(listener.getUUID());
			StaticAudioChannel channel = connection == null ? null : api.createStaticAudioChannel(UUID.randomUUID());
			if (channel == null) {
				return NOWHERE;
			}
			channel.addTarget(connection);
			channel.setBypassGroupIsolation(true);
			return new Wire(channel);
		}

		@Override
		public Line around(ServerPlayer holder, float distance, Predicate<UUID> who) {
			EntityAudioChannel channel = api.createEntityAudioChannel(UUID.randomUUID(), api.fromEntity(holder));
			if (channel == null) {
				return NOWHERE;
			}
			channel.setDistance(distance);
			channel.setFilter(player -> who.test(player.getUuid()));
			return new Wire(channel);
		}
	}

	private record Wire(AudioChannel channel) implements Chat.Line {
		@Override
		public void send(byte[] packet) {
			channel.send(packet);
		}

		@Override
		public void close() {
			channel.flush();
		}
	}

	/** Точка в мире, которую можно двигать */
	private record Point(LocationalAudioChannel channel, VoicechatServerApi api) implements Chat.Line {
		@Override
		public void send(byte[] packet) {
			channel.send(packet);
		}

		@Override
		public void move(Vec3 at) {
			channel.updateLocation(api.createPosition(at.x, at.y, at.z));
		}

		@Override
		public void close() {
			channel.flush();
		}
	}

	private static final class Opus implements Chat.Codec {
		private final VoicechatServerApi api;
		private OpusEncoder encoder;
		private OpusDecoder decoder;

		Opus(VoicechatServerApi api) {
			this.api = api;
		}

		@Override
		public byte[] encode(short[] frame) {
			if (encoder == null) {
				encoder = api.createEncoder();
			}
			return encoder.encode(frame);
		}

		@Override
		public short[] decode(byte[] packet) {
			if (decoder == null) {
				decoder = api.createDecoder();
			}
			return decoder.decode(packet);
		}

		@Override
		public void close() {
			if (encoder != null) {
				encoder.close();
				encoder = null;
			}
			if (decoder != null) {
				decoder.close();
				decoder = null;
			}
		}
	}
}
