package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;

/**
 * Самописец вышки. Ночью молчит, а утром терминал печатает, что было: шаги снаружи, пока все сидели внутри,
 * и сколько людей по весу стояло в кабине. Не ошибается и не объясняет. Без тока не пишет.
 */
public final class Recorder extends SavedData {
	/** Дальше от вышки шагов не чувствует */
	private static final double REACH = 20;
	private static final int DAWN = 23200, LATE = 2000, LINES = 3;
	private static final int CABIN_MOST = 6;

	/** Одна запись: чья вышка, когда и слово для терминала */
	private record Mark(int tower, long time, String word) {
	}

	private final List<Mark> marks = new ArrayList<>();

	public static Recorder of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(new Factory<>(Recorder::new, Recorder::load, null), "slaviki_recorder");
	}

	/** Раз в секунду от режиссёра; body - null, если его нет */
	void tick(ServerLevel level, Intruder body) {
		int hour = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (hour >= DAWN || hour < LATE) {
			print(level);
			return;
		}
		if (body == null) {
			return;
		}
		for (Towers.Tower tower : Towers.of(level).all()) {
			String word = tower.talks() ? word(level, tower, body) : null;
			// одно и то же за ночь пишет один раз: лента короткая
			if (word != null && marks.stream().noneMatch(m -> m.tower == tower.id && m.word.equals(word))) {
				marks.add(new Mark(tower.id, level.getDayTime(), word));
				setDirty();
			}
		}
	}

	/** Что чувствует самописец. null - ничего, что стоило бы записи */
	static String word(ServerLevel level, Towers.Tower tower, Intruder body) {
		BlockPos at = tower.terminals.isEmpty() ? null : tower.at();
		if (at == null || !ru.slaviki.horror.park.Atlas.live(level, at)) {
			return null;
		}

		double x = body.getX() - at.getX() - 0.5;
		double z = body.getZ() - at.getZ() - 0.5;
		if (Math.hypot(x, z) > REACH) {
			return null;
		}

		House cabin = of(level).cabin(level, tower);
		int people = people(level, tower);
		boolean in = cabin == null
			? Math.max(Math.abs(x), Math.abs(z)) <= 4.0 && Math.abs(body.getY() - at.getY()) <= 3.0
			: cabin.contains(body.blockPosition());
		if (in) {
			return "cabin_" + Math.min(CABIN_MOST, people + 1);
		}

		return people >= near(level, at) ? "steps_" + Direction.getNearest(x, 0.0, z).getName().substring(0, 1).toLowerCase(Locale.ROOT) : null;
	}

	/** Сколько людей в самой кабине. Мостик за дверью - уже снаружи, хотя терминал стоит у той же стены */
	static int people(ServerLevel level, Towers.Tower tower) {
		House cabin = of(level).cabin(level, tower);
		return cabin == null
			? Towers.inside(level, tower).size()
			: (int)level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && cabin.contains(p.blockPosition())).count();
	}

	/** Комната вокруг терминала и когда её осматривали: стены перестраивают, поэтому смотрит заново. Только на этот запуск */
	private record Cabin(House house, long at) {
	}

	private static final int LOOKS = 20 * 15;
	private final Map<BlockPos, Recorder.Cabin> cabins = new HashMap<>();

	/** null - стен нет, терминал стоит под открытым небом */
	private House cabin(ServerLevel level, Towers.Tower tower) {
		BlockPos at = tower.at();
		long now = level.getGameTime();
		Recorder.Cabin known = this.cabins.get(at);
		if (known == null || now - known.at >= LOOKS || now < known.at) {
			House.Scan scan = new House.Scan(level, at);
			while (!scan.tick(1000)) {
				// до конца
			}

			known = new Recorder.Cabin(scan.result(), now);
			this.cabins.put(at.immutable(), known);
		}

		return known.house;
	}

	private static int near(ServerLevel level, BlockPos at) {
		return (int) level.players().stream().filter(p -> !p.isSpectator() && Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) < REACH + 6).count();
	}

	private void print(ServerLevel level) {
		if (marks.isEmpty()) {
			return;
		}
		Towers towers = Towers.of(level);
		for (Towers.Tower tower : towers.all()) {
			List<Mark> own = marks.stream().filter(m -> m.tower == tower.id).toList();
			if (own.isEmpty() || !tower.talks()) {
				continue;
			}
			for (Mark mark : own.subList(Math.max(0, own.size() - LINES), own.size())) {
				towers.write(level, tower, mark.time, "", "#" + mark.word + " " + clock(mark.time));
			}
			if (ru.slaviki.horror.park.Atlas.live(level, tower.at())) {
				level.playSound(null, tower.at(), StoryInit.TAPE, SoundSource.BLOCKS, 1, 1);
			}
		}
		marks.clear();
		setDirty();
	}

	/** Часы и минуты, как на терминале: рассвет в шесть */
	static String clock(long time) {
		int minutes = (int) (Math.floorMod(time + 6000, 24000L) * 60 / 1000);
		return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (Mark mark : marks) {
			CompoundTag one = new CompoundTag();
			one.putInt("Tower", mark.tower);
			one.putLong("Time", mark.time);
			one.putString("Word", mark.word);
			list.add(one);
		}
		tag.put("Marks", list);
		return tag;
	}

	static Recorder load(CompoundTag tag, HolderLookup.Provider registries) {
		Recorder recorder = new Recorder();
		for (Tag each : tag.getList("Marks", Tag.TAG_COMPOUND)) {
			CompoundTag one = (CompoundTag) each;
			recorder.marks.add(new Mark(one.getInt("Tower"), one.getLong("Time"), one.getString("Word")));
		}
		return recorder;
	}
}
