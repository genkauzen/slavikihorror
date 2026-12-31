package ru.slaviki.horror.gear;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.intruder.Sight;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Датчик движения стоит в самой камере и видит только то, что видит она: внутри кадра, не дальше десятка-другого блоков, не сквозь стены
 * и только идущее. Замер, лёг за дерево, обошёл сзади - камера промолчит. Пищат планшет и настенная пищалка.
 */
public final class Alarms {
	public static final double RANGE = 18;
	/** Поле зрения картинки 67 градусов: пищит только на то, что можно увидеть на экране */
	private static final double HALF_ANGLE = Math.cos(Math.toRadians(33.5));
	/** Обычных зверей и мобов датчик берёт только вблизи */
	public static final double NEAR = 10;
	/** Планшет пищит не чаще раза в 20 секунд */
	public static final int PAUSE = 400;
	/** А об одной и той же корове камера напоминает не чаще раза в минуту */
	public static final int BORED = 1200;
	/** Докуда камера достаёт до пищалок на стене */
	public static final double SENSORS = 96;

	/** После каждой пятой настоящей тревоги одна камера позже пищит ни на что: выходит одна ложная из шести */
	static final int GHOSTS = 5;
	private static final int GHOST_SOONEST = 20 * 90, GHOST_LATEST = 20 * 300;

	/** Блоков за тик: стоящий на месте не считается */
	private static final double STEP = .02;

	private Alarms() {
	}

	/** Кто опасный идёт в кадре прямо сейчас, null - никто. Замерший датчику движения не заметен. */
	public static Entity sees(ServerLevel level, TripodEntity camera) {
		return spot(level, camera, 18.0, entity -> {
			Threats.Threat threat = Threats.of(entity);
			return threat != null && threat.onCamera() && !Threats.masked(entity) && walks(entity);
		});
	}

	/** Кто обычный прошёл рядом с камерой: зверь или монстр. Свои питомцы, люди, рыбы и летучие мыши не в счёт. */
	public static Entity moves(ServerLevel level, TripodEntity camera) {
		return spot(level, camera, NEAR, entity -> entity instanceof Mob mob && mob.isAlive() && Threats.of(mob) == null
				&& (mob.getType().getCategory() == MobCategory.MONSTER || mob.getType().getCategory() == MobCategory.CREATURE)
				&& walks(mob)
				&& !mob.isLeashed() && !mob.hasCustomName() && !(mob instanceof OwnableEntity pet && pet.getOwnerUUID() != null));
	}

	public static ServerPlayer passes(ServerLevel level, TripodEntity camera) {
		return spot(
				level,
				camera,
				10.0,
				entity -> entity instanceof ServerPlayer playerx
					&& playerx.isAlive()
					&& !playerx.isSpectator()
					&& !playerx.isShiftKeyDown()
					&& playerx.getKnownMovement().horizontalDistance() > 0.02
			) instanceof ServerPlayer player
			? player
			: null;
	}

	private static boolean walks(Entity entity) {
		// на краю прогрузки моб застывает посреди шага: он не идёт
		return ((ServerLevel) entity.level()).isPositionEntityTicking(entity.blockPosition()) && Math.hypot(entity.getX() - entity.xo, entity.getZ() - entity.zo) > STEP;
	}

	private static Entity spot(ServerLevel level, TripodEntity camera, double range, Predicate<Entity> who) {
		Vec3 lens = camera.lens();
		Vec3 look = Vec3.directionFromRotation(camera.pitch(), camera.yaw());
		for (Entity entity : level.getEntities((Entity) null, new AABB(lens, lens).inflate(range), who)) {
			double height = entity.getBbHeight();
			for (double part : new double[]{.9, .5, .1}) {
				Vec3 point = entity.position().add(0, height * part, 0);
				Vec3 to = point.subtract(lens);
				double distance = to.length();
				if (distance <= range && to.dot(look) >= distance * HALF_ANGLE
						&& (distance < 1 || Sight.clear(level, outside(camera.getBlockPos(), lens, to.scale(1 / distance)), point))) {
					return entity;
				}
			}
		}
		return null;
	}

