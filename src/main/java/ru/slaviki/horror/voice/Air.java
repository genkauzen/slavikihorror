package ru.slaviki.horror.voice;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap.Types;

/** Эфир. Кто нажал кнопку, того слышат рации на том же канале; решает сервер, звук идёт в потоке live. */
public final class Air {
	/** Столько кадров после отпущенной кнопки ещё ждём последние слова, потом щелчок и хвост */
	private static final int LAG = 5, TAIL = 7;
	/** Слышно чужую рацию и насколько далеко рация выдаёт хозяина */
	public static final float AROUND = 8, NOISE = 12;
	/** Рация в рюкзаке: тише, без верхов и почти не выдаёт хозяина */
	private static final float PACKED = .5f, PACKED_NOISE = 4;
	/** Большая рация на столе слышна во всей кабине и на лестнице */
	public static final float ROOM = 18;

	public static final int ON_AIR = 6000;

	private static final int CABIN = 8;

	private static final int FLOOR = 5;

	private static final double NEARBY = 24.0;

	private static final int SQUELCH = 50;

	private static final short[] SILENCE = new short[Dsp.FRAME];

	/** Один слушатель одной передачи. Звуковую часть трогает только live. */
	private final class Link {
		final ServerPlayer holder;
		volatile Jam jam;
		volatile boolean company, stop, packed;
		/** Слышит говорящего и без рации или стоит у станции: то же самое в ухо с опозданием было бы эхом */
		volatile boolean mute;
		private final Dsp.Biquad cloth = Dsp.Biquad.low(Dsp.RATE, 1100, .7);
		final RadioFilter filter = new RadioFilter(Dsp.RATE, ThreadLocalRandom.current().nextLong());
		private Chat.Codec loud, soft;
		private Chat.Line ear, around;
		private int tail = -1;

		Link(ServerPlayer holder, Jam jam) {
			this.holder = holder;
			this.jam = jam;
			filter.click(true);
		}

	boolean step(Air.Session session, Air.Mix mix, boolean over) {
			Chat chat = Air.this.voice.chat();
			if (this.tail < 0 && (over || this.stop)) {
				this.tail = 7;
				this.filter.click(false);
			}

			if (this.tail == 0) {
				this.close();
				return false;
			}

			if (chat == null) {
				this.close();
				return this.tail < 0;
			}

			if (this.mute && this.tail > 0) {
				this.close();
				return false;
			}

			if (this.tail < 0 && (this.mute || session.mute())) {
				return true;
			}

			short[] out = this.filter.run(this.tail > 0 ? Air.SILENCE : mix.without(this.holder.getUUID()), this.jam);
			if (this.tail > 0 && --this.tail == 0) {
				for (int i = 0; i < out.length; i++) {
					out[i] = (short)(out[i] * (out.length - 1 - i) / out.length);
				}
			}

			if (this.packed) {
				for (int i = 0; i < out.length; i++) {
					out[i] = Dsp.clip(this.cloth.run(out[i]) * 0.5);
				}
			}

			if (this.loud == null) {
				this.loud = chat.codec();
				this.ear = chat.ear(this.holder);
			}

			ru.slaviki.horror.gear.TapeMic.voiceDirect(this.holder.getUUID(), out, this.packed ? 0.55f : 0.85f);
			this.ear.send(this.loud.encode(out));
			if (this.company && this.around == null) {
				this.soft = chat.codec();
				this.around = chat.around(this.holder, 8.0F, id -> !id.equals(this.holder.getUUID()) && !session.hears(id) && !session.near(id));
			}

			if (this.around != null && this.company) {
				for (int i = 0; i < out.length; i++) {
					out[i] = (short)(out[i] * 0.4F);
				}

				this.around.send(this.soft.encode(out));
			}

			return true;
		}

		

		void close() {
			if (loud != null) {
				ear.close();
				loud.close();
				loud = null;
			}
			if (around != null) {
				around.close();
				soft.close();
				around = null;
			}
		}
	}

	private static final class Mix {
		final short[] own;
		final Map<UUID, short[]> others = new HashMap<>();
		private short[] all;

		Mix(short[] own) {
			this.own = own;
		}

		boolean has(UUID owner) {
			return this.others.containsKey(owner);
		}

		short[] all() {
			return this.all == null ? (this.all = this.without(null)) : this.all;
		}

		short[] without(UUID owner) {
			if (!this.others.isEmpty() && (owner == null || this.has(owner))) {
				int[] sum = new int[this.own.length];

				for (int i = 0; i < sum.length; i++) {
					sum[i] = this.own[i];
				}

				this.others.forEach((id, pcm) -> {
					if (!id.equals(owner)) {
						for (int ix = 0; ix < sum.length; ix++) {
							sum[ix] += pcm[ix];
						}
					}
				});
				short[] out = new short[sum.length];

				for (int i = 0; i < out.length; i++) {
					out[i] = Dsp.clip(sum[i]);
				}

				return out;
			} else {
				return this.others.isEmpty() ? this.own : this.all();
			}
		}
	}

	private record Other(UUID owner, Frames frames) {
	}

