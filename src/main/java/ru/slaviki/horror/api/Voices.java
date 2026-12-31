package ru.slaviki.horror.api;

import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Голоса друзей для Intruder. Без Simple Voice Chat банк пустой, и трюки с голосом просто не выбираются. */
public interface Voices {
	/** Что по смыслу и интонации за фраза */
	enum Mood { CALL, COME, HELP, LAUGH, CALM, SCARED }

	Voices NONE = new Voices() {
		@Override
		public boolean has(UUID speaker, Set<Mood> moods, UUID listener) {
			return false;
		}

		@Override
		public int play(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume) {
			return 0;
		}
	};

	/** Есть ли фраза, которую этот слушатель ещё не слышал больше двух раз */
	boolean has(UUID speaker, Set<Mood> moods, UUID listener);

	/** Сказать голосом speaker из точки at. Слышат все рядом. Возвращает длину в тиках, 0 - нечего сказать. */
	int play(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume);

	/** То же, но хозяин голоса стоит тут же, как в споре: слышат все рядом, кроме него самого. */
	default int playBeside(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume) {
		return 0;
	}

	/** Голос из самой станции: через фильтр рации, как настоящая передача. Микрофон при этом никто не держит. */
	default int playRadio(ServerLevel level, UUID speaker, Set<Mood> moods, Vec3 station, ServerPlayer listener, float volume) {
		return 0;
	}

	/** Передача фразы друга по ручной рации/станции (с искажением), только если оригинал не рядом и не виден */
	default int playHandheldRadio(ServerLevel level, UUID speaker, Set<Mood> moods, ServerPlayer listener, float volume) {
		return 0;
	}

	/**
	 * Фраза друга по смыслу (intent: "hello", "me", "here", "wait", "come", "look", "tower", "mine", "yes", "what").
	 * Если по тексту ничего не подошло (например, без ASR), откатывается к Mood.CALL/COME/HELP.
	 * radio=true - по ручной рации/ближайшей станции, radio=false - голос из точки at в мире.
	 */
	default int playIntent(ServerLevel level, UUID speaker, ServerPlayer listener, Vec3 at, float volume, boolean radio, String intent) {
		return 0;
	}

	/** Текущий банк, меняет его модуль голоса при запуске */
	final class Bank {
		private static volatile Voices current = NONE;

		private Bank() {
		}

		public static Voices get() {
			return current;
		}

		public static void set(Voices voices) {
			current = voices;
		}
	}
}
