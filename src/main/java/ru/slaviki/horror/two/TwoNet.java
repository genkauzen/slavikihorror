package ru.slaviki.horror.two;

import java.util.ArrayList;
import java.util.List;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public final class TwoNet {
	/** Что просит клиент: картину журнала, следить за побочным, метку-путь, ответ на вопрос, «открыл карту» */
	public static final int VIEW = 0, TRACK = 1, WAY = 2, ANSWER = 3, MAP = 4;

	private TwoNet() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
		return new CustomPacketPayload.Type<>(TwoInit.id(name));
	}

	/** Точки, которые сейчас можно трогать */
	public record Hot(List<BlockPos> all) implements CustomPacketPayload {
		public static final Type<Hot> TYPE = TwoNet.type("hot");
		static final StreamCodec<ByteBuf, Hot> CODEC = BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(64)).map(Hot::new, Hot::all);

		@Override
		public Type<Hot> type() {
			return TYPE;
		}
	}

	/** Дорога до цели: x, z, x, z... Пусто - стрелка смотрит прямо на цель */
	public record Road(List<Integer> dots) implements CustomPacketPayload {
		public static final Type<Road> TYPE = TwoNet.type("road");
		static final StreamCodec<ByteBuf, Road> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(4096)).map(Road::new, Road::dots);

		@Override
		public Type<Road> type() {
			return TYPE;
		}
	}

	/** Мгла: дальше far блоков не видно, держится ticks */
	public record Murk(float far, int ticks) implements CustomPacketPayload {
		public static final Type<Murk> TYPE = TwoNet.type("murk");
		static final StreamCodec<ByteBuf, Murk> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Murk::far, ByteBufCodecs.VAR_INT, Murk::ticks, Murk::new);

		@Override
		public Type<Murk> type() {
			return TYPE;
		}
	}

	/** Плашка сверху: kind - case, place или done */
	public record Banner(String kind, Component title, Component line) implements CustomPacketPayload {
		public static final Type<Banner> TYPE = TwoNet.type("banner");
		static final StreamCodec<RegistryFriendlyByteBuf, Banner> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Banner::kind,
				ComponentSerialization.STREAM_CODEC, Banner::title, ComponentSerialization.STREAM_CODEC, Banner::line, Banner::new);

		@Override
		public Type<Banner> type() {
			return TYPE;
		}
	}

	/** Вопрос с вариантами: Name, Count, Args */
	public record Ask(CompoundTag view) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = TwoNet.type("ask");
		static final StreamCodec<ByteBuf, Ask> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Ask::new, Ask::view);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Вкладка журнала, см. Chapter.view */
	public record View(CompoundTag view) implements CustomPacketPayload {
		public static final Type<View> TYPE = TwoNet.type("view");
		static final StreamCodec<ByteBuf, View> CODEC = ByteBufCodecs.COMPOUND_TAG.map(View::new, View::view);

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	/** Открыть найденный лист */
	public record Open(String leaf) implements CustomPacketPayload {
		public static final Type<Open> TYPE = TwoNet.type("leaf");
		static final StreamCodec<ByteBuf, Open> CODEC = ByteBufCodecs.STRING_UTF8.map(Open::new, Open::leaf);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	public record Act(int op, int arg, String text) implements CustomPacketPayload {
		public static final Type<Act> TYPE = TwoNet.type("act");
		static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::op, ByteBufCodecs.VAR_INT, Act::arg, ByteBufCodecs.stringUtf8(64), Act::text, Act::new);

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry.playS2C().register(Hot.TYPE, Hot.CODEC);
		PayloadTypeRegistry.playS2C().register(Road.TYPE, Road.CODEC);
		PayloadTypeRegistry.playS2C().register(Murk.TYPE, Murk.CODEC);
		PayloadTypeRegistry.playS2C().register(Banner.TYPE, Banner.CODEC);
		PayloadTypeRegistry.playS2C().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.playS2C().register(View.TYPE, View.CODEC);
		PayloadTypeRegistry.playS2C().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.playC2S().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (act, context) -> Chapter.of(context.server()).act(context.player(), act.op(), act.arg(), act.text()));
	}

	public static void send(ServerPlayer to, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(to, payload.type())) {
			ServerPlayNetworking.send(to, payload);
		}
	}

	static Road road(List<BlockPos> way) {
		List<Integer> dots = new ArrayList<>(way.size() * 2);
		for (BlockPos pos : way.subList(0, Math.min(way.size(), 2048))) {
			dots.add(pos.getX() & 0xFFFF);
			dots.add(pos.getZ() & 0xFFFF);
		}
		return new Road(dots);
	}
}