	/** Стационарная рация на вышке: говорит в комнату, каждому своим потоком. Звуковую часть трогает только live. */
	private final class Speaker {

	final UUID id = UUID.randomUUID();
		final ServerLevel level;
		final Vec3 at;
		volatile Jam jam = Jam.CLEAR;
		volatile Set<UUID> near = Set.of();
		volatile boolean stop;
		private final RadioFilter filter = new RadioFilter(Dsp.RATE, ThreadLocalRandom.current().nextLong());
		private final Map<UUID, Chat.Line> lines = new HashMap<>();
		private Chat.Codec codec;
		private int tail = -1;

		Speaker(ServerLevel level, BlockPos pos) {
			this.level = level;
			at = pos.getCenter();
			filter.click(true);
		}

	boolean step(Air.Session session, Air.Mix mix, boolean over) {
			Chat chat = Air.this.voice.chat();
			if (this.tail < 0 && (over || this.stop)) {
				this.tail = 7;
				this.filter.click(false);
			}

			if (this.tail != 0 && chat != null) {
				if (this.tail < 0 && session.mute()) {
					return true;
				}

				byte[] packet = null;
				short[] out = this.filter.run(this.tail > 0 ? Air.SILENCE : mix.all(), this.jam);
				Air.this.voice.mics.hear(this.id, session.talker.getUUID(), this.level, this.at, 18.0, out);
				if (this.tail > 0) {
					this.tail--;
				}

				Set<UUID> now = this.near;
				this.lines.entrySet().removeIf(line -> {
					if (!now.contains(line.getKey())) {
						line.getValue().close();
						return true;
					} else {
						return false;
					}
				});

				for (UUID id : now) {
					if (!mix.has(id)) {
						if (packet == null) {
							this.codec = this.codec == null ? chat.codec() : this.codec;
							packet = this.codec.encode(out);
						}

						this.lines.computeIfAbsent(id, who -> chat.at(this.level, this.at, 18.0F, who)).send(packet);
					}
				}

				return true;
			} else {
				this.close();
				return this.tail < 0;
			}
		}

		

		void close() {
			lines.values().forEach(Chat.Line::close);
			lines.clear();
			if (codec != null) {
				codec.close();
				codec = null;
			}
		}
	}

	private final class Session {
		final ServerPlayer talker;
		/** Ушёл через портал с зажатой кнопкой - эфир закрыт: клиент о ней уже забыл */
		final net.minecraft.world.level.Level world;
		
		/** Громкость последних слов, для стрелки */
		volatile float heard;
		
		/** Говорит в стационарную рацию, а не в свою */
		final BlockPos desk;

	int left = 6000;
		final Map<BlockPos, Speaker> speakers = new ConcurrentHashMap<>();
		final Map<UUID, Link> links = new ConcurrentHashMap<>();
		/** Кто стоит рядом с микрофоном и слышит всё сам */
		volatile Set<UUID> beside = Set.of();
		/** Старые каналы доигрывают щелчок, когда слушатель ушёл или сменился */
		final List<Link> leaving = new CopyOnWriteArrayList<>();
		volatile boolean released;
		float budget = 6;

	final Frames mouth = new Frames();

	final Map<UUID, Air.Other> others = new HashMap<>();

	private volatile int silent;
		
		
		private int lag = LAG;

	Session(ServerPlayer talker, BlockPos desk) {
			this.talker = talker;
			this.world = talker.level();
			this.desk = desk;
		}

	Vec3 mic() {
			return this.desk == null ? this.talker.getEyePosition() : this.desk.getCenter();
		}

	boolean mute() {
			return this.desk != null && this.silent > 50;
		}

		

		boolean hears(UUID id) {
			return id.equals(talker.getUUID()) || links.containsKey(id);
		}

		/** Слышит эту передачу без своей рации: рядом сам говорящий или станция */
		boolean near(UUID id) {
			return beside.contains(id) || speakers.values().stream().anyMatch(speaker -> !speaker.stop && speaker.near.contains(id));
		}

		void drop(UUID id) {
			Link link = links.remove(id);
			if (link != null) {
				link.stop = true;
				leaving.add(link);
			}
		}

		

		/** false - всё доиграно */
		boolean step() {
			short[] pcm = this.mouth.next();
			Air.Mix mix = new Air.Mix(pcm == null ? Air.SILENCE : pcm);
			this.others.values().removeIf(other -> {
				short[] theirs = other.frames.next();
				if (theirs != null) {
					mix.others.put(other.owner, theirs);
				}

				return theirs == null && other.frames.empty();
			});
			this.silent = Air.loud(mix.all()) ? 0 : this.silent + 1;
			boolean over = this.released && this.lag-- <= 0 && (this.mouth.empty() || this.lag < -10);
			this.links.values().removeIf(link -> !link.step(this, mix, over));
			this.leaving.removeIf(link -> !link.step(this, mix, true));
			this.speakers.values().removeIf(speaker -> !speaker.step(this, mix, over));
			return !over || !this.links.isEmpty() || !this.leaving.isEmpty() || !this.speakers.isEmpty();
		}
	}

