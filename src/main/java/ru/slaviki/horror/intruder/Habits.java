package ru.slaviki.horror.intruder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Повадки живых людей: как часто кто прыгает на ходу, приседает, оглядывается, машет рукой и как близко держится к своим.
 * Двойник ведёт себя по этим числам. Здесь же - кто кого давно не видел: подменить можно только того, кто пропал из виду.
 */
public final class Habits {
	/** Столько тиков без движения мышью и телом - человек отошёл от компьютера */
	private static final int AWAY = 20 * 180, NEWCOMER = 20 * 30;
	/** За столько тиков наблюдения повадка набирает вес */
	private static final float SLOW = 1f / 3600;
	/** Меньше этого он ещё не успел изучить человека */
	static final int KNOWN = 20 * 120;

	/** То, что лежит в мире. Числа - сколько раз в минуту. */
	public static final class Manner {
		/** Прыжков за минуту ходьбы, приседаний, поворотов головы и взмахов за минуту на месте */
		public float hops = 3, ducks = 2, turns = 14, swings = 1.5f;
		/** На каком расстоянии держится от ближайшего друга */
		public float gap = 4;
		/** С какой стороны от друга ходит: минус и плюс - по разные руки. И какую долю пути бежит */
		public float flank, runs = .3f;
		/** Сколько тиков за ним наблюдали */
		public int watched;

		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putFloat("hops", hops);
			tag.putFloat("ducks", ducks);
			tag.putFloat("turns", turns);
			tag.putFloat("swings", swings);
			tag.putFloat("gap", gap);
			tag.putFloat("flank", flank);
			tag.putFloat("runs", runs);
			tag.putInt("watched", watched);
			return tag;
		}

		void load(CompoundTag tag) {
			if (tag.contains("watched")) {
				hops = tag.getFloat("hops");
				ducks = tag.getFloat("ducks");
				turns = tag.getFloat("turns");
				swings = tag.getFloat("swings");
				gap = tag.getFloat("gap");
				flank = tag.getFloat("flank");
				runs = tag.contains("runs") ? tag.getFloat("runs") : .3f;
				watched = tag.getInt("watched");
			}
		}

