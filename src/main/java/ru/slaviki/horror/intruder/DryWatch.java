package ru.slaviki.horror.intruder;

import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.gear.Snowshoes;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.track.Tracks;

/**
 * Сухая вахта: единственное место, где история (Vigil) просит двойника пойти за замыкающим. Идёт он без следов, поэтому людей
 * на снегу видно больше, чем цепочек.
 */
public final class DryWatch {
	/** По чему его можно узнать: по следам или, если снег молчит, дома - по двери и стеклу */
	public enum Clue { TRACKS, HOME }

	private DryWatch() {
	}

	/** Честная улика есть до всякой беды; null - здесь его не отличить, и выходить ему нельзя */
	public static Clue clue(ServerLevel level, ServerPlayer last) {
		if (Night.daylight(level.getDayTime()) > .5f || Memory.of(level).gone(level) || Memory.of(level).calm(level)) {
			return null;
		}
		boolean shoes = level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && p.distanceTo(last) < 96 && Snowshoes.on(p));
		if (!shoes && Tracks.readable(level, last.blockPosition())) {
			return Clue.TRACKS;
		}
		Director director = Director.of(level.getServer());
		House home = director == null ? null : director.home(last);
		return home != null && home.bounds.getCenter().distanceTo(last.position()) < 90 && home.openings.stream().anyMatch(o -> o.kind() == House.Kind.DOOR) ? Clue.HOME : null;
	}

	/** Послать двойника за этим человеком. null - пошёл, иначе почему нет */
	public static String follow(ServerLevel level, ServerPlayer last) {
		Director director = Director.of(level.getServer());
		if (director == null) {
			return "нет режиссёра";
		}
		return DoubleAct.dry(last) ? null : "некого изображать, негде выйти или он занят";
	}

	/** Двойник ещё в мире и ещё в роли */
	public static boolean walks(ServerLevel level) {
		Intruder body = body(level);
		return body != null && body.act() instanceof DoubleAct && body.mimic() != null && !body.act().leaves();
	}

	/** Дошёл и идёт рядом: сцена состоялась */
	public static boolean beside(ServerLevel level, UUID last) {
		Intruder body = walks(level) ? body(level) : null;
		return body != null && body.act().target().getUUID().equals(last) && body.distanceTo(body.act().target()) < 9;
	}

	private static Intruder body(ServerLevel level) {
		Director director = Director.of(level.getServer());
		return director == null ? null : director.body();
	}
}