	private final class MimicStation {
		final UUID id = UUID.randomUUID();
		final BlockPos pos;
		final Vec3 at;
		final List<UUID> ears;
		final Map<UUID, Chat.Line> lines = new HashMap<>();

		MimicStation(BlockPos pos, List<UUID> ears) {
			this.pos = pos;
			this.at = pos.getCenter();
			this.ears = ears;
		}

		void close() {
			lines.values().forEach(Chat.Line::close);
			lines.clear();
		}
	}

	/** Синтетическая передача фразы друга по рации/ближайшим станциям. Звуковую часть трогает только live. */
	private final class Mimic {
		final ServerLevel level;
		final UUID speaker;
		final byte[][] frames;
		final ServerPlayer listener;
		final boolean handheld, muffled;
		final double gain;
		final float haze, him;
		final List<MimicStation> stations;
		private final Dsp.Biquad cloth = Dsp.Biquad.low(Dsp.RATE, 1100, .7);
		private final RadioFilter filter = new RadioFilter(Dsp.RATE, ThreadLocalRandom.current().nextLong());
		private Chat.Codec decodeCodec, earCodec, stationCodec;
		private Chat.Line ear;
		private int frame, tail = -1;

		Mimic(ServerLevel level, UUID speaker, byte[][] frames, ServerPlayer listener, boolean handheld, boolean muffled,
				float volume, float haze, float him, List<MimicStation> stations) {
			this.level = level;
			this.speaker = speaker;
			this.frames = frames;
			this.listener = listener;
			this.handheld = handheld;
			this.muffled = muffled;
			this.gain = Math.min(1, Math.sqrt(volume));
			this.haze = haze;
			this.him = him;
			this.stations = stations;
			this.filter.click(true);
		}

		boolean step() {
			Chat chat = Air.this.voice.chat();
			if (chat == null) {
				this.finish();
				return false;
			}
			if (this.tail < 0 && this.frame >= this.frames.length) {
				this.tail = TAIL;
				this.filter.click(false);
			}
			if (this.tail == 0) {
				this.finish();
				return false;
			}
			if (this.decodeCodec == null) {
				this.decodeCodec = chat.codec();
			}
			short[] pcm;
			if (this.tail > 0) {
				pcm = Air.SILENCE;
			} else {
				short[] raw = this.decodeCodec.decode(this.frames[this.frame++]);
				if (this.gain < 0.999) {
					pcm = new short[raw.length];
					for (int i = 0; i < raw.length; i++) {
						pcm[i] = Dsp.clip(raw[i] * this.gain);
					}
				} else {
					pcm = raw;
				}
			}
			short[] out = this.filter.run(pcm, this.haze, this.him);
			if (this.tail > 0 && --this.tail == 0) {
				for (int i = 0; i < out.length; i++) {
					out[i] = (short)(out[i] * (out.length - 1 - i) / out.length);
				}
			}
			if (!this.stations.isEmpty()) {
				byte[] packet = null;
				for (MimicStation station : this.stations) {
					Air.this.voice.mics.hear(station.id, this.speaker, this.level, station.at, ROOM, out);
					for (UUID id : station.ears) {
						if (packet == null) {
							this.stationCodec = this.stationCodec == null ? chat.codec() : this.stationCodec;
							packet = this.stationCodec.encode(out);
						}
						station.lines.computeIfAbsent(id, who -> chat.at(this.level, station.at, ROOM, who)).send(packet);
					}
				}
			}
			if (this.handheld) {
				short[] earPcm = out;
				if (this.muffled) {
					earPcm = new short[out.length];
					for (int i = 0; i < out.length; i++) {
						earPcm[i] = Dsp.clip(this.cloth.run(out[i]) * PACKED);
					}
				}
				if (this.earCodec == null) {
					this.earCodec = chat.codec();
					this.ear = chat.ear(this.listener);
				}
				this.ear.send(this.earCodec.encode(earPcm));
			}
			return true;
		}

		private void finish() {
			this.close();
			Air.this.voice.server.execute(() -> {
				if (Voice.current() != Air.this.voice) {
					return;
				}
				if (this.handheld && !this.listener.isRemoved()) {
					this.level.playSound(null, this.listener, Radios.KEY_UP, SoundSource.PLAYERS, 0.5F, 1.0F);
				}
				for (MimicStation station : this.stations) {
					this.level.playSound(null, station.pos, StoryInit.RADIO_TAIL, SoundSource.BLOCKS, 0.5F, 1.0F);
				}
				Air.this.lamps();
			});
		}

		void close() {
			if (this.ear != null) {
				this.ear.close();
				this.ear = null;
			}
			if (this.earCodec != null) {
				this.earCodec.close();
				this.earCodec = null;
			}
			this.stations.forEach(MimicStation::close);
			if (this.stationCodec != null) {
				this.stationCodec.close();
				this.stationCodec = null;
			}
			if (this.decodeCodec != null) {
				this.decodeCodec.close();
				this.decodeCodec = null;
			}
		}
	}

