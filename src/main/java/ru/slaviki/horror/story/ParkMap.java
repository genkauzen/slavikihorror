package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.WeakHashMap;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.build.Spots;

/** Карта участка: до восьми ближайших мест вокруг настенной карты или щита (плюс минимум две вышки и ближайший канатный спуск). Его вышки нет нарочно. */
public final class ParkMap {
	private static final List<String> SHOWN = List.of(Sites.TOWERS, Sites.CAMP, Sites.HUT, Sites.WELL, Sites.VILLAGE,
			Sites.PERCH, Sites.GATE, Sites.PIER, Sites.HALT, Sites.RIDGE,
			Sites.RINK, Sites.BUS, Sites.RELAY, Sites.POST);
	private static final List<String> SETS = SHOWN.stream().map(Sites::set).distinct().toList();
	private static final int MOST = 8, TRIES = 20;
	private static final double OWN = 40, FAR = 1200, BEYOND = 3200;
	/** Места не двигаются: считаем один раз на точку */
	private static final Map<ServerLevel, Map<BlockPos, List<Mark>>> KNOWN = new WeakHashMap<>();
	private static final Map<ServerLevel, Map<String, Mark>> NEAREST_CACHE = new WeakHashMap<>();
	private static final Map<ServerLevel, Map<String, BlockPos>> POS_CACHE = new WeakHashMap<>();

	private ParkMap() {
	}

	/** kind - номер в SHOWN */
	public record Mark(int kind, int x, int z) {
		static final StreamCodec<ByteBuf, Mark> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Mark::kind, ByteBufCodecs.INT, Mark::x, ByteBufCodecs.INT, Mark::z, Mark::new);

		public String name() {
			return "place.slaviki_story." + SHOWN.get(Math.floorMod(kind, SHOWN.size()));
		}