		private static float rate(float now, boolean happened) {
			return now + ((happened ? 1200 : 0) - now) * SLOW;
		}
	}

	private static final class Live {
		final long joined;
		long moved;
		float yaw, pitch, mark;
		boolean ground = true, crouch, swing;
		final Map<UUID, Long> seen = new HashMap<>();
		final Map<UUID, Vec3> last = new HashMap<>();
		/** Откуда пришёл: точки через два-три блока, свежие в конце */
		final java.util.ArrayDeque<Vec3> way = new java.util.ArrayDeque<>();

		Live(long now) {
			joined = moved = now;
		}
	}

	/** Только на время этого запуска: перезашёл - считается вошедшим заново */
	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private Habits() {
	}

	static void clear() {
		LIVE.clear();
	}

	static void left(UUID player) {
		LIVE.remove(player);
		LIVE.values().forEach(live -> {
			live.seen.remove(player);
			live.last.remove(player);
		});
	}

	/** В игре дольше полуминуты и недавно шевелился */
	static boolean awake(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		long now = player.serverLevel().getGameTime();
		return live != null && now - live.joined >= NEWCOMER && now - live.moved < AWAY;
	}

	public static boolean known(ServerLevel level, ServerPlayer player) {
		return Memory.of(level).person(player).manner.watched >= KNOWN;
	}

	/** Сколько тиков who не видел friend. Ни разу не видел - очень много. */
	static long unseen(ServerPlayer who, ServerPlayer friend) {
		Live live = LIVE.get(who.getUUID());
		Long seen = live == null ? null : live.seen.get(friend.getUUID());
		return seen == null ? Integer.MAX_VALUE : who.serverLevel().getGameTime() - seen;
	}

	/** Где who в последний раз видел friend, null - нигде */
	static Vec3 lost(ServerPlayer who, ServerPlayer friend) {
		Live live = LIVE.get(who.getUUID());
		return live == null ? null : live.last.get(friend.getUUID());
	}

	private static final int WAY = 60;

	/** Дорога, которой человек сюда пришёл: по ней же он и вернётся, поэтому вставать на ней нельзя */
	static java.util.List<Vec3> way(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		return live == null ? java.util.List.of() : java.util.List.copyOf(live.way);
	}

	static void tick(ServerLevel level, Memory memory) {
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			Live live = LIVE.computeIfAbsent(player.getUUID(), id -> new Live(now));
			Vec3 moves = player.getKnownMovement();
			boolean walks = moves.horizontalDistanceSqr() > .003;
			if (walks || Math.abs(Mth.wrapDegrees(player.getYRot() - live.yaw)) > .5f || Math.abs(player.getXRot() - live.pitch) > .5f) {
				live.moved = now;
			}
			live.yaw = player.getYRot();
			live.pitch = player.getXRot();
			if (Party.plays(player) && now - live.moved < 20 * 20 && !player.isPassenger()) {
				watch(memory.person(player).manner, live, player, walks, moves, now);
			}
			live.ground = player.onGround();
			live.crouch = player.isShiftKeyDown();
			live.swing = player.swinging;
			if (now % 10 == player.getId() % 10) {
				Vec3 was = live.way.peekLast();
				if (was != null && was.distanceTo(player.position()) > 24) {
					live.way.clear();       // телепорт или смерть: прежняя дорога не его
				}
				if (was == null || was.distanceTo(player.position()) > 2.5) {
					live.way.addLast(player.position());
					if (live.way.size() > WAY) {
						live.way.removeFirst();
					}
				}
				look(level, live, player, now);
			}
		}
	}

	private static void watch(Manner manner, Live live, ServerPlayer player, boolean walks, Vec3 moves, long now) {
		manner.watched = Math.min(1 << 24, manner.watched + 1);
		if (walks) {
			manner.runs += ((player.isSprinting() ? 1 : 0) - manner.runs) * SLOW;
			manner.hops = Manner.rate(manner.hops, live.ground && !player.onGround() && moves.y > .1);
			return;
		}
		manner.ducks = Manner.rate(manner.ducks, player.isShiftKeyDown() && !live.crouch);
		manner.swings = Manner.rate(manner.swings, player.swinging && !live.swing);
		boolean turned = now % 10 == 0 && Math.abs(Mth.wrapDegrees(player.getYRot() - live.mark)) > 30;
		if (now % 10 == 0) {
			live.mark = player.getYRot();
		}
		manner.turns = Manner.rate(manner.turns, turned);
	}

	private static void look(ServerLevel level, Live live, ServerPlayer player, long now) {
		if (!Party.plays(player)) {
			return;
		}
		double near = 10;
		ServerPlayer beside = null;
		for (ServerPlayer other : level.players()) {
			if (other == player || !Party.plays(other)) {
				continue;
			}
			double far = other.distanceTo(player);
			if (far < near) {
				near = far;
				beside = other;
			}
			if (far < 64 && Sight.looks(player, other.position().add(0, 1.2, 0), 70)) {
				live.seen.put(other.getUUID(), now);
				live.last.put(other.getUUID(), other.position());
			}
		}
		if (near < 10) {
			Manner manner = Memory.of(level).person(player).manner;
			manner.gap += ((float) near - manner.gap) * SLOW * 10;
			Vec3 way = beside.getKnownMovement().multiply(1, 0, 1);
			if (way.lengthSqr() > .0025) {
				// та же формула, по которой двойник встаёт сбоку
				way = way.normalize();
				Vec3 rel = player.position().subtract(beside.position());
				manner.flank += ((float) Math.signum(rel.dot(new Vec3(-way.z, 0, way.x))) - manner.flank) * SLOW * 20;
			}
		}
	}
}
