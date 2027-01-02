package ru.slaviki.horror.voice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.MonitorEntity;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;

public final class CameraMics {
	/** Столько кадров тишины, и линия закрыта */
	private static final int SILENT = 40;
	private final Voice voice;
	private volatile List<CameraMics.Viewer> viewers = List.of();
	private volatile List<CameraMics.MonitorMic> monitors = List.of();
	private final Map<UUID, ServerPlayer> bodies = new ConcurrentHashMap<>();
	private final Map<CameraMics.Key, CameraMics.Route> routes = new HashMap<>();
	private final Map<CameraMics.MonitorKey, CameraMics.MonitorRoute> monitorRoutes = new HashMap<>();
	private final Map<UUID, Float> budget = new HashMap<>();
	public BiConsumer<ServerPlayer, GearNet.Speaker> post = GearNet::send;

	CameraMics(Voice voice) {
		this.voice = voice;
	}

	void tick() {
		List<CameraMics.Viewer> now = new ArrayList<>();
		List<ServerPlayer> all = this.voice.server.getPlayerList().getPlayers();

		for (ServerPlayer player : all) {
			this.bodies.put(player.getUUID(), player);
			BlockPos pos = Watch.camera(player);
			if (pos != null && ru.slaviki.horror.park.Atlas.live(player.level(), pos) && player.level().getBlockEntity(pos) instanceof TripodEntity camera) {
				Map<ServerPlayer, Vec3> beside = new HashMap<>();

				for (ServerPlayer near : all) {
					if (near != player && near.level() == player.level() && near.isAlive() && near.distanceTo(player) < 8.0F) {
						beside.put(near, near.getEyePosition());
					}
				}

				now.add(
					new CameraMics.Viewer(player, camera.lens(), camera.yaw(), camera.pitch(), player.getEyePosition(), player.getYRot(), player.getXRot(), beside,
						Threats.interference(player.level(), camera.lens()))
				);
				this.budget.merge(player.getUUID(), 0.3F, (was, more) -> Math.min(6.0F, was + more));
			}
		}

		this.viewers = now;
		List<CameraMics.MonitorMic> nowMonitors = new ArrayList<>();
		double hear2 = Watch.MONITOR_HEAR * Watch.MONITOR_HEAR;
		for (MonitorEntity monitor : List.copyOf(MonitorEntity.LOADED)) {
			if (monitor.isRemoved() || !monitor.isOn() || !monitor.isSoundOn() || !(monitor.getLevel() instanceof ServerLevel level)) {
				continue;
			}
			GearState.Cam cam = monitor.liveCam(level);
			if (cam == null) {
				continue;
			}
			Vec3 center = monitor.getBlockPos().getCenter();
			Map<UUID, Vec3> listeners = new HashMap<>();
			for (ServerPlayer near : level.players()) {
				if (near.isAlive() && !near.hasDisconnected() && near.getEyePosition().distanceToSqr(center) <= hear2) {
					listeners.put(near.getUUID(), near.getEyePosition());
				}
			}
			if (!listeners.isEmpty()) {
				Vec3 lens = TripodEntity.lens(cam.pos.pos(), cam.yaw, cam.pitch);
				nowMonitors.add(new CameraMics.MonitorMic(monitor.getBlockPos(), level, center, lens, listeners, Threats.interference(level, lens)));
			}
		}
		this.monitors = nowMonitors;
		this.bodies.values().removeIf(playerx -> playerx.hasDisconnected() || this.voice.server.getPlayerList().getPlayer(playerx.getUUID()) != playerx);
		this.budget.keySet().removeIf(id -> now.stream().noneMatch(viewer -> viewer.player.getUUID().equals(id)));
	}

	void sound(
		ServerLevel level,
		Entity victim,
		double x,
		double y,
		double z,
		Holder<SoundEvent> sound,
		SoundSource kind,
		float volume,
		float pitch,
		long seed,
		double reached
	) {
		if (!this.viewers.isEmpty() && kind != SoundSource.MUSIC && level.getServer().isSameThread()) {
			Vec3 at = new Vec3(x, y, z);
			double range = sound.value().getRange(volume);
			boolean important = volume >= 2.0F || sound.value().getLocation().getNamespace().equals("slavikihorror");

			for (CameraMics.Viewer viewer : this.viewers) {
				ServerPlayer player = viewer.player;
				double toLens = viewer.lens.distanceTo(at);
				double toHead = player.getEyePosition().distanceTo(at);
				if (player.level() == level && player != victim && !(toLens >= range) && Watch.camera(player) != null) {
					if (toHead >= reached) {
						player.connection.send(new ClientboundSoundPacket(sound, kind, x, y, z, volume, pitch, seed));
					}

					float left = this.budget.getOrDefault(player.getUUID(), 0.0F);
					float loud = Ears.picked(volume, 1 - toLens / range) * Ears.BESIDE;
					if (loud > 0 && !viewer.beside.isEmpty() && !(left < (important ? -5 : 1)) && Ears.tablet(toLens, toHead, range)) {
						this.budget.put(player.getUUID(), left - 1.0F);
						viewer.beside.forEach((near, head) -> {
							// у кого своя камера смотрит туда же, тому чужой динамик повторил бы то же самое
							if (near != victim && head.distanceTo(at) >= range && !this.instead(near.getUUID(), level, at, range)) {
								this.post.accept(near, new GearNet.Speaker(sound, loud, pitch, seed, player.getId()));
							}
						});
					}
				}
			}
		}
	}

