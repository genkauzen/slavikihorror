package ru.slaviki.horror.gear;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Sight;

/**
 * Открытый планшет. Пока человек смотрит в камеру, сервер держит чанки вокруг неё загруженными и присылает ему
 * сами чанки, существ и звуки оттуда вдобавок к его обычным. Он сам при этом никуда не переносится.
 */
public final class Watch {
	/** Радиус в чанках вокруг камеры */
	public static final int RADIUS = 4;
	/** Билет сам истекает через 5 секунд, поэтому забытых загруженных чанков не бывает */
	private static final TicketType<Integer> TICKET = TicketType.create("slaviki_camera", Integer::compareTo, 100);

	private static final class Session {
		final ServerPlayer player;
		final UUID tablet;
		/** null - ручной планшет, не null - настенный монитор (без расхода батарейки) */
		final BlockPos monitorPos;
		GearState.Cam cam;
		ServerLevel level;
		ChunkPos center;
		Vec3 lens;
		int age;
		int index;
		int creaked = -100;
		/** До этого тика сеанса связь с откушенной камерой ещё держится, 0 - обычная связь */
		int lingers;
		/** Крутит камеру он, и тик сеанса, когда повернул её последний раз */
		boolean turns;
		int turned;
		/** Что ему уже сказано о руле: кто крутит, null - никто. told - сказано ли вообще */
		UUID driver;
		boolean told;

		Session(ServerPlayer player, UUID tablet) {
			this(player, tablet, null);
		}

		Session(ServerPlayer player, UUID tablet, BlockPos monitorPos) {
			this.player = player;
			this.tablet = tablet;
			this.monitorPos = monitorPos == null ? null : monitorPos.immutable();
		}
	}

	/** Обычные чанки игрока плюс чанки у камеры */
	public record CamView(ChunkTrackingView own, ChunkTrackingView camera) implements ChunkTrackingView {
		@Override
		public boolean contains(int x, int z, boolean edge) {
			return own.contains(x, z, edge) || camera.contains(x, z, edge);
		}

		@Override
		public void forEach(java.util.function.Consumer<ChunkPos> action) {
			own.forEach(action);
			camera.forEach(pos -> {
				if (!own.contains(pos)) {
					action.accept(pos);
				}
			});
		}
	}

	private static final Map<UUID, Session> OPEN = new ConcurrentHashMap<>();
	/** На игрока не больше одного активного настенного монитора, пока планшет закрыт */
	private static final Map<UUID, MonitorWatch> MONITORS = new ConcurrentHashMap<>();
	public static final double MONITOR_REACH = 16.0;
	public static final double MONITOR_HEAR = 12.0;
	/** Столько тиков не трогал камеру - значит, отпустил, и её может взять другой */
	public static final int SILENT = 100;

	private static final class MonitorWatch {
		final ServerPlayer player;
		BlockPos monitorPos;
		ServerLevel level;
		GlobalPos camPos;
		ChunkPos center;
		Vec3 lens;
		float yaw;
		float pitch;
		boolean night;
		int age;
		int lastSentAge = -40;

		MonitorWatch(ServerPlayer player, BlockPos monitorPos, ServerLevel level, GlobalPos camPos, ChunkPos center, Vec3 lens, float yaw, float pitch, boolean night) {
			this.player = player;
			this.monitorPos = monitorPos;
			this.level = level;
			this.camPos = camPos;
			this.center = center;
			this.lens = lens;
			this.yaw = yaw;
			this.pitch = pitch;
			this.night = night;
		}
	}

	private Watch() {
	}

	/** ПКМ планшетом */
	static void open(ServerPlayer player, ItemStack stack) {
		close(player);
		Tablets.Access access = Tablets.turnOn(player, stack);
		if (access == Tablets.Access.EMPTY) {
			Tablets.denied(player);
			player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.slaviki_gear.tablet_empty"), true);
			return;
		}
		if (access == Tablets.Access.LOCKED) {
			Tablets.denied(player);
			GearNet.send(player, GearNet.TabletState.locked(Tablets.of(player, stack).ownerName));
			return;
		}
		player.serverLevel().playSound(null, player.blockPosition(), Things.TABLET_ON, SoundSource.PLAYERS, .4f, 1);
		Session session = new Session(player, Tablets.of(player, stack).id);
		OPEN.put(player.getUUID(), session);
		sendState(session, true);
	}

