package ru.slaviki.horror.gear;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.night.Night;

/** Кассеты на сервере: просит кадры у того, кто снимал, сохраняет видео+звук+голос (SLV2) и отдаёт любому зрителю */
public final class Tapes {
	private static final Logger LOG = LogUtils.getLogger();
	/** Старые записи стираются, сама кассета при этом показывает шум */
	public static final int KEEP = 60;
	public static final int DEATH_SECONDS = 15, SAVE_SECONDS = 20;
	private static final int COOLDOWN = 400;
	/** Клиент шлёт 4 кадра за тик. Запас нужен на рывки сети, а не на поток. */
	private static final int PER_TICK = 6, BURST = 60;
	private static final int TIMEOUT = 600;
	private static final int SEND_BYTES = 48_000;
	private static final int VOICE_CHUNK = 32_000;
	/** Докуда видно кассету на стене, и на сколько блоков её звук доносится до чужих ушей */
	public static final double WALL = 16;
	private static final double LOUD = 15;
	private static final int NOISE_EVERY = 50;
	/** Показ с паузами дольше этого никто не смотрит */
	private static final int FORGET = 20 * 60 * 5;
	/** Показы на стенах, которые уже отправлены целиком, но ещё звучат */
	private static final List<Playing> WALLS = new ArrayList<>();

	private static final class Incoming {
		final UUID id;
		final Tape.Label label;
		final boolean death;
		final TapeMic.AudioSnapshot audio;
		final List<Tape.Frame> frames = new ArrayList<>();
		final int limit;
		int packets;
		int tokens = BURST;
		int age;

		Incoming(UUID id, Tape.Label label, boolean death, int limit, TapeMic.AudioSnapshot audio) {
			this.id = id;
			this.label = label;
			this.death = death;
			this.limit = limit;
			this.audio = audio;
		}
	}

	private static final class Playing {
		final UUID id;
		final ServerPlayer player;
		final Tape.Label label;
		List<Tape.Frame> frames;
		byte[] voice;
		int voiceOffset;
		int next;
		/** Настенный монитор, на котором идёт показ, null - свой телевизор. audience - кто смотрит на него со стороны */
		BlockPos wall;
		ServerLevel level;
		final List<ServerPlayer> audience = new ArrayList<>();
		/** Сколько ещё тиков из стены звучит запись, её слышно и не только людям */
		int sounds;
		int age;

		void send(CustomPacketPayload payload) {
			GearNet.send(player, payload);
			share(payload);
		}

		void share(CustomPacketPayload payload) {
			audience.forEach(viewer -> GearNet.send(viewer, payload));
		}

		Playing(Tape.Label label, ServerPlayer player) {
			this.label = label;
			this.id = label.id();
			this.player = player;
		}
	}

	private static final Map<UUID, Incoming> INCOMING = new HashMap<>();
	private static final Map<UUID, Playing> PLAYING = new HashMap<>();
	private static final Map<UUID, Long> SAVED_AT = new HashMap<>();
	/** Кто умирает с камерой на лбу: к событию смерти вещи уже выпали */
	private static final Map<UUID, Long> DYING = new HashMap<>();
	/** Один поток: запись всегда раньше чтения той же кассеты */
	private static ExecutorService disk;

	private Tapes() {
	}

	static void start() {
		disk = Executors.newSingleThreadExecutor(task -> new Thread(task, "slaviki-tapes"));
	}