	private final Voice voice;
	/** Кто держит кнопку сейчас, меняет только сервер */
	private final Map<UUID, Session> talking = new ConcurrentHashMap<>();
	/** Все, у кого ещё есть звук */
	private final List<Session> sounding = new CopyOnWriteArrayList<>();
	/** Активные подменные передачи по ручным рациям и ближайшим станциям */
	private final List<Mimic> mimics = new CopyOnWriteArrayList<>();
	/** Куда уходят звуки вокруг, в тестах подменяется */
	public BiConsumer<ServerPlayer, RadioNet.Sound> post = (player, sound) -> {
		if (ServerPlayNetworking.canSend(player, RadioNet.Sound.TYPE)) {
			ServerPlayNetworking.send(player, sound);
		}
	};

	Air(Voice voice) {
		this.voice = voice;
	}

	// ---------- поток сервера ----------

	/** Нажата или отпущена кнопка «говорить» */
	public void press(ServerPlayer player, boolean down) {
		Air.Session old = this.talking.get(player.getUUID());
		if (!down) {
			if (old != null && old.desk == null) {
				this.release(player.getUUID());
			}
		} else if (ru.slaviki.horror.two.Chapter.mute(player.server, player.getUUID())) {
			player.displayClientMessage(net.minecraft.network.chat.Component.translatable("two.see.voice.mute"), true);
		} else if (player.isAlive() && !player.isSpectator()) {
			if (Radios.working(player) == null) {
				BlockPos desk = RadioBlock.near(player.level(), player.getEyePosition());
				if (desk != null) {
					this.toggle(player, desk);
				}
			} else if (old == null || old.talker != player) {
				this.start(new Air.Session(player, null));
			}
		}
	}

	public void toggle(ServerPlayer player, BlockPos station) {
		if (player.isAlive()
			&& !player.isSpectator()
			&& ru.slaviki.horror.park.Atlas.live(player.level(), station)
			&& player.canInteractWithBlock(station, 2.0)
			&& RadioBlock.hears(player.level().getBlockState(station))) {
			Air.Session on = this.at(player.level(), station);
			if (on != null) {
				this.release(on.talker.getUUID());
			} else if (ru.slaviki.horror.two.Chapter.mute(player.server, player.getUUID())) {
				player.displayClientMessage(net.minecraft.network.chat.Component.translatable("two.see.voice.mute"), true);
			} else {
				this.start(new Air.Session(player, station.immutable()));
			}
		}
	}

	public void stop(ServerLevel level, BlockPos station) {
		Air.Session on = this.at(level, station);
		if (on != null) {
			this.release(on.talker.getUUID());
		}
	}

	private Air.Session at(Level level, BlockPos station) {
		return this.talking.values().stream().filter(session -> station.equals(session.desk) && session.world == level).findFirst().orElse(null);
	}

	public int left(ServerLevel level, BlockPos station) {
		Air.Session on = this.at(level, station);
		return on == null ? 0 : on.left;
	}

	public ServerPlayer onAir(ServerLevel level, BlockPos station) {
		Air.Session on = this.at(level, station);
		return on == null ? null : on.talker;
	}

	void hurry(UUID talker, int left) {
		this.talking.get(talker).left = left;
	}

	private static boolean cabin(ServerPlayer player, BlockPos desk) {
		BlockPos at = player.blockPosition();
		return Math.max(Math.abs(at.getX() - desk.getX()), Math.abs(at.getZ() - desk.getZ())) <= 8 && Math.abs(at.getY() - desk.getY()) <= 5;
	}

	private static boolean holds(Air.Session session) {
		ServerPlayer player = session.talker;
		return session.desk == null
			? Radios.working(player) != null
			: --session.left > 0
				&& cabin(player, session.desk)
				&& ru.slaviki.horror.park.Atlas.live(player.level(), session.desk)
				&& RadioBlock.hears(player.level().getBlockState(session.desk));
	}

	private void tell(Air.Session session, int left) {
		if (session.desk != null && !session.talker.hasDisconnected() && ServerPlayNetworking.canSend(session.talker, RadioNet.OnAir.TYPE)) {
			ServerPlayNetworking.send(session.talker, new RadioNet.OnAir(left));
		}
	}

	

	

	private void start(Air.Session session) {
		ServerPlayer player = session.talker;
		this.release(player.getUUID());
		this.talking.put(player.getUUID(), session);
		this.tune(session);
		this.sounding.add(session);
		player.level().playSound(null, player, Radios.KEY_DOWN, SoundSource.PLAYERS, 0.5F, 1.0F);
		this.keyed(session, StoryInit.RADIO_KEY);
		this.tell(session, session.left);
		this.lamps();
	}

	/** Щелчок и хвост на самих станциях: слышны и без голосового чата */
	private void keyed(Session session, SoundEvent sound) {
		Set<BlockPos> stations = new HashSet<>(session.speakers.keySet());
		if (session.desk != null) {
			stations.add(session.desk);
		}
		for (BlockPos pos : stations) {
			ServerLevel level = pos.equals(session.desk) ? session.talker.serverLevel() : voice.server.overworld();
			level.playSound(null, pos, sound, SoundSource.BLOCKS, .5f, 1);
		}
	}

