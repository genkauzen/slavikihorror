package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.build.Nooks;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.horror.story.build.Spots;
import ru.slaviki.horror.story.zip.Rope;
import ru.slaviki.horror.story.zip.ZipPost;

/** Кольцевой маршрут и его вышка: стоят на неровной земле, спуск натянут, старые места не сдвинулись */
public final class ParkChecks {
	private static final int FAR = 14000;
	/** Мир друзей: зерно из его level.dat */
	private static final long OLD = -6406519336707966299L;

	private ParkChecks() {
	}

	private static BlockPos plot(int x, int z) {
		return new BlockPos(FAR + x * 176, 80, FAR + z * 176);
	}

	private static Site.Slope slope(int kind) {
		return switch (kind) {
			case 0 -> (x, z) -> 0;
			case 1 -> (x, z) -> Math.floorDiv(x, 9);
			default -> (x, z) -> (int) Math.round(Math.sin(x * .16) * 1.4 + Math.cos(z * .13) * 1.4);
		};
	}

	public static void places(GameTestHelper test) {
		List<String> bad = new ArrayList<>();
		String[] kinds = {Sites.PERCH, Sites.GATE, Sites.PIER, Sites.HALT, Sites.HIS};
		for (int k = 0; k < kinds.length; k++) {
			for (int i = 0; i < 3; i++) {
				boolean lane = kinds[k].equals(Sites.PERCH) || kinds[k].equals(Sites.HIS);
				Site site = new Site(test.getLevel(), kinds[k], 0, 24, plot(k, i), Rotation.values()[(i + 1) % 4], 21 + k * 3 + i, lane ? 76 : 26, slope(i));
				String name = kinds[k] + "_" + i;
				bad.addAll(BuildChecks.check(site, name, kinds[k].equals(Sites.PERCH) ? new String[]{"chest", "hatch", "deck", "zip"}
						: kinds[k].equals(Sites.HIS) ? new String[]{"chest", "hatch", "deck", "door", "zip", "bed", "wardrobe"} : new String[]{"chest"}));
				if (lane) {
					bad.addAll(rope(site.level, site.piece, name));
				}
			}
		}
		BuildChecks.end(test, bad);
	}

	/** Трос натянут от мостика до нижней опоры и нигде не волочит седока по земле */
	static List<String> rope(ServerLevel level, PlacePiece piece, String name) {
		BlockPos top = piece.mark("zip").above();
		if (piece.mark("landing") == null || !(level.getBlockEntity(top) instanceof ZipPost post) || post.to() == null) {
			return List.of(name + ": спуска нет");
		}
		if (!(level.getBlockEntity(post.to()) instanceof ZipPost)) {
			return List.of(name + ": у спуска нет нижней опоры " + post.to().toShortString());
		}
		Rope rope = Rope.of(top, post.to());
		for (double at = 3; at < rope.length() - 2; at += .5) {
			BlockPos feet = BlockPos.containing(rope.at(at / rope.length()).add(0, -Rope.HANG + .2, 0));
			var state = level.getBlockState(feet);
			if (state.isSuffocating(level, feet)) {
				return List.of(name + ": трос ведёт сквозь " + state + " через " + at);
			}
		}
		return List.of();
	}

	private static ChunkGeneratorStructureState state(ServerLevel level, boolean all) {
		var access = level.registryAccess();
		var generator = (NoiseBasedChunkGenerator) access.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).overworld().orElseThrow().generator();
		RandomState random = RandomState.create(generator.generatorSettings().value(), access.lookupOrThrow(Registries.NOISE), OLD);
		return ChunkGeneratorStructureState.createForNormal(random, OLD, generator.getBiomeSource(),
				access.lookupOrThrow(Registries.STRUCTURE_SET).filterElements(set -> all || !(set.placement() instanceof Nooks)));
	}

	/** Все старые места вокруг спавна: обязательные и с сетки */
	private static Set<String> old(ChunkGeneratorStructureState state, List<ChunkPos> into) {
		Set<String> found = new TreeSet<>();
		for (var set : state.possibleStructureSets()) {
			if (!(set.value().placement() instanceof Spots spots)) {
				continue;
			}
			ChunkPos main = spots.main(state);
			into.add(main);
			found.add(set.getRegisteredName() + " главное " + main);
			for (int x = -270; x <= 270; x += spots.spacing()) {
				for (int z = -270; z <= 270; z += spots.spacing()) {
					ChunkPos one = spots.getPotentialStructureChunk(OLD, x, z);
					if (spots.isStructureChunk(state, one.x, one.z)) {
						into.add(one);
						found.add(set.getRegisteredName() + " " + one);
					}
				}
			}
		}
		return found;
	}

	public static void nothingMoved(GameTestHelper test) {
		List<ChunkPos> places = new ArrayList<>();
		ChunkGeneratorStructureState now = state(test.getLevel(), true);
		List<ChunkPos> fresh = new ArrayList<>();
		BlockPos spawn = now.randomState().sampler().findSpawnPosition();
		int kinds = 0;
		// новые спрашиваем первыми: даже так они не должны повлиять на старые
		for (var set : now.possibleStructureSets()) {
			if (set.value().placement() instanceof Nooks nooks) {
				kinds++;
				for (int x = -270; x <= 270; x += nooks.spacing()) {
					for (int z = -270; z <= 270; z += nooks.spacing()) {
						ChunkPos one = nooks.getPotentialStructureChunk(OLD, x, z);
						if (nooks.isStructureChunk(now, one.x, one.z)) {
							double far = Math.hypot(one.getMiddleBlockX() - spawn.getX(), one.getMiddleBlockZ() - spawn.getZ());
							test.assertTrue(far >= (set.is(net.minecraft.resources.ResourceLocation.parse("slaviki_story:his")) ? 600 : 300), set.getRegisteredName() + " в " + far + " блоках от спавна");
							fresh.add(one);
						}
					}
				}
			}
		}
		Set<String> after = old(now, places), before = old(state(test.getLevel(), false), new ArrayList<>());
		test.assertTrue(kinds == 7 && fresh.size() > 10, "новых наборов " + kinds + ", новых мест " + fresh.size());
		test.assertTrue(before.equals(after) && before.size() > 30, "старые места сдвинулись: было " + before.size() + ", стало " + after.size());
		for (ChunkPos one : fresh) {
			for (ChunkPos place : places) {
				test.assertTrue(one.getChessboardDistance(place) >= 8, "новое место " + one + " наехало на старое " + place);
			}
			for (ChunkPos other : fresh) {
				test.assertTrue(one == other || one.getChessboardDistance(other) >= 11, "новые места друг на друге: " + one + " и " + other);
			}
		}
		System.out.println("старых мест " + before.size() + ", все на своих; новых рядом " + fresh.size() + "; " + after);
		test.succeed();
	}
}
