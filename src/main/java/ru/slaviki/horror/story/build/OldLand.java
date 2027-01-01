package ru.slaviki.horror.story.build;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Куски мира, созданные до появления новых мест. Новое место рядом с ними не начинается: иначе оно вышло бы обрезанным
 * по границе старой земли. Список снимается один раз с заголовков файлов мира, до первой генерации; у нового мира он пуст.
 */
public final class OldLand extends SavedData {
	private static final Pattern REGION = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");
	private static volatile LongSet known = new LongOpenHashSet();

	private LongSet chunks = new LongOpenHashSet();

	public static void init() {
		ServerWorldEvents.LOAD.register((server, level) -> {
			if (level.dimension() == Level.OVERWORLD) {
				known = of(level).chunks;
				Nooks.opened(level.getChunkSource().getGeneratorState());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> known = new LongOpenHashSet());
	}

	private static OldLand of(ServerLevel level) {
		Factory<OldLand> factory = new Factory<>(OldLand::new, OldLand::load, null);
		OldLand land = level.getDataStorage().get(factory, "slaviki_old_land");
		if (land == null) {
			land = new OldLand();
			scan(DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("region"), land.chunks);
			land.setDirty();
			level.getDataStorage().set("slaviki_old_land", land);
			// сразу на диск: оборвись первый запуск, второй принял бы за старую и ту землю, что уже создана с новыми местами
			level.getDataStorage().save();
		}
		return land;
	}

	/** Повторный обход заголовков region/r.*.*.mca: все уже созданные куски добавляются к списку старой земли. */
	public static void rescan(MinecraftServer server) {
		ServerLevel level = server.overworld();
		OldLand land = of(level);
		Path folder = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region");
		LongOpenHashSet found = new LongOpenHashSet();
		scan(folder, found);
		add(level, land, found);
	}

	/** То же, но без заготовок, дальше starts не ушедших: в них новая постройка ещё встанет целиком. */
	public static void rescanBuilt(MinecraftServer server) {
		ServerLevel level = server.overworld();
		OldLand land = of(level);
		LongOpenHashSet found = new LongOpenHashSet();
		scan(DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT)).resolve("region"), found);
		found.removeAll(land.chunks);
		var scanner = level.getChunkSource().chunkScanner();
		found.removeIf((long at) -> {
			CollectFields fields = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"));
			scanner.scanChunk(new ChunkPos(at), fields).join();
			return fields.getResult() instanceof CompoundTag tag && blank(tag.getString("Status"));
		});
		add(level, land, found);
	}

	/** Заготовка без ссылок на постройки. Не прочитали статус - считаем землю занятой */
	public static boolean blank(String status) {
		return status.equals("minecraft:empty") || status.equals("minecraft:structure_starts");
	}

	private static void add(ServerLevel level, OldLand land, LongSet found) {
		LongOpenHashSet next = new LongOpenHashSet(land.chunks);
		if (next.addAll(found)) {
			land.chunks = next;
			land.setDirty();
			level.getDataStorage().save();
		}
		known = land.chunks;
	}

	/** Первые 4 КБ файла - где лежит каждый кусок; ноль - его ещё не создавали */
	public static void scan(Path folder, LongSet into) {
		if (!Files.isDirectory(folder)) {
			return;
		}
		try (Stream<Path> files = Files.list(folder)) {
			for (Path file : files.toList()) {
				Matcher name = REGION.matcher(file.getFileName().toString());
				if (!name.matches()) {
					continue;
				}
				byte[] head;
				try (InputStream in = Files.newInputStream(file)) {
					head = in.readNBytes(4096);
				}
				ByteBuffer table = ByteBuffer.wrap(head);
				int rx = Integer.parseInt(name.group(1)) << 5, rz = Integer.parseInt(name.group(2)) << 5;
				for (int i = 0; i < head.length / 4; i++) {
					if (table.getInt(i * 4) != 0) {
						into.add(ChunkPos.asLong(rx + (i & 31), rz + (i >> 5)));
					}
				}
			}
		} catch (IOException e) {
			// без списка мир остался бы без защиты: лучше не запуститься, чем испортить
			throw new java.io.UncheckedIOException("не прочитать " + folder, e);
		}
	}

	/** Есть ли старая земля не дальше reach кусков */
	public static boolean near(ChunkPos at, int reach) {
		return near(known, at, reach);
	}

	public static boolean near(LongSet land, ChunkPos at, int reach) {
		for (int x = -reach; !land.isEmpty() && x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				if (land.contains(ChunkPos.asLong(at.x + x, at.z + z))) {
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLongArray("Chunks", chunks.toLongArray());
		return tag;
	}

	private static OldLand load(CompoundTag tag, HolderLookup.Provider registries) {
		OldLand land = new OldLand();
		for (long at : tag.getLongArray("Chunks")) {
			land.chunks.add(at);
		}
		return land;
	}
}
