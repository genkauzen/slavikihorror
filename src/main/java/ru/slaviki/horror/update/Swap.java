package ru.slaviki.horror.update;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Меняет файлы, когда игра уже закрыта: отдельная программа из одного класса, только стандартная Java. Игра держит свои jar открытыми, и на Windows их иначе не заменить.
 * Каждый старый файл сначала уходит в backup. Не вышло хоть с одним - всё возвращается как было.
 * swap <папка игры> <рабочая папка> <номер процесса игры>
 */
public final class Swap {
	private Swap() {
	}

	public static void main(String[] args) throws Exception {
		Path game = Path.of(args[0]).toAbsolutePath().normalize(), work = Path.of(args[1]).toAbsolutePath().normalize();
		var running = ProcessHandle.of(Long.parseLong(args[2]));
		if (running.isPresent()) {
			try {
				running.get().onExit().get(5, TimeUnit.MINUTES);
			} catch (java.util.concurrent.TimeoutException stuck) {
				Files.writeString(work.resolve("result.txt"), "fail\nигра так и не закрылась");
				return;
			}
		}
		run(game, work, 120);
	}

	/** tries - сколько раз по половине секунды ждать, пока файл отпустят. true - всё поменялось */
	static boolean run(Path game, Path work, int tries) throws IOException {
		Path stage = work.resolve("stage"), backup = work.resolve("backup"), fresh = work.resolve("backup-new");
		List<String[]> steps = new ArrayList<>();
		for (String line : Files.readAllLines(stage.resolve("plan.tsv"), StandardCharsets.UTF_8)) {
			if (!line.isBlank()) {
				steps.add(line.split("\t", 2));
			}
		}
		rescue(game, fresh.resolve("files"));
		clear(fresh);
		Files.createDirectories(fresh);
		List<String[]> done = new ArrayList<>();
		try {
			for (String[] step : steps) {
				Path target = inside(game, step[1]);
				if (Files.exists(target)) {
					move(target, fresh.resolve("files").resolve(step[1]), tries);
					done.add(new String[]{"OLD", step[1]});
				}
				if (step[0].equals("PUT")) {
					move(stage.resolve("files").resolve(step[1]), target, tries);
					done.add(new String[]{"NEW", step[1]});
				}
			}
		} catch (IOException | RuntimeException broken) {
			String more = "";
			for (int i = done.size() - 1; i >= 0; i--) {
				String path = done.get(i)[1];
				try {
					if (done.get(i)[0].equals("NEW")) {
						move(game.resolve(path), stage.resolve("files").resolve(path), tries);
					} else {
						move(fresh.resolve("files").resolve(path), game.resolve(path), tries);
					}
				} catch (IOException worse) {
					more = "\nне вернулся на место: " + path + ", он лежит в " + fresh;
				}
			}
			Files.writeString(work.resolve("result.txt"), "fail\n" + broken.getClass().getSimpleName() + ": " + broken.getMessage() + more);
			return false;
		}
		// чем вернуть всё назад: что было - на место, чего не было - убрать
		List<String> undo = new ArrayList<>();
		for (String[] step : steps) {
			undo.add((Files.exists(fresh.resolve("files").resolve(step[1])) ? "PUT\t" : "DEL\t") + step[1]);
		}
		Files.write(fresh.resolve("plan.tsv"), undo, StandardCharsets.UTF_8);
		Path state = work.resolve("installed.json");
		if (Files.exists(state)) {
			Files.move(state, fresh.resolve("pack.json"), StandardCopyOption.REPLACE_EXISTING);
		}
		if (Files.exists(stage.resolve("pack.json"))) {
			Files.move(stage.resolve("pack.json"), state, StandardCopyOption.REPLACE_EXISTING);
		}
		clear(backup);
		Files.move(fresh, backup);
		clear(stage);
		Files.writeString(work.resolve("result.txt"), "ok\n");
		return true;
	}

	/** Прошлую замену оборвали на середине, например выключили компьютер: сначала вернуть то, чего сейчас не хватает */
	private static void rescue(Path game, Path files) throws IOException {
		if (!Files.isDirectory(files)) {
			return;
		}
		List<Path> all;
		try (var walk = Files.walk(files)) {
			all = walk.filter(Files::isRegularFile).toList();
		}
		for (Path file : all) {
			Path home = inside(game, files.relativize(file).toString());
			if (!Files.exists(home)) {
				move(file, home, 4);
			}
		}
	}

	private static Path inside(Path game, String path) throws IOException {
		Path target = game.resolve(path).normalize();
		if (!target.startsWith(game) || target.equals(game)) {
			throw new IOException("путь ведёт из папки сборки: " + path);
		}
		return target;
	}

	private static void move(Path from, Path to, int tries) throws IOException {
		Files.createDirectories(to.getParent());
		for (int i = 0; ; i++) {
			try {
				Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
				return;
			} catch (NoSuchFileException gone) {
				throw gone;
			} catch (IOException busy) {
				if (i >= tries) {
					throw busy;      // файл так и держит антивирус или вторая игра
				}
				try {
					Thread.sleep(500);
				} catch (InterruptedException stop) {
					throw new IOException(stop);
				}
			}
		}
	}

	static void clear(Path folder) throws IOException {
		if (!Files.exists(folder)) {
			return;
		}
		List<Path> all;
		try (var walk = Files.walk(folder)) {
			all = new ArrayList<>(walk.toList());
		}
		for (int i = all.size() - 1; i >= 0; i--) {
			Files.deleteIfExists(all.get(i));
		}
	}
}
