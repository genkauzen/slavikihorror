package ru.slaviki.horror.voice;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundEvent;

public final class RadioNet {
	/** Клиент: кнопка «говорить» нажата или отпущена */
	public record Talk(boolean down) implements CustomPacketPayload {
		public static final Type<Talk> TYPE = new Type<>(Radios.id("talk"));
		public static final StreamCodec<ByteBuf, Talk> CODEC = ByteBufCodecs.BOOL.map(Talk::new, Talk::down);

		@Override
		public Type<Talk> type() {
			return TYPE;
		}
	}

	/** Станция в эфире: сколько тиков осталось, 0 - кончился. Только тому, кто его включил. */
	public record OnAir(int left) implements CustomPacketPayload {
		public static final Type<OnAir> TYPE = new Type<>(Radios.id("on_air"));
		public static final StreamCodec<ByteBuf, OnAir> CODEC = ByteBufCodecs.VAR_INT.map(OnAir::new, OnAir::left);

		@Override
		public Type<OnAir> type() {
			return TYPE;
		}
	}

	/** Звук рядом с говорящим. holder -1 - из своей рации, иначе из рации этого игрока; at - из станции в этом месте, null - не из станции. */
	public record Sound(Holder<SoundEvent> sound, float volume, float pitch, long seed, Jam jam, int holder, BlockPos at) implements CustomPacketPayload {
		public static final Type<Sound> TYPE = new Type<>(Radios.id("sound"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sound> CODEC = CustomPacketPayload.codec((p, buf) -> {
			SoundEvent.STREAM_CODEC.encode(buf, p.sound);
			buf.writeFloat(p.volume).writeFloat(p.pitch).writeFloat(p.jam.haze()).writeFloat(p.jam.him());
			buf.writeLong(p.seed).writeVarInt(p.holder);
			buf.writeNullable(p.at, BlockPos.STREAM_CODEC);
		}, buf -> {
			Holder<SoundEvent> sound = SoundEvent.STREAM_CODEC.decode(buf);
			float volume = buf.readFloat(), pitch = buf.readFloat();
			Jam jam = new Jam(buf.readFloat(), buf.readFloat());
			return new Sound(sound, volume, pitch, buf.readLong(), jam, buf.readVarInt(), buf.readNullable(BlockPos.STREAM_CODEC));
		});

		@Override
		public Type<Sound> type() {
			return TYPE;
		}
	}

	private RadioNet() {
	}

	static void init() {
		PayloadTypeRegistry.playC2S().register(Talk.TYPE, Talk.CODEC);
		PayloadTypeRegistry.playS2C().register(Sound.TYPE, Sound.CODEC);
		PayloadTypeRegistry.playS2C().register(OnAir.TYPE, OnAir.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Talk.TYPE, (talk, context) -> {
			Voice voice = Voice.current();
			if (voice != null) {
				voice.air.press(context.player(), talk.down());
			}
		});
	}
}