	/** ПКМ по настенному монитору: открывает управляемый экран (или архив записей, если планшет не привязан) */
	public static void openMonitor(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		if (!(level.getBlockEntity(pos) instanceof MonitorEntity monitor)) {
			return;
		}
		if (monitor.tabletId() == null && GearState.of(player.server).tapes.isEmpty()) {
			player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.slaviki_gear.monitor.unlinked"), true);
			return;
		}
		close(player);
		Tapes.clearWall(level, pos);
		releaseMonitor(player, false);
		level.playSound(null, pos, Things.TABLET_ON, SoundSource.BLOCKS, .4f, 1);
		Session session = new Session(player, monitor.tabletId(), pos);
		session.level = level;
		OPEN.put(player.getUUID(), session);
		sendState(session, true);
		if (monitor.tabletId() != null && monitor.camIndex() >= 0) {
			watch(player, monitor.camIndex());
		}
	}

	/** ПКМ кассетой по настенному монитору: открывает монитор (даже без планшета) и сразу включает кассету */
	public static void openMonitorTape(ServerPlayer player, BlockPos pos, Tape.Label label) {
		ServerLevel level = player.serverLevel();
		if (!(level.getBlockEntity(pos) instanceof MonitorEntity monitor)) {
			return;
		}
		close(player);
		releaseMonitor(player, false);
		Session session = new Session(player, monitor.tabletId(), pos);
		session.level = level;
		OPEN.put(player.getUUID(), session);
		sendState(session, true);
		Tapes.play(player, label);
	}

	/** Монитор, за пультом которого сидит игрок, null - держит свой планшет или ничего */
	static BlockPos wall(ServerPlayer player) {
		Session session = session(player);
		return session == null ? null : session.monitorPos;
	}

	/** Клик по записи во вкладке «Записи» настенного монитора */
	public static void playArchiveTape(ServerPlayer player, UUID id) {
		Session session = session(player);
		if (session == null || session.monitorPos == null) {
			return;
		}
		stop(session);
		Tapes.playArchive(player, id);
	}

	/** Кнопки управления настенным монитором: ночь (N), динамик (M), питание экрана (P) */
	public static void monitorAction(ServerPlayer player, int action) {
		Session session = session(player);
		if (session == null || session.monitorPos == null || !session.level.isLoaded(session.monitorPos)
				|| !(session.level.getBlockEntity(session.monitorPos) instanceof MonitorEntity monitor)) {
			return;
		}
		switch (action) {
			case GearNet.TabletAction.TOGGLE_NIGHT -> {
				boolean on = monitor.toggleNight(session.level);
				session.level.playSound(null, session.monitorPos, Things.TABLET_SWITCH, SoundSource.BLOCKS, .35f, on ? 1.2f : .85f);
			}
			case GearNet.TabletAction.TOGGLE_SOUND -> {
				boolean on = monitor.toggleSound();
				session.level.playSound(null, session.monitorPos, on ? Things.TABLET_ON : Things.TABLET_OFF, SoundSource.BLOCKS, .35f, 1f);
				Watch.syncMonitor(session.level, session.monitorPos);
			}
			case GearNet.TabletAction.TOGGLE_POWER -> {
				if (monitor.isOn()) {
					monitor.powerOff(session.level);
					stop(session);
					session.level.playSound(null, session.monitorPos, Things.TABLET_OFF, SoundSource.BLOCKS, .4f, 1f);
				} else if (session.tablet != null && !GearState.of(player.server).tablet(session.tablet, now(player)).cams.isEmpty()) {
					monitor.select(session.level, 0);
					watch(player, 0);
					session.level.playSound(null, session.monitorPos, Things.TABLET_ON, SoundSource.BLOCKS, .4f, 1f);
				}
			}
			default -> {
			}
		}
		sendState(session, false);
	}

	/** Имя камеры, набранное на открытом планшете или мониторе */
	public static boolean name(ServerPlayer player, int index, String name) {
		Session session = session(player);
		if (session == null || session.tablet == null) {
			return false;
		}
		GearState state = GearState.of(player.server);
		GearState.Tablet tablet = state.tablet(session.tablet, now(player));
		if (index < 0 || index >= tablet.cams.size()) {
			return false;
		}
		GlobalPos camera = tablet.cams.get(index).pos;
		state.name(camera, net.minecraft.util.StringUtil.filterText(name).strip());
		state.holders(camera).forEach(Watch::refresh);
		return true;
	}