	/** Подменная передача фразы друга по ручной рации и/или ближайшим включённым станциям */
	void mimic(ServerLevel level, UUID speaker, byte[][] frames, ServerPlayer listener, float volume, boolean distorts) {
		Chat chat = this.voice.chat();
		if (chat == null) {
			this.voice.bank.skip(speaker, listener, "handheld", "нет голосового чата", null);
			return;
		}
		if (volume <= 0) {
			this.voice.bank.skip(speaker, listener, "handheld", "громкость 0", null);
			return;
		}
		if (frames == null || frames.length == 0) {
			this.voice.bank.skip(speaker, listener, "handheld", "нет фраз", null);
			return;
		}
		if (this.voice.bank.near(speaker, listener)) {
			this.voice.bank.skip(speaker, listener, "handheld", speaker.equals(listener.getUUID()) ? "слушатель — оригинал" : "рядом/виден оригинал", null);
			return;
		}
		if (this.voice.recorder.talking(speaker)) {
			this.voice.bank.skip(speaker, listener, "handheld", "оригинал говорит", null);
			return;
		}
		if (!chat.hears(listener)) {
			this.voice.bank.skip(speaker, listener, "handheld", "слушатель без чата", null);
			return;
		}
		if (listener.level() != level || !listener.isAlive() || listener.isSpectator()) {
			this.voice.bank.skip(speaker, listener, "handheld", "слушатель недоступен", null);
			return;
		}
		boolean handheld = Radios.listens(listener);
		List<BlockPos> nearStations = this.stationsNear(level, listener);
		if (!handheld && nearStations.isEmpty()) {
			this.voice.bank.skip(speaker, listener, "handheld", "нет рации рядом", null);
			return;
		}
		boolean muffled = handheld && Radios.muffled(listener);
		List<MimicStation> stations = new ArrayList<>();
		for (BlockPos pos : nearStations) {
			Vec3 center = pos.getCenter();
			List<UUID> ears = new ArrayList<>();
			for (ServerPlayer p : level.players()) {
				if ((handheld && p == listener) || !p.isAlive() || p.isSpectator()
						|| this.voice.bank.near(speaker, p) || !chat.hears(p)) {
					continue;
				}
				if (p.position().distanceTo(center) <= ROOM) {
					ears.add(p.getUUID());
				}
			}
			stations.add(new MimicStation(pos, ears));
		}
		float haze = Math.max(.18f, jamming(level, listener.getEyePosition()).haze());
		float him = distorts ? .30f : .12f;
		this.mimics.add(new Mimic(level, speaker, frames, listener, handheld, muffled, volume, haze, him, stations));
		if (handheld) {
			level.playSound(null, listener, Radios.KEY_DOWN, SoundSource.PLAYERS, 0.5F, 1.0F);
		}
		for (MimicStation station : stations) {
			level.playSound(null, station.pos, StoryInit.RADIO_KEY, SoundSource.BLOCKS, 0.5F, 1.0F);
		}
		Noise.make(level, listener.position(), null, 6);
		this.lamps();
	}

	/** Есть ли у игрока рабочая ручная рация или включённая станция в радиусе комнаты */
	boolean receives(ServerLevel level, ServerPlayer listener) {
		return Radios.listens(listener) || !this.stationsNear(level, listener).isEmpty();
	}

	/** Все загруженные включённые станции в радиусе ROOM от слушателя */
	List<BlockPos> stationsNear(ServerLevel level, ServerPlayer listener) {
		if (level != this.voice.server.overworld()) {
			return List.of();
		}
		Vec3 eye = listener.getEyePosition();
		double maxSq = ROOM * ROOM;
		List<BlockPos> found = new ArrayList<>();
		for (Towers.Tower tower : Towers.of(level).all()) {
			for (BlockPos pos : tower.radios) {
				if (ru.slaviki.horror.park.Atlas.live(level, pos) && RadioBlock.hears(level.getBlockState(pos)) && pos.getCenter().distanceToSqr(eye) <= maxSq) {
					found.add(pos.immutable());
				}
			}
		}
		return found;
	}

	/** Уровень передачи на этой станции: свой передатчик или приём */
	public float signal(BlockPos station) {
		float level = 0.0F;

		for (Air.Session session : this.talking.values()) {
			if (station.equals(session.desk) || session.speakers.containsKey(station) && !session.mute()) {
				level = Math.max(level, 0.35F + 0.65F * session.heard);
			}
		}

		for (Air.Mimic mimic : this.mimics) {
			if (mimic.stations.stream().anyMatch(s -> s.pos.equals(station))) {
				level = Math.max(level, 0.55F);
			}
		}

		return level;
	}

	private void release(UUID id) {
		Air.Session session = this.talking.remove(id);
		if (session != null) {
			session.released = true;
			ServerPlayer player = session.talker;
			this.keyed(session, StoryInit.RADIO_TAIL);
			this.tell(session, 0);
			if (!player.isRemoved()) {
				player.level().playSound(null, player, Radios.KEY_UP, SoundSource.PLAYERS, 0.5F, 1.0F);
			}
		}
	}

