package ru.slaviki.horror.two.side;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.ParkInit;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.park.Roads;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.TwoInit;

/**
 * Огни на трассе. Фонари от Кедровки до моста погашены. Обрыв слышно по гулу провода: у каждого - чинить столб.
 * Фонарь перед мостом не трогайте: он загорится сам, и под ним окажутся следы.
 */
final class Lights extends Side {
	private static final int LAMPS = 6;
	private static volatile List<BlockPos> columns;

	Lights() {
		super("lights", Place.KEDROVKA, "fix", "last");
	}

	/** Колонки фонарей по тому же правилу, по которому их ставит карта: каждая пятая точка трассы, стороны чередуются */
	private static List<BlockPos> road() {
		List<BlockPos> made = columns;
		if (made != null) {
			return made;
		}
		List<BlockPos> all = new ArrayList<>();
		for (Roads.Road road : Roads.get().all()) {
			if (road.way() != Atlas.Way.HIGHWAY || !road.from().equals("kedrovka")) {
				continue;
			}
			var dots = road.dots();
			for (int i = 2; i + 1 < dots.size(); i += 5) {
				Roads.Dot dot = dots.get(i), next = dots.get(i + 1);
				double len = Math.hypot(next.x() - dot.x(), next.z() - dot.z());
				if (Math.hypot(dot.x() - Place.MOST.x, dot.z() - Place.MOST.z) < 30) {
					break;
				}
				if (len <= .5 || Math.hypot(dot.x() - Place.KEDROVKA.x, dot.z() - Place.KEDROVKA.z) < Place.KEDROVKA.radius) {
					continue;
				}
				double side = i % 10 == 2 ? Roads.half(road.way()) + 2.9 : -Roads.half(road.way()) - 2.9;
				all.add(new BlockPos((int) Math.floor(dot.x() - (next.z() - dot.z()) / len * side), (int) Math.round(dot.y()),
						(int) Math.floor(dot.z() + (next.x() - dot.x()) / len * side)));
			}
		}
		// поровну по всему участку
		List<BlockPos> picked = new ArrayList<>();
		for (int i = 0; i < LAMPS && !all.isEmpty(); i++) {
			picked.add(all.get(Math.min(all.size() - 1, i * all.size() / LAMPS)));
		}
		return columns = List.copyOf(picked);
	}

	/** Сам фонарь в колонке; пока земля не загружена или его там нет - примерная высота */
	private static BlockPos lamp(Scene s, int i) {
		String key = "lamp" + i;
		if (s.data().contains(key)) {
			return NbtUtils.readBlockPos(s.data(), key).orElseThrow();
		}
		BlockPos at = road().get(i);
		if (ru.slaviki.horror.park.Atlas.live(s.level, at)) {
			for (int y = -4; y <= 12; y++) {
				if (s.level.getBlockState(at.above(y)).is(ParkInit.LAMP)) {
					s.data().put(key, NbtUtils.writeBlockPos(at.above(y)));
					return at.above(y);
				}
			}
		}
		return at.above(5);
	}

	/** Где стоит человек: у подножия столба */
	private static BlockPos foot(Scene s, int i) {
		return lamp(s, i).below(5);
	}

	private static int lamps() {
		return road().size();
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		if (!step.equals("fix")) {
			return Map.of();
		}
		int next = s.get("fixed");
		return next < lamps() - 1 ? points("wire", foot(s, next)) : Map.of();
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		if (lamps() == 0) {
			return center();
		}
		return foot(s, step.equals("fix") ? Math.min(s.get("fixed"), lamps() - 1) : lamps() - 1);
	}

	@Override
	protected void tick(Scene s, String step) {
		if (!s.every(20) || lamps() == 0) {
			return;
		}
		if (step.equals("fix")) {
			for (int i = s.get("fixed"); i < lamps(); i++) {
				BlockPos lamp = lamp(s, i);
				if (ru.slaviki.horror.park.Atlas.live(s.level, lamp) && s.level.getBlockState(lamp).is(ParkInit.LAMP) && !s.data().getBoolean("off" + i)) {
					Chapter.set(s.level, lamp, false);
					s.data().putBoolean("off" + i, true);
				}
			}
			BlockPos broken = foot(s, Math.min(s.get("fixed"), lamps() - 1));
			for (ServerPlayer player : s.near(broken, 40)) {
				// гул слышнее вблизи
				s.sound(player, TwoInit.HOUSE, (float) Math.max(.05, 1 - Scene.flat(player, broken) / 40), .5f);
			}
		} else {
			BlockPos last = lamp(s, lamps() - 1);
			if (!s.near(last, 40).isEmpty() && s.once("self")) {
				Chapter.set(s.level, last, true);
				BlockPos foot = last.below(5);
				s.tracks(foot.offset(8, 0, 8), foot, Shape.BARE, 0);
				s.clue(foot, "lights.self");
				s.here().putLong("done", s.now + 100);
			}
			if (s.here().getLong("done") > 0 && s.now >= s.here().getLong("done")) {
				s.next();
			}
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (!s.hold(player, id + spot, 40)) {
			return true;
		}
		int i = s.get("fixed");
		Chapter.set(s.level, lamp(s, i), true);
		s.sound(pos, TwoInit.HOUSE, 1.4f, 1);
		s.add("fixed");
		if (s.get("fixed") >= lamps() - 1) {
			if (s.dark()) {
				s.debt(Shift.Sign.HUNT);
			}
			s.next();
		}
		return true;
	}

	@Override
	protected int[] count(Scene s, String step) {
		return step.equals("fix") ? new int[]{s.get("fixed"), Math.max(1, lamps() - 1)} : null;
	}

	@Override
	protected void reward(Scene s) {
		all(s, "slaviki_wear:garland");
		one(s, item("slaviki_fest:light_string_blue", 8));
		one(s, item("slaviki_fest:light_string_red", 8));
		s.chapter.gift("lights");
		s.radio(60, "vera", "lights.end");
	}
}