	public static boolean isOpen(Player player) {
		return OPEN.containsKey(player.getUUID());
	}

	private static Session session(ServerPlayer player) {
		Session session = OPEN.get(player.getUUID());
		return session != null && session.player == player ? session : null;
	}

	/** Включить камеру с этим номером (с нуля). false - камеры нет, села или в другом измерении */
	public static boolean watch(ServerPlayer player, int index) {
		Session session = session(player);
		if (session == null || session.tablet == null) {
			return false;
		}
		stop(session);
		GearState.Tablet tablet = GearState.of(player.server).tablet(session.tablet, now(player));
		if (index < 0 || index >= tablet.cams.size()) {
			return false;
		}
		GearState.Cam cam = tablet.cams.get(index);
		if (!cam.works(now(player)) || cam.pos.dimension() != player.level().dimension()) {
			return false;
		}
		session.level = player.serverLevel();
		session.center = new ChunkPos(cam.pos.pos());
		session.lens = TripodEntity.lens(cam.pos.pos(), cam.yaw, cam.pitch);
		session.age = 0;
		session.index = index;
		session.creaked = -100;
		session.cam = cam;
		session.turns = false;
		session.told = false;
		if (session.monitorPos != null && session.level.isLoaded(session.monitorPos) && session.level.getBlockEntity(session.monitorPos) instanceof MonitorEntity monitor) {
			monitor.select(session.level, index);
		}
		// сначала клиент узнаёт, где камера, и готовит место под её чанки, потом идут сами чанки
		releaseMonitor(player, false);
		GearNet.send(player, new GearNet.WatchStart(index, cam.pos.pos(), cam.yaw, cam.pitch));
		steer(session);
		hold(session);
		if (session.monitorPos != null) {
			sendState(session, false);
		}
		return true;
	}

	// ---------- руль ----------

	/**
	 * Кто сейчас крутит эту камеру. Смотреть могут все, а руль у того, кто первым повернул её сам: он держит камеру, пока не выйдет из неё
	 * или не отпустит кнопки на пять секунд. null - камера свободна. Отдельно руль нигде не записан, поэтому и застрять не может:
	 * закрыл планшет, переключился, вышел, погиб, сел заряд - сеанса у этой камеры больше нет, и её берёт любой.
	 */
	private static Session driver(GlobalPos camera) {
		for (Session session : OPEN.values()) {
			if (session.turns && session.cam != null && session.cam.pos.equals(camera)) {
				return session;
			}
		}
		return null;
	}

	/** Кто крутит камеру, в которую смотрит этот игрок. null - никто или он никуда не смотрит */
	public static ServerPlayer driver(ServerPlayer viewer) {
		Session session = session(viewer);
		Session driver = session == null || session.cam == null ? null : driver(session.cam.pos);
		return driver == null ? null : driver.player;
	}

	/** Сказать смотрящему, у кого руль, если с прошлого раза это изменилось */
	private static void steer(Session session) {
		Session driver = driver(session.cam.pos);
		UUID who = driver == null ? null : driver.player.getUUID();
		if (!session.told || !java.util.Objects.equals(who, session.driver)) {
			session.told = true;
			session.driver = who;
			GearNet.send(session.player, new GearNet.Steer(session.index, driver == null || driver == session, driver == null ? "" : driver.player.getGameProfile().getName()));
		}
	}

	public static void camAction(ServerPlayer player, int action) {
		Session session = session(player);
		if (session == null || session.cam == null || !session.level.isLoaded(session.cam.pos.pos())
				|| !(session.level.getBlockEntity(session.cam.pos.pos()) instanceof TripodEntity camera)) {
			return;
		}
		Session driver = driver(session.cam.pos);
		if (driver != null && driver != session) {
			return;
		}
		if (action == GearNet.TabletAction.TOGGLE_LIGHT) {
			camera.toggleLight();
			sendState(session, false);
			if (session.monitorPos != null) {
				syncMonitor(session.level, session.monitorPos);
			}
		} else if (action == GearNet.TabletAction.CAM_PING) {
			camera.ping();
		}
	}