	/** Камеры, в которые сейчас смотрят, и живые настенные мониторы со звуком */
	void microphones(ServerLevel level, java.util.function.Consumer<Vec3> each) {
		this.viewers.stream().filter(viewer -> viewer.player.level() == level).forEach(viewer -> each.accept(viewer.lens));
		this.monitors.stream().filter(mic -> mic.level == level).forEach(mic -> each.accept(mic.lens));
	}

	void said(UUID speaker, short[] pcm, boolean whisper) {
		ServerPlayer body = this.bodies.get(speaker);
		Chat chat = this.voice.chat();
		if (body != null && chat != null && body.isAlive() && !body.isSpectator()) {
			double range = whisper ? chat.reach() / 2.0 : chat.reach();
			this.voice.air.around(speaker, speaker, body.serverLevel(), body.getEyePosition(), range, pcm);
			this.hear(speaker, speaker, body.serverLevel(), body.getEyePosition(), range, pcm);
			ru.slaviki.horror.gear.TapeMic.voiceWorld(speaker, body.serverLevel(), body.getEyePosition(), range, pcm);
		}
	}

	void hear(UUID key, UUID owner, ServerLevel level, Vec3 at, double range, short[] pcm) {
		Chat chat = this.voice.chat();
		if (chat != null) {
			for (CameraMics.Viewer viewer : this.viewers) {
				UUID id = viewer.player.getUUID();
				ServerPlayer body = key.equals(owner) ? null : this.bodies.get(owner);
				boolean fake = body != null && body.level() == level && body.getEyePosition().distanceTo(viewer.head) < 24.0;
				// тот, кого он и так слышит по рации, в планшете звучал бы вторым голосом с опозданием
				if (viewer.player.level() == level && !id.equals(owner) && !fake && !this.voice.air.carries(owner, id) && Ears.tablet(viewer.lens.distanceTo(at), viewer.head.distanceTo(at), range)) {
					this.routes.computeIfAbsent(new CameraMics.Key(key, id), k -> new CameraMics.Route()).play(chat, viewer, owner, at, range, pcm);
				}
			}
			for (CameraMics.MonitorMic mic : this.monitors) {
				if (mic.level != level) {
					continue;
				}
				double toLens = mic.lens.distanceTo(at);
				if (toLens >= range) {
					continue;
				}
				mic.listeners.forEach((id, head) -> {
					if (!id.equals(owner) && !this.voice.air.carries(owner, id) && !this.instead(id, level, at, range)
							&& Ears.tablet(toLens, head.distanceTo(at), range)) {
						this.monitorRoutes.computeIfAbsent(new CameraMics.MonitorKey(key, mic.monitorPos, id), k -> new CameraMics.MonitorRoute())
								.play(chat, mic, id, toLens, range, pcm);
					}
				});
			}
		}
	}

	boolean instead(UUID speaker, UUID listener, double range) {
		ServerPlayer body = this.viewers.isEmpty() ? null : this.bodies.get(speaker);
		return body != null && this.instead(listener, body.serverLevel(), body.getEyePosition(), range);
	}

	boolean instead(UUID listener, ServerLevel level, Vec3 at, double range) {
		for (CameraMics.Viewer viewer : this.viewers) {
			if (viewer.player.getUUID().equals(listener)) {
				return level == viewer.player.level() && Ears.tablet(viewer.lens.distanceTo(at), viewer.head.distanceTo(at), range);
			}
		}

		return false;
	}

	void step() {
		this.routes.values().removeIf(route -> {
			if (++route.silent <= SILENT) {
				return false;
			}

			route.close();
			return true;
		});
		this.monitorRoutes.values().removeIf(route -> {
			if (++route.silent <= SILENT) {
				return false;
			}

			route.close();
			return true;
		});
	}