	/** Луч начинается сразу за своим блоком, иначе камера упирается сама в себя */
	static Vec3 outside(BlockPos own, Vec3 lens, Vec3 step) {
		Vec3 from = lens;
		for (int i = 0; i < 20 && BlockPos.containing(from).equals(own); i++) {
			from = from.add(step.scale(.1));
		}
		return from;
	}

	static void look(ServerLevel level, TripodEntity camera) {
		GearState state = GearState.of(level.getServer());
		long now = level.getGameTime();
		GearState.Tablet home = state.home(camera.where());
		if (home == null || !home.id.equals(camera.tablet()) || camera.number() != home.index(camera.where()) + 1) {
			Tablets.settle(state, camera);
		}
		if (home == null) {
			return;
		}
		// у каждого планшета свои паузы, а смотрит камера один раз
		List<GearState.Tablet> holders = state.holders(camera.where()), loud = new ArrayList<>();
		boolean awake = holders.stream().anyMatch(tablet -> quiet(tablet.alarmAt, PAUSE, now));
		boolean danger = awake && sees(level, camera) != null, beast = awake && !danger && moves(level, camera) != null;
		for (GearState.Tablet holder : holders) {
			GearState.Tablet tablet = state.tablet(holder.id, now);
			int i = tablet.index(camera.where());
			if (!quiet(tablet.alarmAt, PAUSE, now)) {
				continue;
			}
			if (tablet.ghostAt > 0 && now >= tablet.ghostAt && tablet.ghostCam == i) {
				tablet.ghostAt = 0;
				loud.add(tablet);
			} else if (danger || beast && quiet(tablet.cams.get(i).alarmAt, BORED, now)) {
				loud.add(tablet);
				haunt(tablet, now, level.random);
			}
		}
		if (!loud.isEmpty()) {
			beep(level, camera, loud);
		}
	}

	/** Настоящая тревога иногда оставляет после себя ложную. Никак не помечена: проверять или нет - решают люди. */
	static void haunt(GearState.Tablet tablet, long now, net.minecraft.util.RandomSource random) {
		if (tablet.ghostAt == 0 && random.nextInt(GHOSTS) == 0) {
			tablet.ghostAt = now + GHOST_SOONEST + random.nextInt(GHOST_LATEST - GHOST_SOONEST);
			tablet.ghostCam = random.nextInt(tablet.cams.size());
		}
	}

	private static boolean quiet(long last, int pause, long now) {
		return last == 0 || last + pause <= now;
	}

