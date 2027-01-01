package ru.slaviki.horror.intruder;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.path.Exposure;
import ru.slaviki.horror.intruder.path.Reach;
import ru.slaviki.horror.intruder.path.Search;
import ru.slaviki.horror.intruder.path.Terrain;
import ru.slaviki.horror.night.Night;

/** Всё, что режиссёр знает об обстановке, когда выбирает трюк */
public record Stage(ServerLevel level, ServerPlayer target, House house, int phase, float light, boolean force, Memory.Person person) {
	/** Столько тиков помнит свет и голоса в погасшем доме */
	static final int REMEMBERS = 20 * 90;
	/** Шум не тише этого слышно через стены дома */
	static final int LOUD = 20;

	public static Stage of(ServerLevel level, ServerPlayer target, House house, boolean force) {
		Memory memory = Memory.of(level);
		return new Stage(level, target, house, force ? 3 : memory.phase(level), Night.daylight(level.getDayTime()), force, memory.person(target));
	}

	RandomSource random() {
		return level.random;
	}

	/** Уже показывается целиком */
	boolean bold() {
		return phase > 1;
	}

	boolean inside() {
		return house != null && holds(house, target);
	}

	/**
	 * Человек в этом доме. Сидящий в шкафу или под кроватью стоит не на полу, а внутри мебели: дом такую клетку своей не считал,
	 * и спрятавшийся выпадал отовсюду - ни в доме, ни на улице, и к нему не подходил ни один трюк
	 */
	static boolean holds(House house, ServerPlayer player) {
		if (house.contains(player.blockPosition())) {
			return true;
		}
		var spot = ru.slaviki.horror.api.Hiding.of(player);
		if (spot == null) {
			return false;
		}
		BlockPos front = BlockPos.containing(spot.front());
		return house.contains(front) || net.minecraft.core.Direction.Plane.HORIZONTAL.stream().anyMatch(side -> house.contains(front.relative(side)));
	}

	/**
	 * Есть ли ему повод проверять дом: свет в окнах зовёт, тёмный дом почти неинтересен. Но если там только что шумели
	 * или погасили свет уже при нём, он помнит, что внутри кто-то есть.
	 */
	double drawn() {
		if (!inside()) {
			return 1;
		}
		long now = level.getGameTime();
		float glow = house.glow(level);
		if (glow > 0) {
			person.litAt = now;
			return glow;
		}
		return now - Math.max(person.litAt, person.loudAt) < REMEMBERS ? .6 : .15;
	}

	/** Насколько глубже земли. На вышке - нисколько: над головой там своя крыша, а не порода */
	int depth() {
		return aloft(level, target.blockPosition()) ? 0 : cover();
	}

	/** Сколько до верхнего блока над человеком */
	private int cover() {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, target.getBlockX(), target.getBlockZ()) - target.getBlockY();
	}

	/** На вышке или на её лестнице: рядом станция, и человек не ниже земли вокруг неё */
	static boolean aloft(ServerLevel level, BlockPos at) {
		var tower = ru.slaviki.horror.story.Towers.of(level).near(at, 14);
		if (tower == null) {
			return false;
		}
		BlockPos foot = tower.at();
		int ground = Integer.MAX_VALUE;
		for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos beside = foot.relative(side, 9);
			if (!level.hasChunkAt(beside)) {
				continue;       // у незагруженной колонки «земля» - дно мира, и вышкой стала бы любая шахта под ней
			}
			ground = Math.min(ground, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, beside.getX(), beside.getZ()));
		}
		return at.getY() >= ground - 2;
	}

	/** Над головой порода, а не крыша: по толще над ней, а не по уровню моря, поэтому и в горной шахте тоже */
	static boolean under(ServerLevel level, BlockPos at) {
		return !level.canSeeSky(at) && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) - at.getY() > 6;
	}

	/** В подземной базе: дом найден, но над головой толща породы, а не крыша вышки */
	boolean underBase() {
		return house != null && depth() > 10;
	}

	boolean underground() {
		return depth() > 10;
	}

	boolean outside() {
		return !inside() && cover() < 5;
	}

	boolean night() {
		return light < .25f;
	}

	/** Живые люди не дальше radius от цели, без неё самой */
	List<ServerPlayer> friends(double radius) {
		return level.players().stream().filter(p -> p != target && p.isAlive() && !p.isSpectator() && p.distanceToSqr(target) < radius * radius).toList();
	}

	/** Есть ли сюда дорога с земли: пешком, а если нет, то с лестницами и уступами. Проверять до выхода, чтобы не топтаться внизу */
	static boolean afoot(ServerLevel level, Vec3 at) {
		if (Reach.around(level, BlockPos.containing(at), 28).stream().anyMatch(spot -> spot.steps() >= 26)) {
			return true;
		}
		for (int i = 0; i < 4; i++) {
			BlockPos from = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.add(new Vec3(16, 0, 0).yRot((float) Math.PI * i / 2))));
			if (!level.isPositionEntityTicking(from) || !Sight.standable(level, from)) {
				continue;
			}
			Search search = new Search(level, new Terrain(level), new Exposure(level, List.of()), Search.Style.RUSH, from, BlockPos.containing(at), 1);
			return search.finish(3000) && search.route() != null && search.route().arrives();
		}
		return false;
	}

	/** Место на земле вокруг точки: свободно, чанк живой. Лучшее из многих по оценке, null - ничего не подошло (оценка <= 0). */
	static Vec3 spot(ServerLevel level, Vec3 around, double min, double max, java.util.function.ToDoubleFunction<Vec3> score) {
		Vec3 best = null;
		double top = 0;
		for (int i = 0; i < 70; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, distance = min + level.random.nextDouble() * (max - min);
			BlockPos column = BlockPos.containing(around.x + Math.cos(angle) * distance, around.y, around.z + Math.sin(angle) * distance);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(feet.getY() - around.y) > 12 || !Sight.standable(level, feet)) {
				continue;
			}
			Vec3 at = Vec3.atBottomCenterOf(feet);
			double value = score.applyAsDouble(at);
			if (value > top && !ru.slaviki.horror.gear.SearchlightBlock.lit(level, at.add(0, 2, 0))) {      // в луч прожектора не встаёт
				top = value;
				best = at;
			}
		}
		return best;
	}

	/** То же под землёй: пол пещеры рядом с высотой точки, без неба над головой */
	static Vec3 cave(ServerLevel level, Vec3 around, double min, double max, java.util.function.ToDoubleFunction<Vec3> score) {
		Vec3 best = null;
		double top = 0;
		for (int i = 0; i < 260; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, distance = min + level.random.nextDouble() * (max - min);
			BlockPos.MutableBlockPos feet = BlockPos.containing(around.x + Math.cos(angle) * distance, around.y + level.random.nextInt(13) - 6,
					around.z + Math.sin(angle) * distance).mutable();
			if (!level.isPositionEntityTicking(feet)) {
				continue;
			}
			for (int down = 0; down < 5 && !Sight.standable(level, feet); down++) {
				feet.move(0, -1, 0);
			}
			if (!Sight.standable(level, feet) || level.canSeeSky(feet)) {
				continue;
			}
			Vec3 at = Vec3.atBottomCenterOf(feet);
			double value = score.applyAsDouble(at);
			if (value > top) {
				top = value;
				best = at;
			}
		}
		return best;
	}
}