	void shut() {
		this.routes.values().forEach(CameraMics.Route::close);
		this.routes.clear();
		this.monitorRoutes.values().forEach(CameraMics.MonitorRoute::close);
		this.monitorRoutes.clear();
	}

	private record Key(UUID voice, UUID viewer) {
	}

	private record MonitorKey(UUID voice, BlockPos monitorPos, UUID listener) {
	}

	private final class MonitorRoute {
		private final Dsp.Biquad low = Dsp.Biquad.high(48000.0, 180.0, 0.7);
		private final Dsp.Biquad high = Dsp.Biquad.low(48000.0, 6500.0, 0.7);
		private final Haunt haunt = new Haunt(48000.0, new Haunt.Dust(System.nanoTime()));
		private Chat.Codec codec;
		private Chat.Line line;
		int silent;

		void play(Chat chat, CameraMics.MonitorMic mic, UUID listener, double toLens, double range, short[] pcm) {
			this.silent = 0;
			double part = Math.max(0.0, 1.0 - toLens / range);
			short[] out = new short[pcm.length];
			for (int i = 0; i < pcm.length; i++) {
				double x = this.haunt.run(this.high.run(this.low.run(pcm[i])), mic.him) * part;
				out[i] = Dsp.clip(x * Ears.SPEAKER);
			}
			if (this.line == null) {
				this.codec = chat.codec();
				this.line = chat.at(mic.level, mic.center, 10.0F, listener);
			}
			this.line.send(this.codec.encode(out));
		}

		void close() {
			if (this.line != null) {
				this.line.close();
				this.line = null;
			}
			if (this.codec != null) {
				this.codec.close();
				this.codec = null;
			}
		}
	}

	private final class Route {
		private final Dsp.Biquad low = Dsp.Biquad.high(48000.0, 180.0, 0.7);
		private final Dsp.Biquad high = Dsp.Biquad.low(48000.0, 6500.0, 0.7);
		private final Haunt haunt = new Haunt(48000.0, new Haunt.Dust(System.nanoTime()));
		private Chat.Codec loud;
		private Chat.Codec soft;
		private Chat.Line own;
		private Chat.Line around;
		private CameraMics.Viewer now;
		private UUID owner;
		private Vec3 at;
		private double range;
		int silent;

		void play(Chat chat, CameraMics.Viewer viewer, UUID owner, Vec3 at, double range, short[] pcm) {
			this.now = viewer;
			this.owner = owner;
			this.at = at;
			this.range = range;
			this.silent = 0;
			Vec3 way = at.subtract(viewer.lens);
			double part = 1.0 - way.length() / range;
			short[] mine = new short[pcm.length];
			short[] theirs = new short[pcm.length];

			for (int i = 0; i < pcm.length; i++) {
				double x = this.haunt.run(this.high.run(this.low.run(pcm[i])), viewer.him) * part;
				mine[i] = Dsp.clip(x * Ears.SPEAKER);
				theirs[i] = Dsp.clip(x * Ears.BESIDE);
			}

			Vec3 place = viewer.head.add(Ears.turned(Ears.seen(way.normalize(), viewer.yaw, viewer.pitch), viewer.headYaw, viewer.headPitch).scale(1.5));
			if (this.own == null) {
				this.loud = chat.codec();
				this.own = chat.at(viewer.player.serverLevel(), place, 48.0F, viewer.player.getUUID());
			}

			this.own.move(place);
			this.own.send(this.loud.encode(mine));
			if (!viewer.beside.isEmpty()) {
				if (this.around == null) {
					this.soft = chat.codec();
					this.around = chat.around(viewer.player, 8.0F, this::hears);
				}

				this.around.send(this.soft.encode(theirs));
			}
		}

		private boolean hears(UUID id) {
			return !id.equals(this.owner)
				&& !CameraMics.this.voice.air.carries(this.owner, id)
				&& !CameraMics.this.instead(id, this.now.player.serverLevel(), this.at, this.range)
				&& this.now.beside.entrySet().stream().anyMatch(e -> e.getKey().getUUID().equals(id) && e.getValue().distanceTo(this.at) >= this.range);
		}

		void close() {
			this.own.close();
			this.loud.close();
			if (this.around != null) {
				this.around.close();
				this.soft.close();
			}
		}
	}

	private record Viewer(ServerPlayer player, Vec3 lens, float yaw, float pitch, Vec3 head, float headYaw, float headPitch, Map<ServerPlayer, Vec3> beside,
		float him) {
	}

	private record MonitorMic(BlockPos monitorPos, ServerLevel level, Vec3 center, Vec3 lens, Map<UUID, Vec3> listeners, float him) {
	}
}
