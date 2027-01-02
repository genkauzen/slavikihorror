package ru.slaviki.horror.story;

import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Сервер присылает готовую картину, клиент её рисует и просит действия */
public final class StoryNet {
	public static final int REFRESH = 0;
	public static final int WRITE = 1;
	public static final int WATCH = 2, ADMIT = 3, REFUSE = 4, COUNT = 5;

	private StoryNet() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
		return new CustomPacketPayload.Type<>(StoryInit.id(name));
	}

	public record OpenNote(int id) implements CustomPacketPayload {
		public static final Type<OpenNote> TYPE = StoryNet.type("open_note");
		public static final StreamCodec<ByteBuf, OpenNote> CODEC = ByteBufCodecs.VAR_INT.map(OpenNote::new, OpenNote::id);

		@Override
		public Type<OpenNote> type() {
			return TYPE;
		}
	}

	/** Памятка из бочки, см. MemoItem */
	public record OpenMemo(java.util.List<Integer> post) implements CustomPacketPayload {
		public static final Type<OpenMemo> TYPE = StoryNet.type("open_memo");
		public static final StreamCodec<ByteBuf, OpenMemo> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)).map(OpenMemo::new, OpenMemo::post);

		@Override
		public Type<OpenMemo> type() {
			return TYPE;
		}
	}

	public record OpenJournal(CompoundTag view) implements CustomPacketPayload {
		public static final Type<OpenJournal> TYPE = StoryNet.type("open_journal");
		public static final StreamCodec<ByteBuf, OpenJournal> CODEC = ByteBufCodecs.COMPOUND_TAG.map(OpenJournal::new, OpenJournal::view);

		@Override
		public Type<OpenJournal> type() {
			return TYPE;
		}
	}

	/** open - открыть экран; иначе только обновить уже открытый */
	public record TerminalView(BlockPos pos, boolean open, CompoundTag view) implements CustomPacketPayload {
		public static final Type<TerminalView> TYPE = StoryNet.type("terminal");
		public static final StreamCodec<ByteBuf, TerminalView> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, TerminalView::pos,
				ByteBufCodecs.BOOL, TerminalView::open, ByteBufCodecs.COMPOUND_TAG, TerminalView::view, TerminalView::new);

		@Override
		public Type<TerminalView> type() {
			return TYPE;
		}
	}

	public record TerminalAct(BlockPos pos, int action, String text) implements CustomPacketPayload {
		public static final Type<TerminalAct> TYPE = StoryNet.type("terminal_act");
		public static final StreamCodec<ByteBuf, TerminalAct> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, TerminalAct::pos,
				ByteBufCodecs.VAR_INT, TerminalAct::action, ByteBufCodecs.stringUtf8(256), TerminalAct::text, TerminalAct::new);

		@Override
		public Type<TerminalAct> type() {
			return TYPE;
		}
	}

	/** Эфир прежней смены: что пришло и что можно ответить */
	public record ShiftView(CompoundTag view) implements CustomPacketPayload {
		public static final Type<ShiftView> TYPE = StoryNet.type("shift");
		public static final StreamCodec<ByteBuf, ShiftView> CODEC = ByteBufCodecs.COMPOUND_TAG.map(ShiftView::new, ShiftView::view);

		@Override
		public Type<ShiftView> type() {
			return TYPE;
		}
	}

	/** 0 - показать, иначе ответ, см. Shift.TOOK и Shift.REFUSED */
	public record ShiftAct(int answer) implements CustomPacketPayload {
		public static final Type<ShiftAct> TYPE = StoryNet.type("shift_act");
		public static final StreamCodec<ByteBuf, ShiftAct> CODEC = ByteBufCodecs.VAR_INT.map(ShiftAct::new, ShiftAct::answer);

		@Override
		public Type<ShiftAct> type() {
			return TYPE;
		}
	}

	/** open - открыть экран станции; иначе только обновить уже открытый. Close в view - закрыть. */
	public record RadioView(BlockPos pos, boolean open, CompoundTag view) implements CustomPacketPayload {
		public static final Type<RadioView> TYPE = StoryNet.type("radio");
		public static final StreamCodec<ByteBuf, RadioView> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, RadioView::pos,
				ByteBufCodecs.BOOL, RadioView::open, ByteBufCodecs.COMPOUND_TAG, RadioView::view, RadioView::new);

		@Override
		public Type<RadioView> type() {
			return TYPE;
		}
	}

	public record RadioAct(BlockPos pos, int action, int value) implements CustomPacketPayload {
		public static final Type<RadioAct> TYPE = StoryNet.type("radio_act");
		public static final StreamCodec<ByteBuf, RadioAct> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, RadioAct::pos,
				ByteBufCodecs.VAR_INT, RadioAct::action, ByteBufCodecs.VAR_INT, RadioAct::value, RadioAct::new);

		@Override
		public Type<RadioAct> type() {
			return TYPE;
		}
	}

	/** Какие вышки светятся и насколько ярко, см. Towers.lights */
	public record Lights(java.util.Map<BlockPos, Float> all) implements CustomPacketPayload {
		public static final Type<Lights> TYPE = StoryNet.type("lights");
		public static final StreamCodec<ByteBuf, Lights> CODEC = ByteBufCodecs.<ByteBuf, BlockPos, Float, java.util.Map<BlockPos, Float>>map(
				java.util.HashMap::new, BlockPos.STREAM_CODEC, ByteBufCodecs.FLOAT).map(Lights::new, Lights::all);

		@Override
		public Type<Lights> type() {
			return TYPE;
		}
	}

	/** Строка цели на экране: главное и одно рядом, см. Goals.packet */
	public record Goal(CompoundTag view) implements CustomPacketPayload {
		public static final Type<Goal> TYPE = StoryNet.type("goal");
		public static final StreamCodec<ByteBuf, Goal> CODEC = ByteBufCodecs.COMPOUND_TAG.map(Goal::new, Goal::view);

		@Override
		public Type<Goal> type() {
			return TYPE;
		}
	}

	static void init() {
		Status.init();
		PayloadTypeRegistry.playS2C().register(Goal.TYPE, Goal.CODEC);
		PayloadTypeRegistry.playS2C().register(Lights.TYPE, Lights.CODEC);
		PayloadTypeRegistry.playS2C().register(RadioView.TYPE, RadioView.CODEC);
		PayloadTypeRegistry.playC2S().register(RadioAct.TYPE, RadioAct.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RadioAct.TYPE, (payload, context) ->
				RadioStation.act(context.player(), payload.pos(), payload.action(), payload.value()));
		PayloadTypeRegistry.playS2C().register(ShiftView.TYPE, ShiftView.CODEC);
		PayloadTypeRegistry.playC2S().register(ShiftAct.TYPE, ShiftAct.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ShiftAct.TYPE, (payload, context) -> {
			Shift shift = Story.of(context.player().serverLevel()).shift();
			shift.answer(context.player(), payload.answer());
			send(context.player(), new ShiftView(shift.view(context.player())));
		});
		PayloadTypeRegistry.playS2C().register(OpenNote.TYPE, OpenNote.CODEC);
		PayloadTypeRegistry.playS2C().register(ParkMap.View.TYPE, ParkMap.View.CODEC);
		PayloadTypeRegistry.playS2C().register(ru.slaviki.horror.story.trail.TrapBlock.View.TYPE, ru.slaviki.horror.story.trail.TrapBlock.View.CODEC);
		PayloadTypeRegistry.playS2C().register(OpenMemo.TYPE, OpenMemo.CODEC);
		PayloadTypeRegistry.playS2C().register(OpenJournal.TYPE, OpenJournal.CODEC);
		PayloadTypeRegistry.playS2C().register(TerminalView.TYPE, TerminalView.CODEC);
		PayloadTypeRegistry.playC2S().register(TerminalAct.TYPE, TerminalAct.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TerminalAct.TYPE, (payload, context) ->
				Terminal.act(context.player(), payload.pos(), payload.action(), payload.text()));
	}

	public static void send(ServerPlayer to, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(to, payload.type())) {
			ServerPlayNetworking.send(to, payload);
		}
	}
}
