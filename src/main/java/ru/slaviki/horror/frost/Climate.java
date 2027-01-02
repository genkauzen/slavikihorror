package ru.slaviki.horror.frost;

import java.util.LinkedHashMap;
import java.util.SplittableRandom;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import ru.slaviki.horror.frost.Exposure.Phase;
import ru.slaviki.horror.night.Night;

/** Климат парка. Календарь и снимок считает сервер. */
public final class Climate {
	public enum Kind { THAW, NORMAL, COLD, DEADLY, STORM }

	private static final StreamCodec<ByteBuf, Kind> KIND = ByteBufCodecs.VAR_INT.map(value -> Kind.values()[value], Kind::ordinal);

	public record Snapshot(Kind kind, float temperature, Kind next, float nextNight, boolean storm) implements CustomPacketPayload {
		public static final Type<Snapshot> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(FrostInit.ID, "climate"));
		public static final StreamCodec<ByteBuf, Snapshot> CODEC = StreamCodec.composite(KIND, Snapshot::kind,
				ByteBufCodecs.FLOAT, Snapshot::temperature, KIND, Snapshot::next, ByteBufCodecs.FLOAT, Snapshot::nextNight,
				ByteBufCodecs.BOOL, Snapshot::storm, Snapshot::new);
		@Override public Type<Snapshot> type() { return TYPE; }
	}

	private static final Timeline SERVER_DAYS = new Timeline(), CLIENT_DAYS = new Timeline();
	private static volatile Snapshot client;
	private static volatile long clientDay = Long.MIN_VALUE;

	private Climate() {}

	/** Температура плавно меняется за две минуты на рассвете и на закате. */
	public static float now(Level level) {
		if (level.isClientSide) return client == null ? -4 : client.temperature();
		ServerLevel world = (ServerLevel) level;
		long day = Night.day(level.getDayTime());
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		Kind forced = Frosts.forced(world, day);
		if (forced != null) return temperature(forced, time);

		Kind today = dayKind(world, day);
		Kind prevForced = Frosts.forced(world, day - 1);
		Kind yesterday = prevForced != null ? prevForced : dayKind(world, day - 1);
		float daytime = daytime(today), normalNight = nighttime(today);
		boolean deadlyYesterday = Frosts.scheduled(world, day - 1), deadlyToday = Frosts.scheduled(world, day);
		if (time < 2400) {
			float before = deadlyYesterday ? -25 : nighttime(yesterday);
			return dawn(before, daytime, time);
		}
		if (time < 12000) return daytime;
		if (time < 14400) return sunset(daytime, deadlyToday ? -25 : normalNight, time);
		return deadlyToday ? -25 : normalNight;
	}

	public static Kind kind(Level level) {
		if (level.isClientSide) return client == null ? Kind.NORMAL : client.kind();
		ServerLevel world = (ServerLevel) level;
		long day = Night.day(level.getDayTime());
		Kind forced = Frosts.forced(world, day);
		if (forced != null) return forced;
		if (Frosts.deadly(level)) return Kind.DEADLY;
		return dayKind(world, day);
	}

	public static Kind next(Level level) {
		if (level.isClientSide) return client == null ? Kind.NORMAL : client.next();
		ServerLevel world = (ServerLevel) level;
		return forecast(world, Night.day(level.getDayTime()) + 1);
	}

	public static float nextNight(Level level) {
		if (level.isClientSide) return client == null ? -10 : client.nextNight();
		ServerLevel world = (ServerLevel) level;
		long day = Night.day(level.getDayTime()) + 1;
		Kind forced = Frosts.forced(world, day);
		if (forced != null) return nighttime(forced);
		return Frosts.scheduled(world, day) ? -25 : nighttime(dayKind(world, day));
	}

	public static Snapshot snapshot(ServerLevel level) {
		float temp = Math.round(now(level) * 10f) / 10f + 0f;
		return new Snapshot(kind(level), temp, next(level), nextNight(level), storm(level));
	}

	/** Метель отдельна от вида суток. */
	public static boolean storm(Level level) {
		if (level.isClientSide) return client != null && client.storm();
		return Frosts.blizzard((ServerLevel) level);
	}

	/** Выраженность нападений, не скорость ходьбы. */
	public static float scale(Level level) {
		if (storm(level)) return 1.3f;
		return switch (kind(level)) {
			case THAW -> .7f;
			case NORMAL -> 1f;
			case COLD, DEADLY, STORM -> 1.3f;
		};
	}

	static float need(float temperature) {
		return temperature >= -5 ? 0 : temperature >= -12 ? 2 : temperature >= -20 ? 4 : 6;
	}

	static float dawn(float night, float day, int time) {
		return Mth.lerp(smooth(time / 2400f), night, day);
	}

	static float sunset(float day, float night, int time) {
		return Mth.lerp(smooth((time - 12000) / 2400f), day, night);
	}

	static float daytime(Kind kind) {
		return switch (kind) { case THAW -> 0; case NORMAL -> -4; case COLD, STORM -> -9; case DEADLY -> -25; };
	}

	public static float nighttime(Kind kind) {
		return switch (kind) { case THAW -> -4; case NORMAL -> -10; case COLD, STORM -> -20; case DEADLY -> -25; };
	}

	private static float temperature(Kind kind, int time) {
		if (kind == Kind.DEADLY) return -25;
		float day = daytime(kind), night = nighttime(kind);
		if (time < 2400) return dawn(night, day, time);
		if (time < 12000) return day;
		if (time < 14400) return sunset(day, night, time);
		return night;
	}

	public static Kind forecast(ServerLevel world, long day) {
		Kind forced = Frosts.forced(world, day);
		if (forced != null) return forced;
		if (Frosts.scheduled(world, day)) return Kind.DEADLY;
		return dayKind(world, day);
	}

	private static Kind dayKind(ServerLevel world, long day) {
		long first = Frosts.first(world);
		return SERVER_DAYS.at(world.getSeed(), first, day);
	}

	static Kind dayKind(long seed, long day) {
		return SERVER_DAYS.at(seed, 0, day);
	}

	static Kind dayKind(long seed, long first, long day) {
		return SERVER_DAYS.at(seed, first, day);
	}

	static Kind clientDayKind(long seed, long first, long day) {
		return CLIENT_DAYS.at(seed, first, day);
	}

	public static void clientSnapshot(Snapshot snapshot, long day) {
		client = snapshot;
		clientDay = day;
		CLIENT_DAYS.received(day, snapshot.kind());
	}

	public static void clearClient() {
		client = null;
		clientDay = Long.MIN_VALUE;
		CLIENT_DAYS.clear();
	}

	public static Snapshot clientSnapshot() { return client; }
	static long clientDay() { return clientDay; }
	static long lastServerDay() { return SERVER_DAYS.lastDay(); }
	static long lastClientDay() { return CLIENT_DAYS.lastDay(); }

	private static float smooth(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static final class Timeline {
		private final LinkedHashMap<Long, Kind> recent = new LinkedHashMap<>();
		private long seed = Long.MIN_VALUE, first = Long.MIN_VALUE, lastDay = Long.MIN_VALUE;
		private Kind last = Kind.NORMAL;
		private int streak = 1;

		synchronized Kind at(long worldSeed, long start, long target) {
			if (start == Long.MIN_VALUE) start = target;
			if (worldSeed != seed || start != first || lastDay == Long.MIN_VALUE) reset(worldSeed, start);
			if (target <= first) return Kind.NORMAL;
			Kind cached = recent.get(target);
			if (cached != null) return cached;
			if (target < lastDay) return replay(target);
			for (long day = lastDay + 1; day <= target; day++) advance(day);
			return last;
		}

		synchronized void received(long day, Kind kind) {
			if (day < lastDay) return;
			lastDay = day;
			last = kind;
			recent.put(day, kind);
			trim();
		}

		synchronized void clear() {
			seed = first = lastDay = Long.MIN_VALUE;
			recent.clear();
			last = Kind.NORMAL;
			streak = 1;
		}

		synchronized long lastDay() { return lastDay; }

		private void reset(long worldSeed, long start) {
			seed = worldSeed;
			first = lastDay = start;
			last = Kind.NORMAL;
			streak = 1;
			recent.clear();
			recent.put(start, last);
		}

		private void advance(long day) {
			Kind pick = nextKind(day, last, streak);
			streak = pick == last ? streak + 1 : 1;
			last = pick;
			lastDay = day;
			recent.put(day, pick);
			trim();
		}

		private Kind replay(long target) {
			Kind previous = Kind.NORMAL;
			int run = 1;
			for (long day = first + 1; day <= target; day++) {
				Kind pick = nextKind(day, previous, run);
				run = pick == previous ? run + 1 : 1;
				previous = pick;
			}
			return previous;
		}

		private Kind nextKind(long day, Kind previous, int run) {
			SplittableRandom random = new SplittableRandom(seed ^ ((day - first) * 0x9E3779B97F4A7C15L));
			Kind pick = roll(random);
			if (pick == previous && run == 2) {
				do {
					pick = roll(random);
				} while (pick == previous);
			}
			return pick;
		}

		private static Kind roll(SplittableRandom random) {
			int n = random.nextInt(100);
			return n < 30 ? Kind.THAW : n < 75 ? Kind.NORMAL : Kind.COLD;
		}

		private void trim() {
			while (recent.size() > 128) recent.remove(recent.keySet().iterator().next());
		}
	}
}
