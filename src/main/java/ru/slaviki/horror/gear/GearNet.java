package ru.slaviki.horror.gear;

import java.util.List;
import java.util.UUID;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;

/** Все пакеты снаряжения */
public final class GearNet {
	private GearNet() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
		return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Gear.ID, name));
	}

	// ---------- планшет ----------

	/** alarmAgo - секунд с последнего сигнала, -1 - не было; here - в этом же измерении; yaw - куда смотрит; name - как её назвали игроки, обычно пусто */
	public record CamInfo(BlockPos pos, boolean here, float charge, int alarmAgo, float yaw, boolean light, String name, CamSpot spot) {
		public CamInfo(BlockPos pos, boolean here, float charge, int alarmAgo, float yaw) {
			this(pos, here, charge, alarmAgo, yaw, false, "", CamSpot.UNKNOWN);
		}
	}

	public record MarkInfo(int x, int z, String name, int color) {
	}

	public record FriendInfo(String name, int x, int z) {
	}

	public record TapeInfo(UUID id, String who, long day, int clock, boolean death, boolean hasAudio, int seconds) {
	}

	public record TabletState(int kind, String owner, float charge, List<CamInfo> cams, List<MarkInfo> marks, List<FriendInfo> friends,
			boolean monitor, boolean soundOn, boolean nightMode, boolean monitorOn, List<TapeInfo> tapes) implements CustomPacketPayload {
		/** Открыть экран, обновить открытый, показать замок, закрыть */
		public static final int OPEN = 0, UPDATE = 1, LOCKED = 2, CLOSED = 3;
		public static final Type<TabletState> TYPE = GearNet.type("tablet");
		static final StreamCodec<FriendlyByteBuf, TabletState> CODEC = CustomPacketPayload.codec(TabletState::write, TabletState::read);

		public TabletState(int kind, String owner, float charge, List<CamInfo> cams, List<MarkInfo> marks, List<FriendInfo> friends) {
			this(kind, owner, charge, cams, marks, friends, false, false, false, false, List.of());
		}

		public TabletState(int kind, String owner, float charge, List<CamInfo> cams, List<MarkInfo> marks, List<FriendInfo> friends,
				boolean monitor, boolean soundOn, boolean nightMode, boolean monitorOn) {
			this(kind, owner, charge, cams, marks, friends, monitor, soundOn, nightMode, monitorOn, List.of());
		}

		static TabletState locked(String owner) {
			return new TabletState(LOCKED, owner, 0, List.of(), List.of(), List.of());
		}

		static TabletState closed() {
			return new TabletState(CLOSED, "", 0, List.of(), List.of(), List.of());
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeByte(kind).writeFloat(charge);
			buf.writeUtf(owner);
			buf.writeCollection(cams, (to, cam) -> {
				to.writeBlockPos(cam.pos).writeBoolean(cam.here).writeFloat(cam.charge);
				to.writeInt(cam.alarmAgo).writeFloat(cam.yaw).writeBoolean(cam.light);
				to.writeUtf(cam.name).writeUtf(cam.spot.kind()).writeUtf(cam.spot.site()).writeVarInt(cam.spot.height() + 1024);
			});
			buf.writeCollection(marks, (to, mark) -> {
				to.writeInt(mark.x).writeInt(mark.z).writeInt(mark.color);
				to.writeUtf(mark.name);
			});
			buf.writeCollection(friends, (to, friend) -> {
				to.writeInt(friend.x).writeInt(friend.z);
				to.writeUtf(friend.name);
			});
			buf.writeBoolean(monitor).writeBoolean(soundOn).writeBoolean(nightMode).writeBoolean(monitorOn);
			buf.writeCollection(tapes, (to, tape) -> {
				to.writeUUID(tape.id).writeUtf(tape.who, 64).writeVarLong(tape.day).writeVarInt(tape.clock);
				to.writeBoolean(tape.death).writeBoolean(tape.hasAudio).writeVarInt(tape.seconds);
			});
		}

		private static TabletState read(FriendlyByteBuf buf) {
			int kind = buf.readByte();
			float charge = buf.readFloat();
			return new TabletState(kind, buf.readUtf(), charge,
					buf.readList(from -> new CamInfo(from.readBlockPos(), from.readBoolean(), from.readFloat(), from.readInt(), from.readFloat(), from.readBoolean(),
							from.readUtf(), new CamSpot(from.readUtf(), from.readUtf(), from.readVarInt() - 1024))),
					buf.readList(from -> {
						int x = from.readInt(), z = from.readInt(), color = from.readInt();
						return new MarkInfo(x, z, from.readUtf(), color);
					}),
					buf.readList(from -> {
						int x = from.readInt(), z = from.readInt();
						return new FriendInfo(from.readUtf(), x, z);
					}),
					buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
					buf.readList(from -> new TapeInfo(from.readUUID(), from.readUtf(64), from.readVarLong(), from.readVarInt(),
							from.readBoolean(), from.readBoolean(), from.readVarInt())));
		}

		@Override
		public Type<TabletState> type() {
			return TYPE;
		}
	}

	/** Камера включена, смотри отсюда. Приходит ещё раз, если камеру повернули. */
	public record WatchStart(int index, BlockPos pos, float yaw, float pitch) implements CustomPacketPayload {
		public static final Type<WatchStart> TYPE = GearNet.type("watch_start");
		static final StreamCodec<FriendlyByteBuf, WatchStart> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.index).writeBlockPos(p.pos);
			buf.writeFloat(p.yaw).writeFloat(p.pitch);
		}, buf -> new WatchStart(buf.readVarInt(), buf.readBlockPos(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<WatchStart> type() {
			return TYPE;
		}
	}

	public record WatchStop() implements CustomPacketPayload {
		public static final WatchStop INSTANCE = new WatchStop();
		public static final Type<WatchStop> TYPE = GearNet.type("watch_stop");
		static final StreamCodec<FriendlyByteBuf, WatchStop> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<WatchStop> type() {
			return TYPE;
		}
	}

	/** Кто крутит камеру, в которую игрок смотрит. free - он сам может её повернуть: никто не крутит или крутит он */
	public record Steer(int index, boolean free, String driver) implements CustomPacketPayload {
		public static final Type<Steer> TYPE = GearNet.type("steer");
		static final StreamCodec<FriendlyByteBuf, Steer> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.index).writeBoolean(p.free);
			buf.writeUtf(p.driver);
		}, buf -> new Steer(buf.readVarInt(), buf.readBoolean(), buf.readUtf()));

		@Override
		public Type<Steer> type() {
			return TYPE;
		}
	}

	/** Что игрок нажал: index камеры, UNWATCH - выключить камеру, CLOSE - убрать планшет, -3..-5 - кнопки настенного монитора.*/
	public record TabletAction(int action) implements CustomPacketPayload {
		public static final int CLOSE = -2, UNWATCH = -1, TOGGLE_NIGHT = -3, TOGGLE_SOUND = -4, TOGGLE_POWER = -5;
		public static final int TOGGLE_LIGHT = -6, CAM_PING = -7;
		public static final Type<TabletAction> TYPE = GearNet.type("tablet_action");
		static final StreamCodec<FriendlyByteBuf, TabletAction> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeByte(p.action), buf -> new TabletAction(buf.readByte()));

		@Override
		public Type<TabletAction> type() {
			return TYPE;
		}
	}

	/** Назвать камеру из своего списка. Пустое имя возвращает то, что планшет придумал сам */
	public record NameCam(int index, String name) implements CustomPacketPayload {
		public static final int LENGTH = 24;
		public static final Type<NameCam> TYPE = GearNet.type("name_cam");
		static final StreamCodec<FriendlyByteBuf, NameCam> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.index).writeUtf(p.name, LENGTH),
				buf -> new NameCam(buf.readVarInt(), buf.readUtf(LENGTH)));

		@Override
		public Type<NameCam> type() {
			return TYPE;
		}
	}

	/** Повернуть ту камеру, в которую сейчас смотрит: yaw в градусах, step - наклон по 15 градусов */
	public record Aim(float yaw, int step) implements CustomPacketPayload {
		public static final Type<Aim> TYPE = GearNet.type("aim");
		static final StreamCodec<FriendlyByteBuf, Aim> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeFloat(p.yaw).writeByte(p.step), buf -> new Aim(buf.readFloat(), buf.readByte()));

		@Override
		public Type<Aim> type() {
			return TYPE;
		}
	}

	/** Метка этого мира, по ней клиент хранит карту */
	public record World(UUID id) implements CustomPacketPayload {
		public static final Type<World> TYPE = GearNet.type("world");
		static final StreamCodec<FriendlyByteBuf, World> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUUID(p.id), buf -> new World(buf.readUUID()));

		@Override
		public Type<World> type() {
			return TYPE;
		}
	}

	// ---------- метка ----------

	public record AskName(BlockPos pos) implements CustomPacketPayload {
		public static final Type<AskName> TYPE = GearNet.type("ask_name");
		static final StreamCodec<FriendlyByteBuf, AskName> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeBlockPos(p.pos), buf -> new AskName(buf.readBlockPos()));

		@Override
		public Type<AskName> type() {
			return TYPE;
		}
	}

	public record GiveName(BlockPos pos, String name) implements CustomPacketPayload {
		public static final Type<GiveName> TYPE = GearNet.type("give_name");
		static final StreamCodec<FriendlyByteBuf, GiveName> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos);
			buf.writeUtf(p.name, 64);
		}, buf -> new GiveName(buf.readBlockPos(), buf.readUtf(64)));

		@Override
		public Type<GiveName> type() {
			return TYPE;
		}
	}

	// ---------- кассеты ----------

	/** Клавиша «сохранить» */
	public record SaveTape() implements CustomPacketPayload {
		public static final SaveTape INSTANCE = new SaveTape();
		public static final Type<SaveTape> TYPE = GearNet.type("save_tape");
		static final StreamCodec<FriendlyByteBuf, SaveTape> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<SaveTape> type() {
			return TYPE;
		}
	}

	/** Сервер ждёт последние столько-то кадров для кассеты id */
	public record AskFrames(UUID id, int count) implements CustomPacketPayload {
		public static final Type<AskFrames> TYPE = GearNet.type("ask_frames");
		static final StreamCodec<FriendlyByteBuf, AskFrames> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			buf.writeVarInt(p.count);
		}, buf -> new AskFrames(buf.readUUID(), buf.readVarInt()));

		@Override
		public Type<AskFrames> type() {
			return TYPE;
		}
	}

	/** Один кадр от игрока серверу. left - сколько ещё осталось, 0 - последний */
	public record SendFrame(UUID id, int left, Tape.Frame frame) implements CustomPacketPayload {
		public static final Type<SendFrame> TYPE = GearNet.type("send_frame");
		static final StreamCodec<FriendlyByteBuf, SendFrame> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			buf.writeVarInt(p.left);
			p.frame.write(buf);
		}, buf -> new SendFrame(buf.readUUID(), buf.readVarInt(), Tape.Frame.read(buf)));

		@Override
		public Type<SendFrame> type() {
			return TYPE;
		}
	}

	public record Speaker(Holder<SoundEvent> sound, float volume, float pitch, long seed, int holder) implements CustomPacketPayload {
		public static final Type<GearNet.Speaker> TYPE = GearNet.type("speaker");
		static final StreamCodec<RegistryFriendlyByteBuf, GearNet.Speaker> CODEC = CustomPacketPayload.codec((p, buf) -> {
			SoundEvent.STREAM_CODEC.encode(buf, p.sound);
			buf.writeFloat(p.volume).writeFloat(p.pitch).writeLong(p.seed);
			buf.writeVarInt(p.holder);
		}, buf -> new GearNet.Speaker(SoundEvent.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(), buf.readLong(), buf.readVarInt()));

		@Override
		public Type<GearNet.Speaker> type() {
			return TYPE;
		}
	}

	/** Звук из динамика настенного монитора в мире */
	public record MonitorSpeaker(BlockPos monitorPos, Holder<SoundEvent> sound, float volume, float pitch, long seed) implements CustomPacketPayload {
		public static final Type<MonitorSpeaker> TYPE = GearNet.type("monitor_speaker");
		static final StreamCodec<RegistryFriendlyByteBuf, MonitorSpeaker> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.monitorPos);
			SoundEvent.STREAM_CODEC.encode(buf, p.sound);
			buf.writeFloat(p.volume).writeFloat(p.pitch).writeLong(p.seed);
		}, buf -> new MonitorSpeaker(buf.readBlockPos(), SoundEvent.STREAM_CODEC.decode(buf), buf.readFloat(), buf.readFloat(), buf.readLong()));

		@Override
		public Type<MonitorSpeaker> type() {
			return TYPE;
		}
	}

	/** Активная камера настенного монитора для клиентского рендера */
	public record MonitorFeed(BlockPos monitorPos, GlobalPos camPos, float yaw, float pitch, boolean active, boolean night) implements CustomPacketPayload {
		public static final Type<MonitorFeed> TYPE = GearNet.type("monitor_feed");
		static final StreamCodec<FriendlyByteBuf, MonitorFeed> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.monitorPos);
			buf.writeBoolean(p.camPos != null);
			if (p.camPos != null) {
				buf.writeGlobalPos(p.camPos);
			}
			buf.writeFloat(p.yaw).writeFloat(p.pitch);
			buf.writeBoolean(p.active).writeBoolean(p.night);
		}, buf -> {
			BlockPos monitorPos = buf.readBlockPos();
			GlobalPos camPos = buf.readBoolean() ? buf.readGlobalPos() : null;
			return new MonitorFeed(monitorPos, camPos, buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readBoolean());
		});

		@Override
		public Type<MonitorFeed> type() {
			return TYPE;
		}
	}

	/** Открыть телевизор или плеер монитора. frames - сколько кадров придёт, 0 - кассета пуста */
	public record PlayTape(UUID id, Tape.Label label, int frames, boolean death, int voiceRate, int voiceBytes, boolean hasAudio) implements CustomPacketPayload {
		public static final Type<PlayTape> TYPE = GearNet.type("play_tape");
		static final StreamCodec<FriendlyByteBuf, PlayTape> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			p.label.write(buf);
			buf.writeVarInt(p.frames);
			buf.writeBoolean(p.death);
			buf.writeVarInt(p.voiceRate);
			buf.writeVarInt(p.voiceBytes);
			buf.writeBoolean(p.hasAudio);
		}, buf -> new PlayTape(buf.readUUID(), Tape.Label.read(buf), buf.readVarInt(),
				buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));

		public PlayTape(UUID id, Tape.Label label, int frames) {
			this(id, label, frames, false, 0, 0, false);
		}

		@Override
		public Type<PlayTape> type() {
			return TYPE;
		}
	}

	/** Кассета на стене: её видят и слышат все рядом с монитором. tape null - показ окончен. Кадры, звуки и голос идут теми же пакетами */
	public record WallTape(BlockPos pos, PlayTape tape) implements CustomPacketPayload {
		public static final Type<WallTape> TYPE = GearNet.type("wall_tape");
		static final StreamCodec<FriendlyByteBuf, WallTape> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos).writeBoolean(p.tape != null);
			if (p.tape != null) {
				PlayTape.CODEC.encode(buf, p.tape);
			}
		}, buf -> new WallTape(buf.readBlockPos(), buf.readBoolean() ? PlayTape.CODEC.decode(buf) : null));

		@Override
		public Type<WallTape> type() {
			return TYPE;
		}
	}

	/** Тот, кто держит пульт, поставил паузу или перемотал: остальные у стены видят то же самое. Ходит в обе стороны */
	public record TapeAt(UUID id, int frame, boolean playing) implements CustomPacketPayload {
		public static final Type<TapeAt> TYPE = GearNet.type("tape_at");
		static final StreamCodec<FriendlyByteBuf, TapeAt> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUUID(p.id).writeVarInt(p.frame).writeBoolean(p.playing),
				buf -> new TapeAt(buf.readUUID(), buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<TapeAt> type() {
			return TYPE;
		}
	}

	public record TapeSounds(UUID id, List<Tape.SoundCue> cues) implements CustomPacketPayload {
		public static final Type<TapeSounds> TYPE = GearNet.type("tape_sounds");
		static final StreamCodec<FriendlyByteBuf, TapeSounds> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			buf.writeCollection(p.cues, (to, cue) -> cue.write(to));
		}, buf -> new TapeSounds(buf.readUUID(), buf.readList(Tape.SoundCue::read)));

		@Override
		public Type<TapeSounds> type() {
			return TYPE;
		}
	}

	public record TapeVoice(UUID id, int offset, byte[] data) implements CustomPacketPayload {
		public static final Type<TapeVoice> TYPE = GearNet.type("tape_voice");
		static final StreamCodec<FriendlyByteBuf, TapeVoice> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			buf.writeVarInt(p.offset);
			buf.writeByteArray(p.data);
		}, buf -> new TapeVoice(buf.readUUID(), buf.readVarInt(), buf.readByteArray(40_000)));

		@Override
		public Type<TapeVoice> type() {
			return TYPE;
		}
	}

	/** Запрос с настенного монитора: включить запись из архива мира */
	public record WatchTape(UUID id) implements CustomPacketPayload {
		public static final Type<WatchTape> TYPE = GearNet.type("watch_tape");
		static final StreamCodec<FriendlyByteBuf, WatchTape> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUUID(p.id), buf -> new WatchTape(buf.readUUID()));

		@Override
		public Type<WatchTape> type() {
			return TYPE;
		}
	}

	public record TapeFrames(UUID id, List<Tape.Frame> frames) implements CustomPacketPayload {
		public static final Type<TapeFrames> TYPE = GearNet.type("tape_frames");
		static final StreamCodec<FriendlyByteBuf, TapeFrames> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUUID(p.id);
			buf.writeCollection(p.frames, (to, frame) -> frame.write(to));
		}, buf -> new TapeFrames(buf.readUUID(), buf.readList(Tape.Frame::read)));

		@Override
		public Type<TapeFrames> type() {
			return TYPE;
		}
	}

	public record StopTape() implements CustomPacketPayload {
		public static final StopTape INSTANCE = new StopTape();
		public static final Type<StopTape> TYPE = GearNet.type("stop_tape");
		static final StreamCodec<FriendlyByteBuf, StopTape> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<StopTape> type() {
			return TYPE;
		}
	}

	static void init() {
		PayloadTypeRegistry<RegistryFriendlyByteBuf> toClient = PayloadTypeRegistry.playS2C();
		toClient.register(GearNet.TabletState.TYPE, GearNet.TabletState.CODEC);
		toClient.register(GearNet.WatchStart.TYPE, GearNet.WatchStart.CODEC);
		toClient.register(GearNet.WatchStop.TYPE, GearNet.WatchStop.CODEC);
		toClient.register(GearNet.Steer.TYPE, GearNet.Steer.CODEC);
		toClient.register(GearNet.Speaker.TYPE, GearNet.Speaker.CODEC);
		toClient.register(GearNet.MonitorSpeaker.TYPE, GearNet.MonitorSpeaker.CODEC);
		toClient.register(GearNet.MonitorFeed.TYPE, GearNet.MonitorFeed.CODEC);
		toClient.register(GearNet.World.TYPE, GearNet.World.CODEC);
		toClient.register(GearNet.AskName.TYPE, GearNet.AskName.CODEC);
		toClient.register(GearNet.AskFrames.TYPE, GearNet.AskFrames.CODEC);
		toClient.register(GearNet.PlayTape.TYPE, GearNet.PlayTape.CODEC);
		toClient.register(GearNet.WallTape.TYPE, GearNet.WallTape.CODEC);
		toClient.register(GearNet.TapeAt.TYPE, GearNet.TapeAt.CODEC);
		toClient.register(GearNet.TapeFrames.TYPE, GearNet.TapeFrames.CODEC);
		toClient.register(GearNet.TapeSounds.TYPE, GearNet.TapeSounds.CODEC);
		toClient.register(GearNet.TapeVoice.TYPE, GearNet.TapeVoice.CODEC);
		PayloadTypeRegistry<RegistryFriendlyByteBuf> toServer = PayloadTypeRegistry.playC2S();
		toServer.register(GearNet.TabletAction.TYPE, GearNet.TabletAction.CODEC);
		toServer.register(GearNet.NameCam.TYPE, GearNet.NameCam.CODEC);
		toServer.register(GearNet.Aim.TYPE, GearNet.Aim.CODEC);
		toServer.register(GearNet.GiveName.TYPE, GearNet.GiveName.CODEC);
		toServer.register(GearNet.SaveTape.TYPE, GearNet.SaveTape.CODEC);
		toServer.register(GearNet.SendFrame.TYPE, GearNet.SendFrame.CODEC);
		toServer.register(GearNet.TapeAt.TYPE, GearNet.TapeAt.CODEC);
		toServer.register(GearNet.StopTape.TYPE, GearNet.StopTape.CODEC);
		toServer.register(GearNet.WatchTape.TYPE, GearNet.WatchTape.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GearNet.TabletAction.TYPE, (p, context) -> {
			switch (p.action) {
				case GearNet.TabletAction.CLOSE:
					Watch.putAway(context.player());
					break;
				case GearNet.TabletAction.UNWATCH:
					Watch.unwatch(context.player());
					break;
				case GearNet.TabletAction.TOGGLE_LIGHT, GearNet.TabletAction.CAM_PING:
					Watch.camAction(context.player(), p.action);
					break;
				case GearNet.TabletAction.TOGGLE_NIGHT, GearNet.TabletAction.TOGGLE_SOUND, GearNet.TabletAction.TOGGLE_POWER:
					Watch.monitorAction(context.player(), p.action);
					break;
				default:
					Watch.watch(context.player(), p.action);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(GearNet.NameCam.TYPE, (p, context) -> Watch.name(context.player(), p.index, p.name));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.Aim.TYPE, (p, context) -> Watch.aim(context.player(), p.yaw, p.step));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.GiveName.TYPE, (p, context) -> {
			ServerLevel level = context.player().serverLevel();
			if (level.isLoaded(p.pos) && level.getBlockEntity(p.pos) instanceof MarkerEntity marker) {
				marker.sign(context.player(), p.name);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(GearNet.SaveTape.TYPE, (p, context) -> Tapes.save(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.SendFrame.TYPE, (p, context) -> Tapes.receive(context.player(), p.id, p.frame, p.left));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.TapeAt.TYPE, (p, context) -> Tapes.at(context.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.StopTape.TYPE, (p, context) -> Tapes.stop(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(GearNet.WatchTape.TYPE, (p, context) -> Watch.playArchiveTape(context.player(), p.id));
	}

	/** Игроку без мода (и игроку из автотестов) ничего не шлём */
	public static void send(ServerPlayer player, CustomPacketPayload payload) {
		if (ServerPlayNetworking.canSend(player, payload.type())) {
			ServerPlayNetworking.send(player, payload);
		}
	}
}
