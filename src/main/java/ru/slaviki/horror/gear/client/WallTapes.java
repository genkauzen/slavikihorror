package ru.slaviki.horror.gear.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import ru.slaviki.horror.gear.GearNet;
import ru.slaviki.horror.gear.MonitorEntity;
import ru.slaviki.horror.gear.Tapes;

/** Кассеты, которые идут прямо на настенных мониторах: их видят все рядом, и пульт держать не обязательно. */
final class WallTapes {
	private static final Map<BlockPos, TapePlayback> SHOWS = new HashMap<>();
	/** После последнего кадра ещё столько тиков на стене шипит пустая плёнка */
	private static final int TAIL = 50;
	private static final Map<BlockPos, Integer> TAILS = new HashMap<>();

	private WallTapes() {
	}

	static void receive(GearNet.WallTape p) {
		remove(p.pos());
		if (p.tape() != null) {
			hang(p.pos(), new TapePlayback(Minecraft.getInstance(), p.tape()));
		}
	}

	/** Показ уходит на стену: его начали в руках и отошли от пульта или его прислал сервер */
	static void hang(BlockPos pos, TapePlayback playback) {
		remove(pos);
		playback.hang(pos.getCenter());
		SHOWS.put(pos.immutable(), playback);
	}

	static void each(Consumer<TapePlayback> action) {
		SHOWS.values().forEach(action);
	}

	static void at(GearNet.TapeAt p) {
		each(show -> {
			if (show.id().equals(p.id())) {
				show.follow(p.frame(), p.playing());
			}
		});
	}

	/** Что показать на этом мониторе, null - кассеты на нём нет */
	static TvArt.State on(BlockPos pos) {
		TapePlayback show = SHOWS.isEmpty() ? null : SHOWS.get(pos);
		return show == null ? null : show.state();
	}

	static void frame() {
		each(TapePlayback::advance);
	}

	static void tick(Minecraft mc) {
		for (BlockPos pos : List.copyOf(SHOWS.keySet())) {
			TapePlayback show = SHOWS.get(pos);
			boolean gone = mc.level == null || mc.player == null || pos.getCenter().distanceToSqr(mc.player.position()) > 4 * Tapes.WALL * Tapes.WALL
					|| mc.level.isLoaded(pos) && !(mc.level.getBlockEntity(pos) instanceof MonitorEntity);
			if (gone || show.over() && TAILS.merge(pos, 1, Integer::sum) > TAIL) {
				remove(pos);
				continue;
			}
			show.tick();
		}
	}

	private static void remove(BlockPos pos) {
		TAILS.remove(pos);
		TapePlayback old = SHOWS.remove(pos);
		if (old != null) {
			old.dispose();
		}
	}

	static void clear() {
		List.copyOf(SHOWS.keySet()).forEach(WallTapes::remove);
	}
}