	public boolean talking(UUID id) {
		return talking.containsKey(id);
	}

	/** Слышит ли этот человек кого-нибудь по рации */
	public boolean listening(UUID id) {
		return talking.values().stream().anyMatch(s -> s.links.containsKey(id))
				|| mimics.stream().anyMatch(m -> m.handheld && m.listener.getUUID().equals(id));
	}

	void tick() {
		int time = this.voice.server.getTickCount();

		for (Air.Session session : this.talking.values()) {
			ServerPlayer player = session.talker;
			boolean gone = this.voice.server.getPlayerList().getPlayer(player.getUUID()) != player;
			if (!gone && player.level() == session.world && player.isAlive() && !player.isSpectator() && holds(session)) {
				if (time % 20 == 0) {
					this.tell(session, session.left);
				}

				session.budget = Math.min(6.0F, session.budget + 0.3F);
				if (time % 4 == 0) {
					this.tune(session);
				}

			} else {
				this.release(player.getUUID());
			}
		}

		if (time % 4 == 0) {
			this.lamps();
		}

		if (time % 10 == 0) {
			Map<ServerPlayer, Float> loud = new HashMap<>();
			List<Air.Session> live = this.talking.values().stream().filter(session -> !session.mute()).toList();
			live.forEach(s -> s.links.values().forEach(link -> loud.merge(link.holder, link.packed ? 4.0F : 12.0F, Math::max)));
			loud.forEach((p, far) -> Noise.make(p.serverLevel(), p.getEyePosition(), p, far.floatValue(), Noise.Kind.RADIO));
			Map<Vec3, Air.Speaker> rooms = new HashMap<>();
			live.forEach(s -> s.speakers.values().forEach(speaker -> rooms.put(speaker.at, speaker)));
			rooms.values().forEach(speaker -> Noise.make(speaker.level, speaker.at, null, 18.0));
		}
	}

	/** Микрофоны, которые сейчас в эфире */
	void microphones(ServerLevel level, java.util.function.Consumer<Vec3> each) {
		this.talking.values().stream().filter(session -> session.world == level).forEach(session -> each.accept(session.mic()));
	}

	/** Доходит ли до него голос этого человека по эфиру прямо сейчас: тогда ни в планшете, ни вживую второй раз он не нужен */
	boolean carries(UUID talker, UUID listener) {
		Session session = talking.get(talker);
		Link link = session == null ? null : session.links.get(listener);
		return link != null && !link.mute && !link.packed;
	}

	/** Ближе этого живой голос громче рации. С запасом на выходе, чтобы на границе не щёлкало */
	private boolean close(Session session, ServerPlayer player) {
		return player.level() == session.world && player.getEyePosition().distanceTo(session.mic()) < reach() / 4 * (session.beside.contains(player.getUUID()) ? 1.2 : 1);
	}

	/** На сколько блоков слышен живой голос */
	private double reach() {
		Chat chat = this.voice.chat();
		return chat == null ? 48 : chat.reach();
	}

	/** Стационарные рации на том же канале. По проводам живой сети вышек слышно чисто, остальным - как по обычной рации. */
	private void rooms(Air.Session session, Jam mine) {
		ServerLevel level = this.voice.server.overworld();
		List<BlockPos> wired = session.desk == null ? List.of() : Towers.linked(session.talker.level(), session.desk);
		Set<BlockPos> on = new HashSet<>();

		for (Towers.Tower tower : Towers.of(level).all()) {
			for (BlockPos pos : tower.radios) {
				// станция в одной кабине с говорящим повторила бы его же голос ему в микрофон
				if (!pos.equals(session.desk) && ru.slaviki.horror.park.Atlas.live(level, pos) && RadioBlock.hears(level.getBlockState(pos))
						&& !(session.world == level && cabin(session.talker, pos))) {
					Set<UUID> near = new HashSet<>();

					for (ServerPlayer player : level.players()) {
						// со своей рацией станцию слушает только тот, кто прямо у неё: остальным хватит рации в ухе
						if (player != session.talker && !player.isSpectator() && !session.beside.contains(player.getUUID())
								&& player.position().distanceTo(pos.getCenter()) < (Radios.works(player) ? ROOM / 2 : ROOM)) {
							near.add(player.getUUID());
						}
					}

					Air.Speaker speaker = session.speakers.get(pos);
					if (speaker == null) {
						if (near.isEmpty()) {
							continue;
						}

						speaker = new Air.Speaker(level, pos);
						session.speakers.put(pos, speaker);
					}

					on.add(pos);
					speaker.near = near;
					speaker.jam = wired.contains(pos)
						? new Jam(0, Math.max(mine.him(), Threats.interference(level, pos.getCenter())) * .5f)
						: mine.with(jamming(level, pos.getCenter())).with(session.talker.level() == level ? Jam.CLEAR : Jam.FAR);
				}
			}
		}

		session.speakers.forEach((posx, speaker) -> speaker.stop = speaker.stop | !on.contains(posx));
	}