	/** Крутит камеру с планшета. Клиент уже повернул свой взгляд сам, поэтому назад ему ничего не шлём. */
	public static void aim(ServerPlayer player, float yaw, int step) {
		Session session = session(player), driver = session == null || session.cam == null ? null : driver(session.cam.pos);
		if (driver != null && driver != session) {
			// двое взялись разом, и этот опоздал: у себя он уже повернул, возвращаем его взгляд на место
			GearNet.send(player, new GearNet.WatchStart(session.index, session.cam.pos.pos(), session.cam.yaw, session.cam.pitch));
			return;
		}
		if (session == null || session.cam == null || !Float.isFinite(yaw) || !session.level.isLoaded(session.cam.pos.pos())
				|| !(session.level.getBlockEntity(session.cam.pos.pos()) instanceof TripodEntity camera) || !camera.works() || camera.gripped() || camera.headless()) {
			return;
		}
		session.turns = true;
		session.turned = session.age;
		camera.aim(yaw, step);
		session.lens = camera.lens();
		if (session.monitorPos != null) {
			syncMonitor(session.level, session.monitorPos);
		}
		if (session.age - session.creaked > 12) {        // привод тихо скрипит, и это слышно у камеры
			session.creaked = session.age;
			session.level.playSound(null, camera.getBlockPos(), Things.CAMERA_TILT, SoundSource.BLOCKS, .2f, 1.4f);
			Noise.make(session.level, camera.lens(), null, 5);
		}
	}

	private static void hold(Session session) {
		// +1: чанк отдаётся игроку, только когда готовы его соседи
		session.level.getChunkSource().addRegionTicket(TICKET, session.center, RADIUS + 1, session.player.getId());
		session.level.getChunkSource().chunkMap.move(session.player);
	}

	/** Выключить камеру: билет, чанки и существа у неё больше не нужны */
	private static void stop(Session session) {
		if (session.cam == null) {
			return;
		}
		session.cam = null;
		session.turns = false;
		session.lingers = 0;
		session.level.getChunkSource().removeRegionTicket(TICKET, session.center, RADIUS + 1, session.player.getId());
		if (session.player.level() == session.level && !session.player.hasDisconnected()) {
			session.level.getChunkSource().chunkMap.move(session.player);
			GearNet.send(session.player, GearNet.WatchStop.INSTANCE);
		}
	}

	public static void unwatch(ServerPlayer player) {
		Session session = session(player);
		if (session != null) {
			stop(session);
		}
	}

	/** Закончить и вернуть всё как было, без звука */
	public static void close(ServerPlayer player) {
		Session session = OPEN.get(player.getUUID());
		if (session != null && session.player == player) {      // после переподключения сеанс уже чужой
			stop(session);
			if (session.monitorPos == null) {
				Tapes.stop(player);      // на стене кассета крутится и без того, кто её вставил
			}
			OPEN.remove(player.getUUID());
		}
	}

	/** Игрок убрал планшет сам, соседи слышат щелчок */
	static void putAway(ServerPlayer player) {
		if (isOpen(player)) {
			close(player);
			player.serverLevel().playSound(null, player.blockPosition(), Things.TABLET_OFF, SoundSource.PLAYERS, .4f, 1);
		}
	}

	/** Планшет закрыла игра: урон, смерть, батарейка, другое измерение */
	public static void interrupt(ServerPlayer player) {
		if (isOpen(player)) {
			putAway(player);
			GearNet.send(player, GearNet.TabletState.closed());
		}
	}

	private static long now(ServerPlayer player) {
		return player.server.overworld().getGameTime();
	}

	static void tick(MinecraftServer server) {
		ru.slaviki.horror.intruder.UncannyCam.tickActive(server);
		for (Session session : List.copyOf(OPEN.values())) {
			ServerPlayer player = session.player;
			ItemStack stack = null;
			if (session.monitorPos != null) {
				boolean ok = player.isAlive() && !player.hasDisconnected() && player.level() == session.level
						&& player.blockPosition().distSqr(session.monitorPos) <= 10 * 10
						&& session.level.isLoaded(session.monitorPos)
						&& session.level.getBlockEntity(session.monitorPos) instanceof MonitorEntity monitor
						&& java.util.Objects.equals(session.tablet, monitor.tabletId())
						&& !player.isSleeping();
				if (!ok) {
					interrupt(player);
					continue;
				}
			} else {
				stack = player.isAlive() && !player.hasDisconnected() ? Tablets.find(player, session.tablet) : null;
				if (stack == null || !Battery.works(stack) || player.isSleeping()) {
					interrupt(player);
					continue;
				}
			}
			session.age++;
			if (session.cam != null) {
				watchTick(session, stack);
			}
			if (session.age % 20 == 0 && session.lingers == 0) {
				sendState(session, false);
			}
		}
		tickMonitors(server);
	}

