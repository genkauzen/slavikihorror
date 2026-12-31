package ru.slaviki.horror.voice;

/**
 * Распознавание слов. Модели в моде нет, поэтому по умолчанию NONE и метки ставит одна интонация.
 * Если рядом с настройками лежит tinyASR, подключается он (TinyAsr). Вызывается в фоновом потоке, сеть не нужна.
 */
@FunctionalInterface
public interface SpeechToText {
	SpeechToText NONE = pcm -> null;

	/** 48 кГц моно. null - не разобрал. */
	String recognize(short[] pcm);

	final class Engine {
		private static volatile SpeechToText current = NONE;

		private Engine() {
		}

		public static SpeechToText get() {
			return current;
		}

		public static void set(SpeechToText engine) {
			current = engine;
		}
	}
}