	/** Сколько стационарных раций сейчас говорит голосом этого человека */
	public int rooms(UUID talker) {
		Session session = talking.get(talker);
		return session == null ? 0 : (int) session.speakers.values().stream().filter(speaker -> !speaker.stop).count();
	}

	/** Кто сейчас на канале и какие у кого помехи */
	private void tune(Air.Session session) {
		Set<UUID> on = new HashSet<>();
		List<ServerPlayer> all = this.voice.server.getPlayerList().getPlayers();
		Jam mine = session.desk != null ? new Jam(0, Threats.interference(session.world, session.mic())) : jam(session.talker);
		session.beside = all.stream().filter(p -> p != session.talker && this.close(session, p)).map(Entity::getUUID).collect(java.util.stream.Collectors.toSet());
		this.rooms(session, mine);

		for (ServerPlayer player : all) {
			if (player != session.talker
				&& player.isAlive()
				&& !player.isSpectator()
				&& Radios.listens(player)
				&& (session.desk == null || player.level() != session.world || !cabin(player, session.desk))) {
				on.add(player.getUUID());
				Jam jam = mine.with(jam(player)).with(player.level() == session.talker.level() ? Jam.CLEAR : Jam.FAR);
				Air.Link link = session.links.get(player.getUUID());
				if (link != null && link.holder != player) {
					session.drop(player.getUUID());
					link = null;
				}

				if (link == null) {
					link = new Air.Link(player, jam);
					session.links.put(player.getUUID(), link);
				}

				link.jam = jam;
				link.packed = Radios.muffled(player);
				// из рюкзака слышно хуже, чем вживую, поэтому там уступаем раньше
				link.mute = session.near(player.getUUID())
						|| link.packed && player.level() == session.world && player.getEyePosition().distanceTo(session.mic()) < reach() * .6;
				link.company = !link.packed && all.stream().anyMatch(p -> p != player && p.level() == player.level() && p.distanceTo(player) < 12.0F);
			}
		}

		for (UUID id : List.copyOf(session.links.keySet())) {
			if (!on.contains(id)) {
				session.drop(id);
			}
		}
	}

	/** Лампочка ярко горит, пока рация говорит или слушает */
	private void lamps() {
		for (ServerPlayer player : this.voice.server.getPlayerList().getPlayers()) {
			Air.Session mine = this.talking.get(player.getUUID());
			ItemStack first = mine == null ? null : Radios.working(player);
			List<ItemStack> all = Radios.belt(player);
			all.addAll(Radios.pack(player));

			for (ItemStack radio : all) {
				boolean live = Radios.works(radio) && (radio == first
						|| this.talking.values().stream().anyMatch(s -> s.links.containsKey(player.getUUID()))
						|| this.mimics.stream().anyMatch(m -> m.handheld && m.listener.getUUID().equals(player.getUUID())));
				if (live != radio.getOrDefault(Radios.LIVE, false)) {
					radio.set(Radios.LIVE, live ? true : null);
				}
			}
		}
	}

	/** Помехи там, где стоит рация */
	private static Jam jam(ServerPlayer player) {
		return jamming(player.serverLevel(), player.getEyePosition());
	}

	private static Jam jamming(ServerLevel level, Vec3 eye) {
		BlockPos at = BlockPos.containing(eye);
		int top = level.getHeight(Types.MOTION_BLOCKING, at.getX(), at.getZ());
		// ретранслятор на мачте снимает погоду и камень; его самого он не прячет
		float haze = ru.slaviki.horror.story.Relay.on(level) ? 0 : Jam.haze(level.isThundering(), level.isRaining(), top - at.getY(), level.dimensionType().hasSkyLight());
		return new Jam(haze, Threats.interference(level, eye));
	}

	/** Одним числом, для стрелки станции */
	public static float jamAt(ServerLevel level, Vec3 at) {
		return jamming(level, at).level();
	}

