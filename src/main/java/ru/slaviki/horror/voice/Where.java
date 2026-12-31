package ru.slaviki.horror.voice;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.night.Night;

/** Обстановка, в которой сказана фраза. По ней фраза, сказанная в шахте, в шахте и вернётся: смысл появляется без распознавания слов. */
final class Where {
	static final int HOME = 1, OUTSIDE = 2, MINE = 4, NIGHT = 8, COMPANY = 16;
	private static final int PLACE = HOME | OUTSIDE | MINE;

	private Where() {
	}

	static int of(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		int above = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - player.getBlockY();
		int place = above > 12 ? MINE : above > 1 ? HOME : OUTSIDE;
		boolean company = level.players().stream().anyMatch(p -> p != player && p.isAlive() && !p.isSpectator() && p.distanceToSqr(player) < 16 * 16);
		return place | (Night.daylight(level.getDayTime()) < .4f ? NIGHT : 0) | (company ? COMPANY : 0);
	}

	/** Во сколько раз уместнее фраза. Записанные раньше обстановки не знают и остаются при своём. */
	static double fits(int said, int now) {
		if ((said & PLACE) == 0) {
			return 1;
		}
		return ((said & now & PLACE) != 0 ? 3 : .6) * ((said & NIGHT) == (now & NIGHT) ? 1.5 : .8) * ((said & COMPANY) == (now & COMPANY) ? 1.2 : 1);
	}
}
