package ru.slaviki.horror.world;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.slaviki.horror.story.build.OldLand;

/**
 * Версия мира лежит в самом мире. Старый мир при первом запуске проходит недостающие шаги по порядку, ровно один раз.
 * Уже созданные куски карты не меняются: новые места появляются обычной генерацией там, где ещё никто не был.
 *
 * Меняешь генерацию или сохранённые данные - добавь шаг в STEPS, строку в ОБНОВЛЕНИЯ.md и проверь на копии старого мира.
 */
public final class Upgrade extends SavedData {
	private static final Logger LOG = LoggerFactory.getLogger("slavikihorror/world");
	private static final String FILE = "slavikihorror_version";

	/** version - номер мира после шага, name - версия мода, в которой шаг появился */
	record Step(int version, String name, java.util.function.Consumer<MinecraftServer> run) {
	}

	static final List<Step> STEPS = List.of(new Step(1, "1.0.0", Upgrade::first), new Step(2, "1.1.0", server -> {
		// перекладывать нечего: новые листы и сцены вечера пишутся в новые данные. Шаг нужен ради копии: 1.0 их не поймёт
	}), new Step(3, "1.2.0", Upgrade::third), new Step(4, "1.3.0", server -> {
		// 1.3.0: Heard/Board/новые задачи пишутся в slaviki_story с безопасными значениями по умолчанию.
		// Не пересканируем OldLand, чтобы задетые картами пустые чанки не блокировали новые места.
	}), new Step(5, "1.4.0", Upgrade::fifth), new Step(6, "1.5.0", server -> {
		// перекладывать нечего: привычки, прощение и имена камер пишутся рядом с прежним, без них берутся обычные значения.
		// Новых мест нет, вентилятор появляется только в ещё не созданных вышках. Шаг нужен ради копии: 1.4 нового не поймёт
	}), new Step(7, "2.0.0", server -> {
		// Перекладывать нечего: глава, техника, одежда и мороз пишутся в новые данные. Карта парка включается только отметкой
		// data/slaviki_park.on (см. park.ParkWorld и tools/chapter2.py): без переноса старый мир остаётся при своей земле.
		// Шаг нужен ради копии: 1.5 новых вещей и блоков не поймёт
	}), new Step(8, "2.1.0", server -> {
		// Перекладывать нечего: восьмая ячейка одежды, места в машинах, запас колонок и погода дочитываются сами (Wear.slots, Vehicle, Pumps, Frosts).
		// Новые вагоны, мебель и аппарат появляются только в нехоженых местах. Шаг нужен ради копии: 2.0 новых вещей не поймёт
	}));
	/** Папка с копией данных перед обновлением до этой версии */
	static final String BACKUP = "до-обновления-2.1";
	public static final int NOW = STEPS.getLast().version;

	private int version;
	/** С какой версии обновился: 0 - мир до 1.0, NOW - создан сразу новым */
	private int from;

	private Upgrade() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(Upgrade::check);
	}

	public static int version(MinecraftServer server) {
		Upgrade data = server.overworld().getDataStorage().get(new Factory<>(Upgrade::new, Upgrade::load, null), FILE);
		return data == null ? 0 : data.version;
	}

	/** true - мир сейчас обновился */
	static boolean check(MinecraftServer server) {
		var storage = server.overworld().getDataStorage();
		var factory = new Factory<>(Upgrade::new, Upgrade::load, null);
		Upgrade data = storage.get(factory, FILE);
		if (data == null) {
			data = new Upgrade();
			boolean fresh = server.overworld().getGameTime() == 0;
			data.version = data.from = fresh ? NOW : 0;
			storage.set(FILE, data);
			data.setDirty();
		}
		if (data.version > NOW) {
			LOG.warn("Мир новее мода: версия мира {}, мод знает {}. Поставь свежую сборку, иначе новое пропадёт", data.version, NOW);
			return false;
		}
		if (data.version == NOW) {
			LOG.info("Мир версии {}, обновлять нечего", NOW);
			return false;
		}
		try {
			backup(server.getWorldPath(LevelResource.ROOT).normalize());
		} catch (IOException | UncheckedIOException e) {
			LOG.error("Не вышло сохранить копию данных мира, обновление отложено до следующего запуска", e);
			return false;
		}
		int before = data.version;
		for (Step step : STEPS) {
			if (step.version > data.version) {
				step.run.accept(server);
				data.version = step.version;
				data.setDirty();
				LOG.info("Мир обновлён до {} (шаг {})", step.name, step.version);
			}
		}
		// отметка попадает на диск сразу: обрыв питания не должен запустить перенос второй раз
		storage.save();
		LOG.info("Перенос мира закончен: {} -> {}. Дома, сундуки, камеры и журнал не менялись", before, data.version);
		return true;
	}

	/** 1.0.0. Блоки и предметы остались при своих именах и значениях, переделывать их не нужно. Кто застрял в Аду или Крае - домой. */
	private static void first(MinecraftServer server) {
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			Sealed.home(player);
		}
	}

	/** 1.2.0. Дописываем уже созданные куски карты в список старой земли, чтобы новые места не обрезались на границе. */
	private static void third(MinecraftServer server) {
		OldLand.rescan(server);
	}

	/**
	 * 1.4.0. Каток и прочее не должны обрезаться о землю, созданную с 1.2.0. Целиком заголовки, как в шаге 3, брать нельзя:
	 * карты с тех пор заводят пустые заготовки далеко вокруг, и они закрыли бы новые места (см. шаг 4). Поэтому только настроенная земля.
	 */
	private static void fifth(MinecraftServer server) {
		OldLand.rescanBuilt(server);
	}

	/** Только полностью записанная копия получает итоговое имя. После сбоя следующий запуск повторит копирование. */
	static void backup(Path world) throws IOException {
		Path to = world.resolve(BACKUP);
		if (Files.isDirectory(to)) {
			return;
		}
		Path staging = Files.createTempDirectory(world, ".backup-2.0-");
		if (!Files.notExists(world.resolve("level.dat"))) {
			Files.copy(world.resolve("level.dat"), staging.resolve("level.dat"));
		}
		for (String part : List.of("data", "playerdata")) {
			Path source = world.resolve(part);
			if (Files.notExists(source)) {
				continue;
			}
			Files.createDirectory(staging.resolve(part));
			try (Stream<Path> files = Files.list(source)) {
				for (Path file : files.filter(Files::isRegularFile).toList()) {
					Files.copy(file, staging.resolve(part).resolve(file.getFileName().toString()));
				}
			}
		}
		Files.move(staging, to);
	}

	private static Upgrade load(CompoundTag tag, HolderLookup.Provider registries) {
		Upgrade data = new Upgrade();
		data.version = tag.getInt("Version");
		data.from = tag.getInt("From");
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putInt("Version", version);
		tag.putInt("From", from);
		return tag;
	}

	/** Для тестов: мир снова старый */
	static void age(MinecraftServer server) {
		Upgrade data = new Upgrade();
		server.overworld().getDataStorage().set(FILE, data);
	}
}