	/**
	 * Рядом с говорящим что-то прозвучало: это попадает в эфир. heard - на сколько блоков звук слышно вживую: кто стоит ближе, тому из рации
	 * его не повторяем, иначе одна дверь хлопает дважды.
	 */
	public void overheard(
		ServerLevel level, Entity source, double x, double y, double z, Holder<SoundEvent> sound, SoundSource kind, float volume, float pitch, long seed, double heard
	) {
		if (this.talking.isEmpty() || kind == SoundSource.MUSIC || kind == SoundSource.RECORDS || !level.getServer().isSameThread() || own(sound)) {
			return;
		}
		double range = sound.value().getRange(volume);
		boolean important = sound.value().getLocation().getNamespace().equals("slavikihorror") || volume >= 2.0F;
		Vec3 at = new Vec3(x, y, z);
		Predicate<ServerPlayer> live = player -> player.level() == level && player.getEyePosition().distanceTo(at) < heard
				|| this.voice.mics.instead(player.getUUID(), level, at, range);
		Map<ServerPlayer, RadioNet.Sound> all = new HashMap<>();
		for (Air.Session session : this.talking.values()) {
			if (session.world != level || session.budget < (important ? -5 : 1)) {
				continue;
			}
			// свои же шаги под боком у микрофона не должны забивать чужие
			float loud = Ears.picked(volume * (source == session.talker ? .25f : 1), 1 - session.mic().distanceTo(at) / range);
			if (loud <= 0) {
				continue;
			}
			Map<ServerPlayer, RadioNet.Sound> to = new HashMap<>();
			session.speakers.forEach((pos, speaker) -> {
				for (UUID id : speaker.near) {
					ServerPlayer near = this.voice.server.getPlayerList().getPlayer(id);
					if (near != null && !speaker.stop) {
						to.putIfAbsent(near, new RadioNet.Sound(sound, loud, pitch, seed, speaker.jam, -1, pos));
					}
				}
			});
			for (Air.Link link : session.links.values()) {
				if (link.mute) {
					continue;
				}
				to.putIfAbsent(link.holder, new RadioNet.Sound(sound, link.packed ? loud * .5f : loud, pitch, seed, link.jam, -1, null));
				if (link.company) {
					RadioNet.Sound outside = new RadioNet.Sound(sound, loud, pitch, seed, link.jam, link.holder.getId(), null);
					for (ServerPlayer near : link.holder.serverLevel().players()) {
						if (near != session.talker && !session.hears(near.getUUID()) && !session.near(near.getUUID()) && near.distanceTo(link.holder) < AROUND) {
							to.putIfAbsent(near, outside);
						}
					}
				}
			}
			to.keySet().removeIf(live);
			if (!to.isEmpty()) {
				session.budget--;
				// в эфире двое рядом, и дверь поймали оба: слышно один раз, от того, кто ближе
				to.forEach((player, one) -> all.merge(player, one, (a, b) -> a.volume() >= b.volume() ? a : b));
			}
		}
		all.forEach(this.post);
	}

	/** Щелчки и шипение самих раций: их включают на каждой станции отдельно, а через микрофон они пошли бы по кругу */
	private static boolean own(Holder<SoundEvent> sound) {
		var id = sound.value().getLocation();
		return id.getNamespace().equals(Radios.ID) || id.getNamespace().equals("slaviki_story") && id.getPath().startsWith("radio.");
	}

	// ---------- поток live ----------

	/** Кнопку уже отпустили, а последние слова ещё в пути: ищем и среди доигрывающих */
	private Session of(UUID speaker) {
		Session session = talking.get(speaker);
		return session != null ? session : sounding.stream().filter(s -> s.talker.getUUID().equals(speaker) && s.lag > 0).findFirst().orElse(null);
	}

	void voice(UUID speaker, short[] pcm) {
		Air.Session session = this.of(speaker);
		if (session != null) {
			session.heard = Math.max(peak(pcm) / 32768.0F, session.heard * 0.8F);
			session.mouth.add(pcm);
		}
	}

	private static int peak(short[] pcm) {
		int peak = 0;

		for (short sample : pcm) {
			peak = Math.max(peak, Math.abs(sample));
		}

		return peak;
	}

	private static boolean loud(short[] pcm) {
		return pcm != SILENCE && peak(pcm) > 400;
	}

	void around(UUID key, UUID owner, ServerLevel level, Vec3 at, double range, short[] pcm) {
		if (!this.talking.isEmpty() && (!key.equals(owner) || !this.talking.containsKey(owner))) {
			double reach = Math.min(range, 24.0);

			for (Air.Session session : this.talking.values()) {
				double part = session.world == level ? 0.8 * (1.0 - session.mic().distanceTo(at) / reach) : 0.0;
				if (!(part <= 0.05)) {
					short[] far = new short[pcm.length];

					for (int i = 0; i < far.length; i++) {
						far[i] = (short)(pcm[i] * part);
					}

					session.others.computeIfAbsent(key, id -> new Air.Other(owner, new Frames())).frames.add(far);
				}
			}
		}
	}

	void hush(UUID speaker) {
		Air.Session session = this.of(speaker);
		if (session != null) {
			session.mouth.hush();
			session.heard = 0.0F;
		}

		for (Air.Session near : this.talking.values()) {
			Air.Other other = near.others.get(speaker);
			if (other != null) {
				other.frames.hush();
			}
		}
	}

	void step() {
		List<Session> done = new ArrayList<>();
		for (Session session : sounding) {
			if (!session.step()) {
				done.add(session);
			}
		}
		sounding.removeAll(done);
		List<Mimic> ended = new ArrayList<>();
		for (Mimic mimic : mimics) {
			boolean alive = false;
			try {
				alive = mimic.step();
			} finally {
				if (!alive) {
					mimic.close();
					ended.add(mimic);
				}
			}
		}
		mimics.removeAll(ended);
	}

	void shut() {
		for (Session session : sounding) {
			session.links.values().forEach(Link::close);
			session.leaving.forEach(Link::close);
			session.speakers.values().forEach(Speaker::close);
		}
		sounding.clear();
		for (Mimic mimic : mimics) {
			mimic.close();
		}
		mimics.clear();
	}
}