	/** Что именно увидела, камера не говорит: корова и Intruder пищат одинаково */
	private static void beep(ServerLevel level, TripodEntity camera, List<GearState.Tablet> loud) {
		MinecraftServer server = level.getServer();
		boolean rang = SensorEntity.ring(level, camera.getBlockPos(), SENSORS);
		List<GearState.Tablet> heard = new ArrayList<>(rang ? loud : List.of());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<GearState.Tablet> held = loud.stream().filter(tablet -> carries(player, tablet)).toList();
			if (held.isEmpty()) {
				continue;
			}
			heard.addAll(held);
			// пищит сам прибор: слышат и те, кто совсем рядом, и Intruder тоже
			player.serverLevel().playSound(null, player.getX(), player.getY() + 1, player.getZ(), Things.TABLET_ALARM, SoundSource.PLAYERS, .5f, 1);
			Noise.make(player.serverLevel(), player.position(), player, 6);
			tell(player, held, camera, "alarm");
		}
		heard.stream().distinct().forEach(tablet -> {
			tablet.alarmAt = server.overworld().getGameTime();
			tablet.cams.get(tablet.index(camera.where())).alarmAt = tablet.alarmAt;
			GearState.of(server).setDirty();
			Watch.refresh(tablet);
		});
	}

	/** Надпись видит только хозяин планшета, и номер в ней - по его списку */
	private static void tell(ServerPlayer player, List<GearState.Tablet> held, TripodEntity camera, String what) {
		for (GearState.Tablet tablet : held) {
			if (player.getUUID().equals(tablet.owner)) {
				player.displayClientMessage(Component.translatable("message.slaviki_gear." + what, tablet.index(camera.where()) + 1), true);
			}
		}
	}

	/** Корпус трогают: датчик захлёбывается писком, обычная пауза между тревогами не действует */
	public static void panic(ServerLevel level, TripodEntity camera) {
		List<GearState.Tablet> holders = GearState.of(level.getServer()).holders(camera.where());
		if (holders.isEmpty()) {
			return;
		}
		SensorEntity.ring(level, camera.getBlockPos(), SENSORS);
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			List<GearState.Tablet> held = holders.stream().filter(tablet -> carries(player, tablet)).toList();
			if (!held.isEmpty()) {
				player.serverLevel().playSound(null, player.getX(), player.getY() + 1, player.getZ(), Things.TABLET_ALARM, SoundSource.PLAYERS, .6f, 1.25f);
				player.displayClientMessage(Component.translatable("message.slaviki_gear.alarm", held.getFirst().index(camera.where()) + 1), true);
			}
		}
	}

	private static boolean carries(ServerPlayer player, GearState.Tablet tablet) {
		var stack = player.isAlive() ? Tablets.find(player, tablet.id) : null;
		return stack != null && Battery.works(stack);
	}

	/** Камеру разбили. Знают об этом только те, у кого она в списке: их планшет коротко гаснет. Предмет остаётся лежать, но батарейка в нём мертва. */
	public static void smash(ServerLevel level, TripodEntity camera) {
		Map<GearState.Tablet, Integer> numbers = numbers(level, camera);
		camera.setCharge(0);
		level.destroyBlock(camera.getBlockPos(), true);
		numbers.forEach((tablet, number) -> lost(level, tablet, number));
	}

	/** Зубы сошлись на объективе: канала больше нет ни у кого, а ноги штатива ещё стоят */
	public static void bitten(ServerLevel level, TripodEntity camera) {
		Watch.linger(camera.where());
		unlink(level, camera);
	}

	/** Камеру доели или бросили недоеденной: ноги штатива падают, от неё остаётся только железо (TripodBlock.getDrops) */
	public static void eaten(ServerLevel level, TripodEntity camera) {
		unlink(level, camera);
		level.destroyBlock(camera.getBlockPos(), true);
	}

	private static void unlink(ServerLevel level, TripodEntity camera) {
		Map<GearState.Tablet, Integer> numbers = numbers(level, camera);
		if (!numbers.isEmpty()) {
			GearState.of(level.getServer()).removeCamera(camera.where());
			camera.link(null, 0);
			numbers.forEach((tablet, number) -> lost(level, tablet, number));
		}
	}

	/** Под каким номером камера у каждого, пока её ещё не убрали */
	private static Map<GearState.Tablet, Integer> numbers(ServerLevel level, TripodEntity camera) {
		Map<GearState.Tablet, Integer> numbers = new LinkedHashMap<>();
		GearState.of(level.getServer()).holders(camera.where()).forEach(tablet -> numbers.put(tablet, tablet.index(camera.where()) + 1));
		return numbers;
	}

	private static void lost(ServerLevel level, GearState.Tablet tablet, int number) {
		ServerPlayer owner = tablet.owner == null ? null : level.getServer().getPlayerList().getPlayer(tablet.owner);
		if (owner != null && carries(owner, tablet)) {
			owner.playNotifySound(Things.TABLET_OFF, SoundSource.PLAYERS, .5f, .8f);
			owner.displayClientMessage(Component.translatable("message.slaviki_gear.lost", number), true);
			Watch.refresh(tablet);
		}
	}
}
