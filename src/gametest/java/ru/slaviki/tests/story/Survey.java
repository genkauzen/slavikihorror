package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.trail.TrailPiece;

/** Обычный мир: находит сюжетные места, строит их куски мира и проверяет то же, что тесты. -Dslaviki.survey=зерно */
public class Survey implements ModInitializer {
	@Override
	public void onInitialize() {
		if (System.getProperty("slaviki.survey") == null) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			String park = System.getProperty("slaviki.park", "");
			if (park.startsWith("aerial:")) {
				String[] p = park.split(":");
				Aerial.start(server.overworld(), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
				return;
			}
			try {
				look(server.overworld());
			} catch (Throwable e) {
				e.printStackTrace(System.out);
			}
			System.out.flush();
			Runtime.getRuntime().halt(0);
		});
	}

	private static void say(String text) {
		System.out.println("[Survey] " + text);
	}

	private static void look(ServerLevel level) throws Exception {
		if (System.getProperty("slaviki.park") != null) {
			ParkSurvey.look(level, System.getProperty("slaviki.park"));
			return;
		}
		level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withPermission(4), "story where");
		// этот сервер спавн не ищет; настоящая точка спавна не дальше 80 блоков от этой
		BlockPos spawn = level.getChunkSource().randomState().sampler().findSpawnPosition();
		say("зерно " + level.getSeed() + ", спавн " + spawn.toShortString());
		if (Boolean.getBoolean("slaviki.woods")) {
			Woods.look(level, spawn).forEach(Survey::say);
			return;
		}
		for (String kind : Sites.ALL) {
			BlockPos main = Sites.find(level, kind);
			if (main == null) {
				say("БРАК " + kind + ": места нет");
				continue;
			}
			long begin = System.nanoTime();
			var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(StoryInit.id(kind));
			var start = level.getChunk(main).getStartForStructure(structure);
			if (start == null || !start.isValid()) {
				say("БРАК " + kind + ": постройка не началась у " + main.toShortString());
				continue;
			}
			check(level, kind, start.getPieces(), spawn, begin);
		}
		nooks(level, spawn, Sites.ROUTE, 3);
		nooks(level, spawn, Sites.HIS, 3);
	}

	/** Места, добавленные позже: ближние к спавну и сколько вообще нашли себе землю */
	private static void nooks(ServerLevel level, BlockPos spawn, String set, int show) {
		var sets = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
		var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(StoryInit.id(set));
		var nooks = (ru.slaviki.horror.story.build.Nooks) sets.get(StoryInit.id(set)).placement();
		var state = level.getChunkSource().getGeneratorState();
		List<net.minecraft.world.level.ChunkPos> places = new ArrayList<>();
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				var at = nooks.getPotentialStructureChunk(level.getSeed(), x * nooks.spacing(), z * nooks.spacing());
				if (nooks.isStructureChunk(state, at.x, at.z)) {
					places.add(at);
				}
			}
		}
		places.sort(java.util.Comparator.comparingDouble(at -> Math.hypot(at.getMiddleBlockX() - spawn.getX(), at.getMiddleBlockZ() - spawn.getZ())));
		int stood = 0;
		long all = 0, longest = 0;
		for (var at : places) {
			long begin = System.nanoTime();
			var start = level.getChunk(at.x, at.z, net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
			long took = (System.nanoTime() - begin) / 1000000;
			all += took;
			longest = Math.max(longest, took);
			if (start != null && start.isValid() && stood++ < show) {
				check(level, set, start.getPieces(), spawn, begin);
			}
		}
		say(set + ": клеток 49, подходящих кусков " + places.size() + ", построено " + stood + "; поиск места " + all / Math.max(1, places.size()) + " мс, дольше всего " + longest + " мс");
	}

	private static void check(ServerLevel level, String set, List<StructurePiece> pieces, BlockPos spawn, long begin) {
		int index = 0;
		double near = Double.MAX_VALUE;
		for (StructurePiece each : pieces) {
			if (!(each instanceof PlacePiece piece)) {
				continue;
			}
			String kind = piece.kind;
			BoundingBox box = piece.getBoundingBox();
			for (int x = box.minX() - 16 >> 4; x <= box.maxX() + 16 >> 4; x++) {
				for (int z = box.minZ() - 16 >> 4; z <= box.maxZ() + 16 >> 4; z++) {
					level.getChunk(x, z);
				}
			}
			near = Math.min(near, Math.hypot(piece.origin.getX() - spawn.getX(), piece.origin.getZ() - spawn.getZ()));
			Site site = new Site(level, piece);
			if (kind.equals(Sites.TOWERS) || kind.equals(Sites.CASTLE)) {
				piece.prune(level);
			}
			List<String> bad = new ArrayList<>();
			List<BlockPos> floating = Walk.floating(level, site.built);
			// тропа кольца подходит к самым местам и ложится поверх их насыпи
			List<String> lost = site.lost().stream().filter(one -> !Sites.NOOKS.contains(kind) || !one.matches(".*(dirt|grass_block|air|stone).* -> .*(dirt|gravel|waymark|spruce_fence|spruce_slab|stone|grass_block|_ore).*")).toList();
			Set<BlockPos> walked = site.walk();
			if (!floating.isEmpty()) {
				bad.add("висит " + floating.size() + " " + floating.stream().limit(5).map(pos -> pos.subtract(piece.origin).toShortString()).toList());
			}
			if (!lost.isEmpty()) {
				bad.add("другие блоки " + lost.size() + " " + lost.stream().limit(12).toList());
			}
			if (walked.isEmpty()) {
				bad.add("негде начать путь");
			}
			for (String mark : kind.equals(Sites.TOWERS) ? List.of("terminal", "generator") : kind.equals(Sites.CASTLE) ? List.of("tomb", "bell")
					: kind.equals(Sites.HIS) || kind.equals(Sites.PERCH) ? List.of("chest", "zip", "hatch") : List.of("chest")) {
				if (!Walk.reach(walked, site.mark(mark))) {
					bad.add("не дойти до " + mark);
				}
			}
			if (piece.mark("zip") != null) {
				bad.addAll(ParkChecks.rope(level, piece, "спуск"));
			}
			String name = "world_" + kind + "_" + index++;
			site.dump(Sites.NOOKS.contains(kind) ? name + "_" + piece.origin.getX() + "_" + piece.origin.getZ() : name, kind.equals(Sites.TOWERS) ? 34 : 14);
			say((bad.isEmpty() ? "ок " : "БРАК ") + kind + " вид " + piece.variant + " настил " + piece.size + " у " + piece.origin.toShortString()
					+ ", биом " + level.getBiome(piece.origin).unwrapKey().map(key -> key.location().toString()).orElse("?") + (bad.isEmpty() ? "" : ": " + String.join("; ", bad)));
			if (kind.equals(Sites.TOWERS)) {
				say("лес вокруг вышки: кроны над " + canopy(level, piece.origin, 8, 16) + "% у опор, " + canopy(level, piece.origin, 16, 48) + "% дальше");
			}
		}
		trail(level, pieces.stream().filter(TrailPiece.class::isInstance).map(TrailPiece.class::cast).toList());
		say(set + ": от спавна " + Math.round(near) + ", " + (System.nanoTime() - begin) / 1000000 + " мс");
	}

	/** Доля столбцов в кольце, над которыми есть крона или ствол */
	private static int canopy(ServerLevel level, BlockPos middle, int from, int to) {
		int all = 0, treed = 0;
		for (int x = -to; x <= to; x += 2) {
			for (int z = -to; z <= to; z += 2) {
				double far = Math.hypot(x, z);
				if (far < from || far > to) {
					continue;
				}
				int px = middle.getX() + x, pz = middle.getZ() + z;
				level.getChunk(px >> 4, pz >> 4);
				int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, px, pz);
				all++;
				for (int y = top - 1; y > top - 4; y--) {
					var state = level.getBlockState(new BlockPos(px, y, pz));
					if (state.is(net.minecraft.tags.BlockTags.LEAVES) || state.is(net.minecraft.tags.BlockTags.LOGS)) {
						treed++;
						break;
					}
				}
			}
		}
		return all == 0 ? 0 : 100 * treed / all;
	}

	/** Тропа: столбики стоят, от каждого видно следующий, щиты на концах */
	private static void trail(ServerLevel level, List<TrailPiece> trail) {
		if (trail.isEmpty()) {
			return;
		}
		int posts = 0, wanted = 0, charts = 0, blind = 0, trodden = 0;
		double widest = 0;
		BlockPos last = null;
		for (TrailPiece piece : trail) {
			BoundingBox box = piece.getBoundingBox();
			for (int x = box.minX() - 16 >> 4; x <= box.maxX() + 16 >> 4; x++) {
				for (int z = box.minZ() - 16 >> 4; z <= box.maxZ() + 16 >> 4; z++) {
					level.getChunk(x, z);
				}
			}
			BlockPos post = null;
			for (BlockPos at : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
				var state = level.getBlockState(at);
				charts += state.is(StoryInit.CHART) && piece.board() ? 1 : 0;
				trodden += state.is(net.minecraft.world.level.block.Blocks.DIRT_PATH) ? 1 : 0;
				if (state.is(StoryInit.WAYMARK) && at.closerThan(piece.end().atY(at.getY()), 3)) {
					post = at.immutable();
				}
			}
			if (!piece.post()) {
				continue;
			}
			wanted++;
			if (piece.board()) {
				last = null;     // отсюда начинается следующий отрезок кольца
			}
			if (post == null) {
				say("нет столбика у " + piece.end().toShortString());
				last = null;
				continue;
			}
			posts++;
			if (last != null && last.closerThan(post, 40)) {
				widest = Math.max(widest, Math.sqrt(last.distSqr(post)));
				// с тропы, на первых шагах от прошлого столбика: виден ли следующий хоть откуда-то
				var to = post.getCenter().add(0, .55, 0);
				var way = to.subtract(last.getCenter()).multiply(1, 0, 1).normalize();
				boolean seen = false;
				for (int step = 0; step < 7 && !seen; step++) {
					var spot = last.getCenter().add(way.scale(step)).add(way.z * (step % 2 * 2), 0, -way.x * (step % 2 * 2));
					var from = new net.minecraft.world.phys.Vec3(spot.x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(spot.x), (int) Math.floor(spot.z)) + 1.62, spot.z);
					var hit = level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
					seen = hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getBlockPos().closerThan(post, 1.5);
				}
				blind += seen ? 0 : 1;
			}
			last = post;
		}
		say((posts == wanted && charts > 0 ? "ок " : "БРАК ") + "тропа: столбиков " + posts + " из " + wanted + ", щитов " + charts + ", дальше всего " + Math.round(widest) + ", не видно следующий " + blind + ", утоптано " + trodden);
	}
}