	private static void tickMonitors(MinecraftServer server) {
		MonitorEntity.LOADED.removeIf(monitor -> monitor.isRemoved() || monitor.getLevel() == null || monitor.getLevel().getServer() != server);
		MONITORS.entrySet().removeIf(entry -> {
			MonitorWatch mw = entry.getValue();
			if (mw.player.hasDisconnected() || !mw.player.isAlive() || server.getPlayerList().getPlayer(entry.getKey()) != mw.player) {
				if (mw.level != null) {
					mw.level.getChunkSource().removeRegionTicket(TICKET, mw.center, RADIUS + 1, mw.player.getId());
				}
				return true;
			}
			return false;
		});
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.hasDisconnected() || OPEN.containsKey(player.getUUID())) {
				releaseMonitor(player, false);
				continue;
			}
			updateMonitorForPlayer(player, false);
		}
	}

	private static void updateMonitorForPlayer(ServerPlayer player, boolean forceSend) {
		ServerLevel level = player.serverLevel();
		MonitorEntity best = null;
		GearState.Cam bestCam = null;
		double bestDist = MONITOR_REACH * MONITOR_REACH;
		for (MonitorEntity monitor : List.copyOf(MonitorEntity.LOADED)) {
			if (monitor.isRemoved() || monitor.getLevel() != level || !monitor.isOn()) {
				continue;
			}
			double d = monitor.getBlockPos().getCenter().distanceToSqr(player.position());
			if (d > bestDist) {
				continue;
			}
			GearState.Cam cam = monitor.liveCam(level);
			if (cam != null) {
				bestDist = d;
				best = monitor;
				bestCam = cam;
			}
		}
		if (best == null || bestCam == null) {
			releaseMonitor(player, true);
			return;
		}
		BlockPos monitorPos = best.getBlockPos();
		GlobalPos camPos = bestCam.pos;
		ChunkPos center = new ChunkPos(camPos.pos());
		Vec3 lens = TripodEntity.lens(camPos.pos(), bestCam.yaw, bestCam.pitch);
		boolean night = best.isNightMode();
		MonitorWatch mw = MONITORS.get(player.getUUID());
		boolean changedFeed = false;
		if (mw == null || mw.player != player || mw.level != level) {
			if (mw != null) {
				releaseMonitor(player, !mw.monitorPos.equals(monitorPos));
			}
			mw = new MonitorWatch(player, monitorPos, level, camPos, center, lens, bestCam.yaw, bestCam.pitch, night);
			MONITORS.put(player.getUUID(), mw);
			holdMonitor(mw);
			changedFeed = true;
		} else {
			mw.age++;
			if (!mw.camPos.equals(camPos) || !mw.monitorPos.equals(monitorPos)) {
				BlockPos oldMonitor = mw.monitorPos;
				mw.level.getChunkSource().removeRegionTicket(TICKET, mw.center, RADIUS + 1, player.getId());
				if (!oldMonitor.equals(monitorPos)) {
					GearNet.send(player, new GearNet.MonitorFeed(oldMonitor, null, 0f, 0f, false, false));
				}
				mw.monitorPos = monitorPos;
				mw.camPos = camPos;
				mw.center = center;
				mw.age = 0;
				holdMonitor(mw);
				changedFeed = true;
			} else if (Math.abs(mw.yaw - bestCam.yaw) > 0.01f || Math.abs(mw.pitch - bestCam.pitch) > 0.01f || mw.night != night) {
				changedFeed = true;
			}
			mw.lens = lens;
			mw.yaw = bestCam.yaw;
			mw.pitch = bestCam.pitch;
			mw.night = night;
			if (mw.age % (mw.age < 100 ? 5 : 20) == 0) {
				holdMonitor(mw);
			}
		}
		if (forceSend || changedFeed || mw.age - mw.lastSentAge >= 40) {
			mw.lastSentAge = mw.age;
			GearNet.send(player, new GearNet.MonitorFeed(monitorPos, camPos, bestCam.yaw, bestCam.pitch, true, night));
		}
	}

	private static void holdMonitor(MonitorWatch mw) {
		mw.level.getChunkSource().addRegionTicket(TICKET, mw.center, RADIUS + 1, mw.player.getId());
		mw.level.getChunkSource().chunkMap.move(mw.player);
	}

	private static void releaseMonitor(ServerPlayer player, boolean notifyClient) {
		MonitorWatch mw = MONITORS.remove(player.getUUID());
		if (mw == null) {
			return;
		}
		mw.level.getChunkSource().removeRegionTicket(TICKET, mw.center, RADIUS + 1, mw.player.getId());
		if (player.level() == mw.level && !player.hasDisconnected()) {
			if (!OPEN.containsKey(player.getUUID())) {
				mw.level.getChunkSource().chunkMap.move(player);
			}
			if (notifyClient) {
				GearNet.send(player, new GearNet.MonitorFeed(mw.monitorPos, null, 0f, 0f, false, false));
			}
		}
	}

	/** Немедленно обновить ближайших зрителей после клика по монитору */
	static void syncMonitor(ServerLevel level, BlockPos pos) {
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !OPEN.containsKey(player.getUUID()) && pos.getCenter().distanceToSqr(player.position()) <= MONITOR_REACH * MONITOR_REACH) {
				updateMonitorForPlayer(player, true);
			}
		}
	}

	static void monitorRemoved(ServerLevel level, BlockPos pos) {
		Tapes.clearWall(level, pos);
		for (ServerPlayer player : level.players()) {
			MonitorWatch mw = MONITORS.get(player.getUUID());
			if (mw != null && mw.level == level && mw.monitorPos.equals(pos)) {
				releaseMonitor(player, true);
			} else if (pos.getCenter().distanceToSqr(player.position()) <= MONITOR_REACH * MONITOR_REACH) {
				GearNet.send(player, new GearNet.MonitorFeed(pos, null, 0f, 0f, false, false));
			}
		}
	}

	/** Столько тиков связь живёт после укуса */
	private static final int LINGERS = 8;

	/**
	 * Камеру только что откусили. Экран гаснет у зрителя сам, на том кадре, где зубы сошлись, а часы у него чуть отстают от сервера.
	 * Поэтому сеанс закрывается на несколько тиков позже: иначе картинка пропала бы до укуса, а хруст не успел бы дойти.
	 */
	static void linger(GlobalPos camera) {
		for (Session session : OPEN.values()) {
			if (session.cam != null && session.cam.pos.equals(camera)) {
				session.lingers = session.age + LINGERS;
			}
		}
	}

	/** Угол кадра 16:9 при обзоре 67 градусов и докуда в нём что-то видно */
	private static final double FRAME = Math.cos(Math.toRadians(55)), SHOWS = 64;

	/** Попадает ли стоящий здесь хоть кому-нибудь на экран: из воздуха в кадре не появляются и в кадре не исчезают */
	public static boolean films(ServerLevel level, Vec3 feet) {
		for (Session session : OPEN.values()) {
			if (session.cam == null || session.level != level) {
				continue;
			}
			BlockPos pos = session.cam.pos.pos();
			Vec3 lens = TripodEntity.lens(pos, session.cam.yaw, session.cam.pitch), look = Vec3.directionFromRotation(session.cam.pitch, session.cam.yaw);
			for (double y : new double[]{.4, 1.8, 3.3}) {
				Vec3 to = feet.add(0, y, 0).subtract(lens);
				double far = to.length();
				if (far < SHOWS && to.dot(look) > far * FRAME && Sight.clear(level, Alarms.outside(pos, lens, to.scale(1 / far)), feet.add(0, y, 0))) {
					return true;
				}
			}
		}
		return false;
	}

	private static void watchTick(Session session, ItemStack stack) {
		if (session.lingers > session.age) {
			return;
		}
		BlockPos pos = session.cam.pos.pos();
		GearState.Tablet tablet = GearState.of(session.player.server).tablet(session.tablet, now(session.player));
		boolean lost = !tablet.cams.contains(session.cam) || !session.cam.works(now(session.player)) || session.player.level() != session.level;
		if (!lost && session.level.isLoaded(pos) && !(session.level.getBlockEntity(pos) instanceof TripodEntity)) {
			GearState.of(session.player.server).removeCamera(session.cam.pos);     // блок пропал мимо обычной поломки
			lost = true;
		}
		if (lost) {
			stop(session);
			sendState(session, false);
			return;
		}
		if (session.age - session.turned > SILENT) {
			session.turns = false;
		}
		steer(session);
		if (session.age % 20 == 0 && stack != null && !session.player.hasInfiniteMaterials()) {
			Battery.drain(stack, 20);      // живая картинка расходует батарейку вдвое быстрее
		}
		int index = tablet.cams.indexOf(session.cam);
		Vec3 lens = session.age % 2 == 0 ? TripodEntity.lens(pos, session.cam.yaw, session.cam.pitch) : session.lens;
		if (index != session.index || !lens.equals(session.lens)) {        // сломали камеру перед этой или друг повернул эту
			session.index = index;
			session.lens = lens;
			GearNet.send(session.player, new GearNet.WatchStart(index, pos, session.cam.yaw, session.cam.pitch));
		}
		// первые секунды чанки ещё едут к зрителю, и существ в них надо предлагать чаще; дальше хватает раза в секунду
		if (session.age % (session.age < 100 ? 5 : 20) == 0) {
			hold(session);
		}
		ru.slaviki.horror.intruder.UncannyCam.watch(session.level, session.player, pos, session.age);
	}

	/** Сигнал: обновить открытый планшет сразу */
	static void refresh(GearState.Tablet tablet) {
		for (Session session : OPEN.values()) {
			if (tablet.id.equals(session.tablet) && session.lingers == 0) {
				sendState(session, false);
			}
		}
	}

	private static void sendState(Session session, boolean open) {
		ServerPlayer player = session.player;
		GearState state = GearState.of(player.server);
		long now = now(player);
		GearState.Tablet tablet = session.tablet == null ? null : state.tablet(session.tablet, now);
		ItemStack stack = session.monitorPos == null && session.tablet != null ? Tablets.find(player, session.tablet) : null;
		List<GearNet.CamInfo> cams = new ArrayList<>();
		if (tablet != null) {
			for (GearState.Cam cam : tablet.cams) {
				boolean here = cam.pos.dimension() == player.level().dimension();
				cams.add(new GearNet.CamInfo(cam.pos.pos(), here, cam.part(now), cam.alarmAt == 0 ? -1 : (int) ((now - cam.alarmAt) / 20), cam.yaw, cam.light, cam.name, cam.spot));
			}
		}
		List<GearNet.MarkInfo> marks = new ArrayList<>();
		for (GearState.Marker marker : state.markers()) {
			if (marker.emptyAt() > now && marker.pos().dimension() == player.level().dimension()) {
				marks.add(new GearNet.MarkInfo(marker.pos().pos().getX(), marker.pos().pos().getZ(), marker.name(), marker.color()));
			}
		}
		List<GearNet.FriendInfo> friends = Navigator.around(player).stream().map(f -> new GearNet.FriendInfo(f.name(), f.x(), f.z())).toList();
		boolean isMonitor = session.monitorPos != null;
		boolean soundOn = false, nightMode = false, monitorOn = false;
		if (isMonitor && session.level.isLoaded(session.monitorPos) && session.level.getBlockEntity(session.monitorPos) instanceof MonitorEntity monitor) {
			soundOn = monitor.isSoundOn();
			nightMode = monitor.isNightMode();
			monitorOn = monitor.isOn();
		}
		List<GearNet.TapeInfo> tapes = isMonitor
				? state.recentTapes(30).stream().map(t -> new GearNet.TapeInfo(t.id(), t.who(), t.day(), t.clock(), t.death(), t.hasAudio(), t.seconds())).toList()
				: List.of();
		String ownerName = tablet == null ? "" : tablet.ownerName;
		GearNet.send(player, new GearNet.TabletState(open ? GearNet.TabletState.OPEN : GearNet.TabletState.UPDATE, ownerName,
				isMonitor ? 1f : stack == null ? 0 : Battery.part(stack), cams, marks, friends, isMonitor, soundOn, nightMode, monitorOn, tapes));
	}

	// ---------- для миксинов ----------

	private static Session watching(ServerPlayer player) {
		Session session = OPEN.isEmpty() ? null : OPEN.get(player.getUUID());
		return session != null && session.cam != null && session.player == player && session.level == player.level() ? session : null;
	}

	/** Какая камера сейчас у него на экране, null - никакая */
	public static BlockPos camera(ServerPlayer player) {
		Session session = watching(player);
		return session == null ? null : session.cam.pos.pos();
	}

	/** Центр чанков у камеры или настенного монитора, null - смотрит своими глазами */
	public static ChunkPos center(ServerPlayer player) {
		Session session = watching(player);
		if (session != null) {
			return session.center;
		}
		MonitorWatch mw = MONITORS.isEmpty() ? null : MONITORS.get(player.getUUID());
		return mw != null && mw.player == player && mw.level == player.level() ? mw.center : null;
	}

	/** Откуда мерить расстояние до существа: от самого игрока или от его камеры/монитора, что ближе */
	public static Vec3 eyes(ServerPlayer player, Vec3 own, Entity target) {
		Session session = watching(player);
		if (session != null) {
			return session.lens.distanceToSqr(target.position()) < own.distanceToSqr(target.position()) ? session.lens : own;
		}
		MonitorWatch mw = MONITORS.isEmpty() ? null : MONITORS.get(player.getUUID());
		return mw != null && mw.player == player && mw.level == player.level() && mw.lens.distanceToSqr(target.position()) < own.distanceToSqr(target.position()) ? mw.lens : own;
	}

	/** Звуки у камеры уходят и зрителю планшета, и игрокам рядом с включённым монитором со звуком */
	public static void relay(Player except, double x, double y, double z, double radius, ResourceKey<Level> dimension, Packet<?> packet) {
		if (!OPEN.isEmpty()) {
			for (Session session : OPEN.values()) {
				ServerPlayer player = session.player;
				if (session.cam != null && player != except && player.level() == session.level && session.level.dimension() == dimension
						&& player.distanceToSqr(x, y, z) >= radius * radius && session.lens.distanceToSqr(x, y, z) < radius * radius) {
					player.connection.send(packet);
				}
			}
		}
		if (MonitorEntity.LOADED.isEmpty() || !(packet instanceof ClientboundSoundPacket sound) || sound.getSource() == SoundSource.MUSIC) {
			return;
		}
		Vec3 at = new Vec3(x, y, z);
		double maxR2 = radius * radius;
		double hear2 = MONITOR_HEAR * MONITOR_HEAR;
		for (MonitorEntity monitor : List.copyOf(MonitorEntity.LOADED)) {
			if (monitor.isRemoved() || !monitor.isOn() || !monitor.isSoundOn() || !(monitor.getLevel() instanceof ServerLevel level) || level.dimension() != dimension) {
				continue;
			}
			BlockPos monitorPos = monitor.getBlockPos();
			Vec3 center = monitorPos.getCenter();
			if (at.distanceToSqr(center) < 4.0) {
				continue;
			}
			GearState.Cam cam = monitor.liveCam(level);
			if (cam == null) {
				continue;
			}
			Vec3 lens = TripodEntity.lens(cam.pos.pos(), cam.yaw, cam.pitch);
			double toLens = lens.distanceTo(at);
			if (toLens >= radius) {
				continue;
			}
			float speakerVol = Math.min(0.85f, sound.getVolume() * (float) Math.max(0.0, 1.0 - toLens / radius) * 0.7f);
			if (speakerVol <= 0.02f) {
				continue;
			}
			if (sound.getVolume() >= 0.7f && monitor.allowNoise(level.getGameTime())) {
				Noise.make(level, center, null, 8);
			}
			for (ServerPlayer player : level.players()) {
				if (player == except || !player.isAlive() || player.hasDisconnected()) {
					continue;
				}
				if (player.distanceToSqr(x, y, z) < maxR2 || player.getEyePosition().distanceToSqr(center) > hear2) {
					continue;
				}
				BlockPos tabletCam = camera(player);
				if (cam.pos.pos().equals(tabletCam)) {
					continue;
				}
				GearNet.send(player, new GearNet.MonitorSpeaker(monitorPos, sound.getSound(), speakerVol, sound.getPitch(), sound.getSeed()));
			}
		}
	}

	static void clear() {
		OPEN.clear();
		MONITORS.clear();
		ru.slaviki.horror.intruder.UncannyCam.clear();
	}
}