	/** При выходе из мира недосланное сохраняем как есть и ждём диск */
	static void shutdown(MinecraftServer server) {
		for (Incoming incoming : List.copyOf(INCOMING.values())) {
			finish(server, incoming);
		}
		INCOMING.clear();
		PLAYING.clear();
		WALLS.clear();
		SAVED_AT.clear();
		DYING.clear();
		if (disk != null) {
			disk.shutdown();
			try {
				disk.awaitTermination(10, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			disk = null;
		}
	}

	private static Path file(MinecraftServer server, UUID id) {
		return server.getWorldPath(LevelResource.ROOT).resolve("slaviki_tapes").resolve(id + ".tape");
	}

	private static boolean filming(ServerPlayer player) {
		ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
		return head.is(Things.HEADCAM) && Battery.works(head);
	}

	private static ItemStack cassette(ServerPlayer player, int seconds, boolean death) {
		UUID id = UUID.randomUUID();
		Incoming before = INCOMING.remove(player.getUUID());
		if (before != null) {
			finish(player.server, before);
		}
		long time = player.serverLevel().getDayTime();
		Tape.Label label = new Tape.Label(id, player.getGameProfile().getName(), Night.day(time), (int) Math.floorMod(time, 24000L));
		TapeMic.AudioSnapshot audio = TapeMic.snapshot(player.getUUID(), seconds);
		INCOMING.put(player.getUUID(), new Incoming(id, label, death, seconds * Tape.FPS, audio));
		GearNet.send(player, new GearNet.AskFrames(id, seconds * Tape.FPS));
		ItemStack tape = new ItemStack(Things.TAPE_ITEM);
		tape.set(Things.TAPE, label);
		return tape;
	}

	/** Клавиша «сохранить» */
	public static boolean save(ServerPlayer player) {
		long now = player.server.overworld().getGameTime();
		Long last = SAVED_AT.get(player.getUUID());
		if (!player.isAlive() || !filming(player)) {
			return false;
		}
		if (last != null && now - last < COOLDOWN && now >= last) {
			player.displayClientMessage(Component.translatable("message.slaviki_gear.tape_wait", (COOLDOWN - (now - last) + 19) / 20), true);
			return false;
		}
		SAVED_AT.put(player.getUUID(), now);
		ItemStack tape = cassette(player, SAVE_SECONDS, false);
		player.serverLevel().playSound(null, player.blockPosition(), Things.TAPE_EJECT, SoundSource.PLAYERS, .6f, 1);
		if (!player.getInventory().add(tape)) {
			player.drop(tape, false);
		}
		return true;
	}

	static void dying(ServerPlayer player) {
		if (filming(player)) {
			DYING.put(player.getUUID(), player.server.overworld().getGameTime());
		} else {
			DYING.remove(player.getUUID());
		}
	}

	/** Смерть с камерой на лбу: кассета остаётся на месте смерти и не исчезает со временем */
	static void died(ServerPlayer player) {
		Long at = DYING.remove(player.getUUID());
		if (at == null || at != player.server.overworld().getGameTime()) {
			return;     // в прошлый раз спас тотем
		}
		var at0 = player.position();
		var last = ru.slaviki.horror.home.Corpse.stoodAt(player);
		if (at0.y < player.level().getMinBuildHeight() && last != null && last.dimension() == player.level().dimension()) {
			at0 = net.minecraft.world.phys.Vec3.atBottomCenterOf(last.pos());      // упал в пустоту: кассета там же, где тело
		}
		ItemEntity drop = new ItemEntity(player.serverLevel(), at0.x, at0.y + .5, at0.z, cassette(player, DEATH_SECONDS, true));
		drop.setUnlimitedLifetime();
		drop.setDefaultPickUpDelay();
		player.serverLevel().addFreshEntity(drop);
	}

	public static void receive(ServerPlayer player, UUID id, Tape.Frame frame, int left) {
		Incoming incoming = INCOMING.get(player.getUUID());
		if (incoming == null || !incoming.id.equals(id)) {
			return;
		}
		if (incoming.tokens-- > 0 && incoming.packets++ < incoming.limit && frame.valid()) {
			incoming.frames.add(frame);
		}
		if (left <= 0 || incoming.packets >= incoming.limit) {
			INCOMING.remove(player.getUUID());
			finish(player.server, incoming);
		}
	}

	private static void finish(MinecraftServer server, Incoming incoming) {
		if (incoming.frames.isEmpty() || disk == null) {
			return;     // пустая кассета покажет шум
		}
		Tape.Recording rec = TapeMic.trimToDuration(incoming.frames, incoming.audio);
		GearState state = GearState.of(server);
		state.tapes.add(incoming.id);
		List<Path> old = new ArrayList<>();
		while (state.tapes.size() > KEEP) {
			old.add(file(server, state.tapes.removeFirst()));
		}
		state.pruneTapeMeta();
		int seconds = Math.max(1, Math.round(incoming.frames.size() / (float) Tape.FPS));
		state.recordTape(new GearState.TapeEntry(incoming.id, incoming.label.who(), incoming.label.day(), incoming.label.clock(),
				incoming.death, rec.hasAudio(), seconds));
		state.setDirty();
		Path target = file(server, incoming.id);
		disk.execute(() -> {
			try {
				Files.createDirectories(target.getParent());
				Path part = target.resolveSibling(target.getFileName() + ".part");
				try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(part)))) {
					Tape.write(out, rec);
				}
				Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
				for (Path path : old) {
					Files.deleteIfExists(path);
				}
			} catch (IOException e) {
				LOG.error("Кассета {} не записалась", incoming.id, e);
			}
		});
	}

	/** ПКМ кассетой: смотреть может любой, у кого она в руке */
	public static void play(ServerPlayer player, Tape.Label label) {
		if (disk == null) {
			return;
		}
		GearState.TapeEntry meta = GearState.of(player.server).tapeMeta.get(label.id());
		boolean death = meta != null && meta.death();
		startPlay(player, label, death);
	}

	/** Запуск записи из архива на настенном мониторе */
	public static void playArchive(ServerPlayer player, UUID id) {
		if (disk == null) {
			return;
		}
		GearState state = GearState.of(player.server);
		if (!state.tapes.contains(id)) {
			return;
		}
		GearState.TapeEntry meta = state.tapeMeta.get(id);
		Tape.Label label = meta != null
				? new Tape.Label(id, meta.who(), meta.day(), meta.clock())
				: new Tape.Label(id, "?", 1, 0);
		boolean death = meta != null && meta.death();
		startPlay(player, label, death);
	}

	private static void startPlay(ServerPlayer player, Tape.Label label, boolean death) {
		Playing playing = new Playing(label, player);
		PLAYING.put(player.getUUID(), playing);
		playing.level = player.serverLevel();
		playing.wall = Watch.wall(player);
		if (playing.wall != null) {
			clearWall(playing.level, playing.wall);
			for (ServerPlayer near : playing.level.players()) {
				if (near != player && playing.wall.getCenter().distanceToSqr(near.position()) <= WALL * WALL && !Watch.isOpen(near)) {
					playing.audience.add(near);
				}
			}
		}
		player.serverLevel().playSound(null, player.blockPosition(), Things.TAPE_INSERT, SoundSource.PLAYERS, .6f, 1);
		MinecraftServer server = player.server;
		Path path = file(server, label.id());
		disk.execute(() -> {
			Tape.Recording read = new Tape.Recording(List.of(), List.of(), 0, new byte[0]);
			if (Files.exists(path)) {
				try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))) {
					read = Tape.readRecording(in);
				} catch (IOException e) {
					LOG.error("Кассета {} не читается", label.id(), e);
				}
			}
			Tape.Recording result = read;
			server.execute(() -> {
				if (PLAYING.get(player.getUUID()) == playing) {
					playing.frames = result.frames();
					playing.voice = result.voiceCompressed();
					GearNet.PlayTape tape = new GearNet.PlayTape(label.id(), label, result.frames().size(), death,
							result.voiceRate(), result.voiceCompressed().length, result.hasAudio());
					GearNet.send(player, tape);
					if (playing.wall != null) {
						playing.share(new GearNet.WallTape(playing.wall, tape));
						playing.sounds = result.hasAudio() ? result.frames().size() * 20 / Tape.FPS : 0;
						WALLS.add(playing);
					}
					if (!result.sounds().isEmpty()) {
						playing.send(new GearNet.TapeSounds(label.id(), result.sounds()));
					}
				}
			});
		});
	}

	/** Сколько кадров прочитано для зрителя, -1 - ещё читается или не смотрит */
	public static int loaded(ServerPlayer player) {
		Playing playing = PLAYING.get(player.getUUID());
		return playing == null || playing.frames == null ? -1 : playing.frames.size();
	}

	public static void stop(ServerPlayer player) {
		PLAYING.remove(player.getUUID());
		for (Playing playing : List.copyOf(WALLS)) {
			if (playing.player == player) {
				end(playing);
			}
		}
	}

	private static void end(Playing playing) {
		WALLS.remove(playing);
		PLAYING.values().remove(playing);
		playing.share(new GearNet.WallTape(playing.wall, null));
		GearNet.send(playing.player, new GearNet.WallTape(playing.wall, null));
	}

	/** Монитор понадобился для другого: включили камеру, новую кассету или сломали его */
	static void clearWall(ServerLevel level, BlockPos pos) {
		for (Playing playing : List.copyOf(WALLS)) {
			if (playing.level == level && pos.equals(playing.wall)) {
				end(playing);
			}
		}
	}

	/** Пауза и перемотка у того, кто держит пульт */
	static void at(ServerPlayer player, GearNet.TapeAt at) {
		for (Playing playing : WALLS) {
			if (playing.player == player && playing.id.equals(at.id())) {
				playing.share(at);
				int left = playing.frames == null ? 0 : Math.max(0, playing.frames.size() - Math.max(0, at.frame())) * 20 / Tape.FPS;
				playing.sounds = at.playing() && playing.voice != null && playing.voice.length > 0 ? left : 0;
			}
		}
	}

	/** Чья запись идёт сейчас на этом мониторе, null - никакая */
	public static Tape.Label showing(ServerLevel level, BlockPos pos) {
		for (Playing playing : WALLS) {
			if (playing.level == level && pos.equals(playing.wall) && playing.age * Tape.FPS / 20 <= playing.frames.size() + 3 * Tape.FPS) {
				return playing.label;
			}
		}
		return null;
	}

	/** Сколько людей, кроме хозяина пульта, видят сейчас его кассету на стене */
	public static int audience(ServerPlayer player) {
		return WALLS.stream().filter(playing -> playing.player == player).mapToInt(playing -> playing.audience.size()).sum();
	}

	/** Ушёл посреди отправки: сохраняем то, что дошло */
	static void left(ServerPlayer player) {
		stop(player);
		WALLS.forEach(playing -> playing.audience.remove(player));
		SAVED_AT.remove(player.getUUID());
		DYING.remove(player.getUUID());
		Incoming incoming = INCOMING.remove(player.getUUID());
		if (incoming != null) {
			finish(player.server, incoming);
		}
	}

	static void tick(MinecraftServer server) {
		if (!INCOMING.isEmpty()) {
			for (var entry : List.copyOf(INCOMING.entrySet())) {
				Incoming incoming = entry.getValue();
				incoming.tokens = Math.min(BURST, incoming.tokens + PER_TICK);
				if (++incoming.age > TIMEOUT) {
					INCOMING.remove(entry.getKey());
					finish(server, incoming);
				}
			}
		}
		PLAYING.values().removeIf(playing -> playing.frames != null && !sendNext(playing));
		WALLS.removeIf(playing -> ++playing.age > FORGET);
		for (Playing playing : WALLS) {
			// голос из стены зовёт не хуже живого: это приманка для того, кто догадается
			if (playing.sounds > 0 && playing.sounds-- > 0 && playing.age % NOISE_EVERY == 1 && playing.level.isLoaded(playing.wall)) {
				Noise.make(playing.level, playing.wall.getCenter(), null, LOUD);
			}
		}
	}

	private static boolean sendNext(Playing playing) {
		if (playing.voice != null && playing.voiceOffset < playing.voice.length) {
			int end = Math.min(playing.voice.length, playing.voiceOffset + VOICE_CHUNK);
			byte[] chunk = Arrays.copyOfRange(playing.voice, playing.voiceOffset, end);
			playing.send(new GearNet.TapeVoice(playing.id, playing.voiceOffset, chunk));
			playing.voiceOffset = end;
			return true;
		}
		List<Tape.Frame> batch = new ArrayList<>();
		for (int bytes = 0; bytes < SEND_BYTES && playing.next < playing.frames.size(); playing.next++) {
			Tape.Frame frame = playing.frames.get(playing.next);
			batch.add(frame);
			bytes += frame.jpeg().length;
		}
		if (!batch.isEmpty()) {
			playing.send(new GearNet.TapeFrames(playing.id, batch));
		}
		return playing.next < playing.frames.size();
	}
}