		public String siteKind() {
			return SHOWN.get(Math.floorMod(kind, SHOWN.size()));
		}
	}

	/** Все места, которые уже кто-то видел на картах */
	public static List<Mark> known(ServerLevel level) {
		return KNOWN.getOrDefault(level, Map.of()).values().stream().flatMap(List::stream).distinct().toList();
	}

	/** scratched - биты меток, которые сегодня процарапаны */
	public record View(BlockPos here, List<Mark> marks, int scratched) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(StoryInit.id("park_map"));
		public static final StreamCodec<ByteBuf, View> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, View::here, Mark.CODEC.apply(ByteBufCodecs.list(16)), View::marks, ByteBufCodecs.VAR_INT, View::scratched, View::new);

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	static void open(ServerPlayer player, BlockPos at) {
		ServerLevel level = player.serverLevel();
		List<Mark> marks = around(level, at);
		Story story = Story.of(level);
		if (story.dossier().hearAll(marks)) {
			story.setDirty();
		}
		story.finish(level, Task.READ_MAP);
		int scratched = 0;
		for (int i = 0; i < marks.size(); i++) {
			scratched |= ru.slaviki.horror.story.trail.Haunt.today(level.getSeed(), ru.slaviki.horror.night.Night.day(level.getDayTime()), marks.get(i).x, marks.get(i).z) ? 1 << i : 0;
		}
		StoryNet.send(player, new View(at, marks, scratched));
	}

	public static List<Mark> around(ServerLevel level, BlockPos at) {
		return KNOWN.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(at.immutable(), p -> search(level, p));
	}

	private record Guess(String set, ChunkPos chunk, double far) {
	}

	private static List<Mark> search(ServerLevel level, BlockPos at) {
		var sets = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
		var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		var state = level.getChunkSource().getGeneratorState();
		List<Guess> guesses = new ArrayList<>();
		for (String kind : SETS) {
			var key = ResourceKey.create(Registries.STRUCTURE_SET, StoryInit.id(kind));
			var set = sets.getHolder(key).orElse(null);
			if (set == null || !(set.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spots) || state.possibleStructureSets().stream().noneMatch(each -> each.is(key))) {
				continue;
			}
			java.util.Set<ChunkPos> chunks = new java.util.HashSet<>();
			ChunkPos main = spots instanceof Spots own ? own.main(state) : null;
			if (main != null) {
				chunks.add(main);
			}
			for (int i = -2; i <= 2; i++) {
				for (int j = -2; j <= 2; j++) {
					ChunkPos one = spots.getPotentialStructureChunk(state.getLevelSeed(), (at.getX() >> 4) + i * spots.spacing(), (at.getZ() >> 4) + j * spots.spacing());
					if (spots.isStructureChunk(state, one.x, one.z)) {
						chunks.add(one);
					}
				}
			}
			for (ChunkPos chunk : chunks) {
				double far = Math.hypot(chunk.getMiddleBlockX() - at.getX(), chunk.getMiddleBlockZ() - at.getZ());
				if (far < FAR) {
					guesses.add(new Guess(kind, chunk, far));
				}
			}
		}
		guesses.sort(Comparator.comparingDouble(Guess::far));
		List<Mark> found = new ArrayList<>();
		int examined = 0;
		for (Guess guess : guesses) {
			if (examined >= TRIES) {
				break;
			}
			var structure = structures.get(StoryInit.id(guess.set));
			if (structure == null) {
				continue;
			}
			// начало постройки считается без земли вокруг: пустые/OldLand чанки пропускаем, не тратя TRIES
			var start = level.getChunk(guess.chunk.x, guess.chunk.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
			if (start == null || start.getPieces().isEmpty()) {
				continue;
			}
			examined++;
			for (StructurePiece piece : start.getPieces()) {
				if (piece instanceof PlacePiece own && SHOWN.contains(own.kind) && Math.hypot(own.origin.getX() - at.getX(), own.origin.getZ() - at.getZ()) > OWN) {
					found.add(new Mark(SHOWN.indexOf(own.kind), own.origin.getX(), own.origin.getZ()));
				}
			}
		}
		found.sort(Comparator.comparingDouble(mark -> Math.hypot(mark.x - at.getX(), mark.z - at.getZ())));
		List<Mark> near = new ArrayList<>(found.subList(0, Math.min(MOST, found.size())));
		int tower = SHOWN.indexOf(Sites.TOWERS);
		// дело «три вышки»: гарантируем минимум две другие вышки на карте
		for (int guard = 0; guard < 2 && near.stream().filter(mark -> mark.kind == tower).count() < 2; guard++) {
			List<BlockPos> skip = near.stream().filter(m -> m.kind == tower).map(m -> new BlockPos(m.x, 0, m.z)).toList();
			Mark beyond = nearest(level, at, Sites.TOWERS, skip, BEYOND);
			if (beyond == null || near.contains(beyond)) {
				break;
			}
			insertGuaranteed(near, beyond, tower);
		}
		// гарантируем ближайший канатный спуск (ridge или perch), если в радиусе есть
		int ridge = SHOWN.indexOf(Sites.RIDGE), perch = SHOWN.indexOf(Sites.PERCH);
		if (near.stream().noneMatch(m -> m.kind == ridge || m.kind == perch)) {
			Mark zipA = nearest(level, at, Sites.RIDGE, List.of(), BEYOND);
			Mark zipB = nearest(level, at, Sites.PERCH, List.of(), BEYOND);
			Mark pick = zipA == null ? zipB : zipB == null ? zipA
					: Math.hypot(zipA.x - at.getX(), zipA.z - at.getZ()) <= Math.hypot(zipB.x - at.getX(), zipB.z - at.getZ()) ? zipA : zipB;
			if (pick != null && !near.contains(pick)) {
				insertGuaranteed(near, pick, tower);
			}
		}
		return List.copyOf(near);
	}

	private static void insertGuaranteed(List<Mark> near, Mark added, int towerKind) {
		int ridgeKind = SHOWN.indexOf(Sites.RIDGE), perchKind = SHOWN.indexOf(Sites.PERCH);
		for (int i = near.size() - 1; near.size() >= MOST && i >= 0; i--) {
			int k = near.get(i).kind;
			if (k != towerKind && k != ridgeKind && k != perchKind) {
				near.remove(i);
			}
		}
		if (near.size() < MOST) {
			near.add(added);
		}
	}

	/** Ближайшее место указанного вида (кроме skip, не ближе OWN и не дальше maxDist); null - нет */
	public static Mark nearest(ServerLevel level, BlockPos at, String kind, java.util.Collection<BlockPos> skip, double maxDist) {
		String setName = Sites.set(kind);
		String cacheKey = kind + "@" + (at.getX() >> 6) + "," + (at.getZ() >> 6) + ":" + (int) maxDist + ":" + skip.size();
		if (skip.isEmpty()) {
			Mark cached = NEAREST_CACHE.computeIfAbsent(level, l -> new HashMap<>()).get(cacheKey);
			if (cached != null) {
				return cached;
			}
		}
		var setId = StoryInit.id(setName);
		var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getHolder(ResourceKey.create(Registries.STRUCTURE_SET, setId)).orElse(null);
		var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(setId);
		var state = level.getChunkSource().getGeneratorState();
		if (structure == null || set == null || !(set.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spots)) {
			return null;
		}
		if (state.possibleStructureSets().stream().noneMatch(each -> each.is(ResourceKey.create(Registries.STRUCTURE_SET, setId)))) {
			return null;
		}
		int range = Math.max(2, (int) Math.ceil(maxDist / (spots.spacing() * 16.0)) + 1);
		java.util.Set<ChunkPos> seen = new java.util.HashSet<>();
		List<Guess> guesses = new ArrayList<>();
		if (spots instanceof Spots own) {
			ChunkPos main = own.main(state);
			if (main != null && seen.add(main)) {
				double far = Math.hypot(main.getMiddleBlockX() - at.getX(), main.getMiddleBlockZ() - at.getZ());
				if (far < maxDist) {
					guesses.add(new Guess(setName, main, far));
				}
			}
		}
		for (int i = -range; i <= range; i++) {
			for (int j = -range; j <= range; j++) {
				ChunkPos one = spots.getPotentialStructureChunk(state.getLevelSeed(), (at.getX() >> 4) + i * spots.spacing(), (at.getZ() >> 4) + j * spots.spacing());
				if (!seen.add(one)) {
					continue;
				}
				double far = Math.hypot(one.getMiddleBlockX() - at.getX(), one.getMiddleBlockZ() - at.getZ());
				if (far < maxDist && spots.isStructureChunk(state, one.x, one.z)) {
					guesses.add(new Guess(setName, one, far));
				}
			}
		}
		guesses.sort(Comparator.comparingDouble(Guess::far));
		int shownIdx = SHOWN.indexOf(kind);
		for (Guess guess : guesses) {
			var chunk = starts(level, guesses, guess);
			if (chunk == null) {
				return null;     // ещё не создан: ответ будет в следующий раз, сервер не ждёт
			}
			var start = chunk.getStartForStructure(structure);
			if (start == null) {
				continue;
			}
			BlockPos found = start.getPieces().stream()
					.filter(piece -> piece instanceof PlacePiece own && own.kind.equals(kind))
					.map(piece -> ((PlacePiece) piece).origin)
					.filter(pos -> Math.hypot(pos.getX() - at.getX(), pos.getZ() - at.getZ()) > OWN)
					.filter(pos -> skip.stream().noneMatch(s -> Math.hypot(pos.getX() - s.getX(), pos.getZ() - s.getZ()) < 48))
					.min(Comparator.comparingDouble(pos -> Math.hypot(pos.getX() - at.getX(), pos.getZ() - at.getZ())))
					.orElse(null);
			if (found != null) {
				Mark result = new Mark(shownIdx >= 0 ? shownIdx : 0, found.getX(), found.getZ());
				if (skip.isEmpty()) {
					NEAREST_CACHE.computeIfAbsent(level, l -> new HashMap<>()).put(cacheKey, result);
				}
				return result;
			}
		}
		return null;
	}

	/** Ближайшая координата любого Sites-места (в том числе CASTLE, CRYPT, HIS) */
	public static BlockPos nearestPos(ServerLevel level, BlockPos at, String kind, java.util.Collection<BlockPos> skip, double maxDist) {
		// строка цели спрашивает это раз в две секунды: на том же пятачке ответ тот же
		String cacheKey = kind + "@" + (at.getX() >> 6) + "," + (at.getZ() >> 6) + ":" + (int) maxDist + ":" + skip.hashCode();
		Map<String, BlockPos> cache = POS_CACHE.computeIfAbsent(level, l -> new HashMap<>());
		BlockPos cached = cache.get(cacheKey);
		if (cached != null) {
			return cached;
		}
		String setName = Sites.set(kind);
		var setId = StoryInit.id(setName);
		var set = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getHolder(ResourceKey.create(Registries.STRUCTURE_SET, setId)).orElse(null);
		var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(setId);
		var state = level.getChunkSource().getGeneratorState();
		if (structure == null || set == null || !(set.value().placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement spots)) {
			return null;
		}
		if (state.possibleStructureSets().stream().noneMatch(each -> each.is(ResourceKey.create(Registries.STRUCTURE_SET, setId)))) {
			return null;
		}
		int range = Math.max(2, (int) Math.ceil(maxDist / (spots.spacing() * 16.0)) + 1);
		java.util.Set<ChunkPos> seen = new java.util.HashSet<>();
		List<Guess> guesses = new ArrayList<>();
		if (spots instanceof Spots own) {
			ChunkPos main = own.main(state);
			if (main != null && seen.add(main)) {
				double far = Math.hypot(main.getMiddleBlockX() - at.getX(), main.getMiddleBlockZ() - at.getZ());
				if (far < maxDist) {
					guesses.add(new Guess(setName, main, far));
				}
			}
		}
		for (int i = -range; i <= range; i++) {
			for (int j = -range; j <= range; j++) {
				ChunkPos one = spots.getPotentialStructureChunk(state.getLevelSeed(), (at.getX() >> 4) + i * spots.spacing(), (at.getZ() >> 4) + j * spots.spacing());
				if (!seen.add(one)) {
					continue;
				}
				double far = Math.hypot(one.getMiddleBlockX() - at.getX(), one.getMiddleBlockZ() - at.getZ());
				if (far < maxDist && spots.isStructureChunk(state, one.x, one.z)) {
					guesses.add(new Guess(setName, one, far));
				}
			}
		}
		guesses.sort(Comparator.comparingDouble(Guess::far));
		for (Guess guess : guesses) {
			var chunk = starts(level, guesses, guess);
			if (chunk == null) {
				return null;     // ещё не создан: ответ будет в следующий раз, сервер не ждёт
			}
			var start = chunk.getStartForStructure(structure);
			if (start == null) {
				continue;
			}
			BlockPos found = start.getPieces().stream()
					.filter(piece -> piece instanceof PlacePiece own && own.kind.equals(kind))
					.map(piece -> ((PlacePiece) piece).origin)
					.filter(pos -> skip.stream().noneMatch(s -> Math.hypot(pos.getX() - s.getX(), pos.getZ() - s.getZ()) < 48))
					.min(Comparator.comparingDouble(pos -> Math.hypot(pos.getX() - at.getX(), pos.getZ() - at.getZ())))
					.orElse(null);
			if (found != null) {
				cache.put(cacheKey, found.immutable());
				return found.immutable();
			}
		}
		return null;
	}

	/** Заготовки кусков мира, о которых уже спросили. Раньше сервер ждал каждую, и на нехоженой карте это были секунды */
	private static final Map<ServerLevel, Map<Long, java.util.concurrent.CompletableFuture<net.minecraft.server.level.ChunkResult<net.minecraft.world.level.chunk.ChunkAccess>>>> ASKED = new java.util.WeakHashMap<>();
	private static final int AHEAD = 4;

	/** Кусок с началами построек; null - ещё считается. Заодно просит несколько следующих */
	private static net.minecraft.world.level.chunk.ChunkAccess starts(ServerLevel level, List<Guess> guesses, Guess guess) {
		var source = level.getChunkSource();
		var now = source.getChunkNow(guess.chunk.x, guess.chunk.z);
		if (now != null) {
			return now;
		}
		var asked = ASKED.computeIfAbsent(level, l -> new HashMap<>());
		for (int i = guesses.indexOf(guess), end = Math.min(guesses.size(), i + AHEAD); i < end; i++) {
			ChunkPos at = guesses.get(i).chunk;
			// с чужого потока просьба не блокирует
			asked.computeIfAbsent(at.toLong(), key -> java.util.concurrent.CompletableFuture
					.supplyAsync(() -> source.getChunkFuture(at.x, at.z, ChunkStatus.STRUCTURE_STARTS, true), net.minecraft.Util.backgroundExecutor()).thenCompose(java.util.function.Function.identity()));
		}
		var future = asked.get(guess.chunk.toLong());
		if (!future.isDone()) {
			return null;
		}
		var result = future.isCompletedExceptionally() ? null : future.join().orElse(null);
		if (result == null) {
			asked.remove(guess.chunk.toLong());
		}
		return result;
	}
}
