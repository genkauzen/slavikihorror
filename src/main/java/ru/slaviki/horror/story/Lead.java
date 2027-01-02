package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Главная текущая цель в журнале («Сейчас»). Первое подходящее правило побеждает.
 * Не имеет побочных эффектов: безопасно звать из Story.view().
 */
public final class Lead {
	private Lead() {
	}

	static CompoundTag of(ServerLevel level, Story story, ServerPlayer reader) {
		BlockPos here = reader == null || reader.level() != level ? level.getSharedSpawnPos() : reader.blockPosition();
		long day = Story.day(level);
		Towers towers = Towers.of(level);

		// 1. Финал идёт
		if (story.finale().active()) {
			return make("last_hold", here, story.tomb(), -1);
		}
		// 2. Победа (эпилог)
		if (story.won()) {
			if (!story.done(Task.LAST_LINE)) {
				return make("after_line", here, liveTower(towers, here), -1);
			}
			if (!story.done(Task.HEAR_ECHO)) {
				return make("after_echo", here, null, -1);
			}
			if (!story.done(Task.FOREIGN_POST)) {
				if (!story.posted()) {
					return make("after_wait", here, null, -1);      // ленты ещё нет: к терминалу идти незачем
				}
				return make("after_post", here, liveTower(towers, here), -1);
			}
			if (!story.done(Task.OWN_NAMES)) {
				return make("after_book", here, castlePos(level, story, here), -1);
			}
			return make("after_end", here, null, -1);
		}
		// 3. Остывает плита после провала
		if (story.finale().retryDay() > day) {
			return make("last_wait", here, null, (int) story.finale().retryDay());
		}

		int act = story.act();
		// 4–7. Акт 1
		if (act == 1 || !story.done(Task.FIND_TOWER)) {
			BlockPos tower = towerPos(level, story, towers, here);
			if (!story.done(Task.FIND_TOWER)) {
				return make("start_tower", here, tower, -1);
			}
			if (!story.done(Task.START_GENERATOR)) {
				return make("start_power", here, tower, -1);
			}
			if (!story.done(Task.READ_NOTE)) {
				return make("start_note", here, tower, -1);
			}
			if (!story.done(Task.READ_MAP)) {
				return make("start_map", here, tower, -1);
			}
		}
		// 8–12. Акт 2 (или ранний показ после завершения нужных дел акта 1)
		if (act <= 2) {
			if (!story.done(Task.LEAVE_LINE) && towers.all().stream().anyMatch(Towers.Tower::talks)) {
				return make("net_line", here, liveTower(towers, here), -1);
			}
			if (!story.done(Task.THREE_TOWERS)) {
				BlockPos dark = knownDarkTower(story, towers, here);
				if (dark != null) {
					return make("net_known", here, dark, -1);
				}
				BlockPos next = unvisitedTower(level, story, here);
				return make("net_find", here, next, -1);
			}
			if (!story.done(Task.SEARCH_CAMP)) {
				return make("net_camp", here, placePos(level, here, Sites.CAMP), -1);
			}
			if (!story.done(Task.ANSWER_SHIFT)) {
				return make("net_answer", here, null, -1);
			}
		}
		// 13–16. Акт 3
		if (act <= 3) {
			if (!story.done(Task.HEAR_SECTOR)) {
				return make("stuck_sector", here, liveTower(towers, here), -1);
			}
			if (!story.done(Task.THREE_THINGS)) {
				BlockPos best = null;
				String bestId = null;
				double bestD = Double.MAX_VALUE;
				for (Relic r : Relic.values()) {
					if (story.relics().contains(r)) {
						continue;
					}
					String kind = relicSite(r);
					BlockPos p = placePos(level, here, kind);
					double d = p == null ? Double.MAX_VALUE - 1 : p.distSqr(here);
					if (bestId == null || d < bestD) {
						bestD = d;
						best = p;
						bestId = "thing_" + r.property.getName();
					}
				}
				if (bestId != null) {
					return make(bestId, here, best, -1);
				}
			}
			if (!story.done(Task.FIND_CASTLE)) {
				return make("stuck_castle", here, castlePos(level, story, here), -1);
			}
			if (!story.done(Task.KNOW_RULES)) {
				return make("thing_rules", here, placePos(level, here, Sites.CRYPT), -1);
			}
		}
		// 17–19. Акт 4
		if (story.lost(level.getGameTime()) != null) {
			return make("last_lost", here, castlePos(level, story, here), -1);
		}
		if (story.shift().helpers() == 0 && day < 31) {
			return make("last_voice", here, null, -1);
		}
		return make("last_lay", here, castlePos(level, story, here), -1);
	}

