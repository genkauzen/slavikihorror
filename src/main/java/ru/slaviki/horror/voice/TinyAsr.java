package ru.slaviki.horror.voice;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;

/**
 * Русское распознавание tinyASR на компьютере, где идёт сервер. Библиотека и модель лежат рядом с настройками (config/slaviki_asr),
 * в мод не входят; нет их - фразы разбираются по интонации, как раньше. Сеть не нужна. Зовут из одного фонового потока.
 */
public final class TinyAsr implements SpeechToText {
	private static final String MODEL = "ru.tzf", VAD = "silero_vad.onnx";
	/** 48 -> 16 кГц: срез и каждый третий отсчёт */
	private static final double[] LOW = lowPass(48, 7200.0 / 48000);
	private static final Pattern TEXT = Pattern.compile("\"text\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

	private final Path libraryPath;
	private final Function open, push, finish, next, free;
	private final Pointer models;

	private TinyAsr(Path dir) {
		Path normal = dir.toAbsolutePath().normalize();
		Path lib = library(normal);
		if (lib == null) {
			throw new IllegalStateException(missing(normal));
		}
		libraryPath = lib;
		NativeLibrary library = NativeLibrary.getInstance(lib.toString());
		open = library.getFunction("tinyasr_file_new");
		push = library.getFunction("tinyasr_file_push");
		finish = library.getFunction("tinyasr_file_finish");
		next = library.getFunction("tinyasr_file_next");
		free = library.getFunction("tinyasr_file_free");
		byte[] error = new byte[512];
		models = library.getFunction("tinyasr_load_file").invokePointer(new Object[]{normal.resolve(MODEL).toString(), normal.resolve(VAD).toString(), error, (long) error.length});
		if (models == null) {
			throw new IllegalStateException(new String(error, StandardCharsets.UTF_8).trim());
		}
	}

	String libraryName() {
		return libraryPath.getFileName().toString();
	}

	private static boolean isWindows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	private static Path library(Path dir) {
		Path normal = dir.toAbsolutePath().normalize();
		Path primary = normal.resolve(System.mapLibraryName("tinyasr"));
		if (Files.isRegularFile(primary)) {
			return primary;
		}
		Path mingw = normal.resolve("libtinyasr.dll");
		return isWindows() && Files.isRegularFile(mingw) ? mingw : null;
	}

	/** null - все файлы на месте, иначе короткое описание, чего не хватает в dir */
	public static String missing(Path dir) {
		Path normal = dir.toAbsolutePath().normalize();
		if (!Files.isDirectory(normal)) {
			return "нет папки " + normal;
		}
		List<String> absent = new ArrayList<>();
		if (library(normal) == null) {
			String lib = System.mapLibraryName("tinyasr");
			absent.add(isWindows() ? lib + " (или libtinyasr.dll)" : lib);
		}
		if (!Files.isRegularFile(normal.resolve(MODEL))) {
			absent.add(MODEL);
		}
		if (!Files.isRegularFile(normal.resolve(VAD))) {
			absent.add(VAD);
		}
		return absent.isEmpty() ? null : "в " + normal + " нет: " + String.join(", ", absent);
	}

	/** null - в папке не хватает файлов. Ошибка загрузки летит наружу: пусть попадёт в лог */
	public static TinyAsr load(Path dir) {
		return missing(dir) == null ? new TinyAsr(dir) : null;
	}

	@Override
	public String recognize(short[] pcm) {
		float[] thin = thin(pcm);
		byte[] error = new byte[256];
		Pointer file = open.invokePointer(new Object[]{models, "ru", 0, error, (long) error.length});
		if (file == null) {
			String msg = new String(error, StandardCharsets.UTF_8).trim();
			if (!msg.isEmpty()) {
				PhraseStore.LOG.warn("tinyASR file_new ошибка: {}", msg);
			}
			return null;
		}
		try {
			push.invokeVoid(new Object[]{file, thin, (long) thin.length});
			finish.invokeVoid(new Object[]{file});
			StringBuilder said = new StringBuilder();
			for (Pointer part; (part = next.invokePointer(new Object[]{file})) != null; ) {
				Matcher text = TEXT.matcher(part.getString(0, "UTF-8"));
				while (text.find()) {
					said.append(said.isEmpty() ? "" : " ").append(text.group(1).replace("\\\"", "\"").replace("\\n", " "));
				}
			}
			return said.isEmpty() ? null : said.toString().trim();
		} finally {
			free.invokeVoid(new Object[]{file});
		}
	}

	static float[] thin(short[] pcm) {
		float[] out = new float[pcm.length / 3];
		int half = LOW.length / 2;
		for (int i = 0; i < out.length; i++) {
			double sum = 0;
			for (int k = 0; k < LOW.length; k++) {
				int at = i * 3 + k - half;
				if (at >= 0 && at < pcm.length) {
					sum += LOW[k] * pcm[at];
				}
			}
			out[i] = (float) Math.max(-1, Math.min(1, sum / 32768));
		}
		return out;
	}

	private static double[] lowPass(int half, double cut) {
		double[] taps = new double[half * 2 + 1];
		double sum = 0;
		for (int i = 0; i < taps.length; i++) {
			double x = i - half, sinc = x == 0 ? 2 * cut : Math.sin(2 * Math.PI * cut * x) / (Math.PI * x);
			sum += taps[i] = sinc * (.54 - .46 * Math.cos(Math.PI * i / half));
		}
		for (int i = 0; i < taps.length; i++) {
			taps[i] /= sum;
		}
		return taps;
	}
}