	static String relicSite(Relic r) {
		return switch (r) {
			case LEDGER -> Sites.HUT;
			case SOIL -> Sites.CRYPT;
			case BELL -> Sites.CASTLE;
		};
	}

	public static CompoundTag make(String id, BlockPos from, BlockPos to, int arg) {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", id);
		if (arg >= 0) {
			tag.putInt("Arg", arg);
		}
		if (to != null && from != null) {
			double dist = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
			tag.putInt("Way", Sites.way(from, to));
			tag.putInt("Far", Math.max(5, (int) Math.round(dist / 25) * 25));
			tag.putInt("X", to.getX());
			tag.putInt("Z", to.getZ());
		}
		return tag;
	}

	private static BlockPos liveTower(Towers towers, BlockPos here) {
		return towers.all().stream().filter(Towers.Tower::talks).map(Towers.Tower::at)
				.min(Comparator.comparingDouble(p -> p.distSqr(here))).orElse(null);
	}

	private static BlockPos towerPos(ServerLevel level, Story story, Towers towers, BlockPos here) {
		BlockPos any = towers.all().stream().map(Towers.Tower::at).min(Comparator.comparingDouble(p -> p.distSqr(here))).orElse(null);
		return any != null ? any : ParkMap.nearestPos(level, here, Sites.TOWERS, List.of(), 3200);
	}

	static BlockPos knownDarkTower(Story story, Towers towers, BlockPos here) {
		List<BlockPos> candidates = new ArrayList<>();
		for (Towers.Tower t : towers.all()) {
			if (!t.alive()) {
				candidates.add(t.at());
			}
		}
		for (Dossier.Place p : story.dossier().been()) {
			if (p.kind().equals(Sites.TOWERS)) {
				BlockPos bp = new BlockPos(p.x(), here.getY(), p.z());
				boolean alive = towers.all().stream().anyMatch(t -> t.alive() && Math.hypot(t.at().getX() - p.x(), t.at().getZ() - p.z()) < 48);
				if (!alive) {
					candidates.add(bp);
				}
			}
		}
		return candidates.stream().min(Comparator.comparingDouble(p -> p.distSqr(here))).orElse(null);
	}

	static BlockPos unvisitedTower(ServerLevel level, Story story, BlockPos here) {
		List<BlockPos> skip = story.dossier().been().stream()
				.filter(p -> p.kind().equals(Sites.TOWERS))
				.map(p -> new BlockPos(p.x(), here.getY(), p.z())).toList();
		for (Dossier.Place p : story.dossier().heard()) {
			if (p.kind().equals(Sites.TOWERS) && skip.stream().noneMatch(b -> Math.hypot(b.getX() - p.x(), b.getZ() - p.z()) < 48)) {
				return new BlockPos(p.x(), here.getY(), p.z());
			}
		}
		return ParkMap.nearestPos(level, here, Sites.TOWERS, skip, 3200);
	}

	private static BlockPos placePos(ServerLevel level, BlockPos here, String kind) {
		BlockPos main = Sites.find(level, kind);
		return main != null ? main : ParkMap.nearestPos(level, here, kind, List.of(), 3200);
	}

	private static BlockPos castlePos(ServerLevel level, Story story, BlockPos here) {
		return story.tomb() != null ? story.tomb() : placePos(level, here, Sites.CASTLE);
	}
}
