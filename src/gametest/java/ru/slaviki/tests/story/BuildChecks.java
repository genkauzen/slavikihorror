package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntBinaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.build.Constellation;
import ru.slaviki.horror.story.build.PlacePiece;

public final class BuildChecks {
	/** Пробные участки далеко от площадок других тестов */
	private static final int FAR = 6000;

	private BuildChecks() {
	}

	private static BlockPos plot(int x, int z) {
		return new BlockPos(FAR + x * 96, 80, FAR + z * 96);
	}

	static List<String> check(Site site, String name, String... marks) {
		List<String> bad = new ArrayList<>();
		site.dump(name, 4);
		List<BlockPos> floating = Walk.floating(site.level, site.built);
		if (!floating.isEmpty()) {
			bad.add(name + ": висит в воздухе " + floating.size() + ": " + floating.stream().limit(12).map(pos -> pos.subtract(site.piece.origin).toShortString() + " " + site.level.getBlockState(pos).getBlock().getDescriptionId()).toList());
		}
		List<String> lost = site.lost();
		if (!lost.isEmpty()) {
			bad.add(name + ": не устояло " + lost.size() + ": " + lost.stream().limit(8).toList());
		}
		Set<BlockPos> walked = site.walk();
		if (walked.isEmpty()) {
			bad.add(name + ": негде начать путь, " + site.mark("start").subtract(site.piece.origin).toShortString());
		}
		for (String mark : marks) {
			if (!Walk.reach(walked, site.mark(mark))) {
				bad.add(name + ": не дойти до " + mark + " " + site.mark(mark).subtract(site.piece.origin).toShortString());
			}
		}
		for (long at : site.piece.plan().chests.keySet()) {
			BlockPos pos = BlockPos.of(at).offset(site.piece.origin);
			if (!Walk.reach(walked, pos)) {
				bad.add(name + ": не дойти до сундука " + BlockPos.of(at).toShortString());
			}
			if (!(site.level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity box) || box.getLootTable() == null) {
				bad.add(name + ": сундук без добычи " + BlockPos.of(at).toShortString());
			} else {
				box.unpackLootTable(null);
				if (((Container) box).isEmpty()) {
					bad.add(name + ": сундук пуст " + BlockPos.of(at).toShortString());
				}
			}
		}
		return bad;
	}

	/** Вышка на ровном участке для проверок поведения */
	public static PlacePiece tower(ServerLevel level, int kind, int deck) {
		return new Site(level, Sites.TOWERS, kind, deck, plot(12 + kind, 0), Rotation.NONE, 40 + kind, 20, (x, z) -> 0).piece;
	}

	/** Неровная земля и снег: такая она в настоящем мире */
	public static PlacePiece tower(ServerLevel level, int slope, boolean snow) {
		PlacePiece piece = new Site(level, Sites.TOWERS, 0, 24, plot(16 + slope, snow ? 1 : 0), Rotation.values()[slope % 4], 60 + slope, 26, (x, z) -> switch (slope) {
			case 0 -> Math.floorDiv(x, 4);
			case 1 -> Math.floorDiv(-z, 3);
			case 2 -> (int) Math.round(Math.sin(x * .35) * 2 + Math.cos(z * .3) * 2);
			default -> Math.floorDiv(x + z, 5);
		}).piece;
		if (snow) {
			for (BlockPos pos : BlockPos.betweenClosed(piece.origin.offset(-20, 0, -20), piece.origin.offset(20, 0, 20))) {
				BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos);
				var layer = net.minecraft.world.level.block.Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 1 + Math.floorMod(pos.getX() * 7 + pos.getZ() * 3, 3));
				if (top.getY() < piece.origin.getY() + 8 && level.getBlockState(top).isAir() && layer.canSurvive(level, top)) {
					level.setBlock(top.immutable(), layer, 2);
				}
			}
		}
		return piece;
	}

	static void end(GameTestHelper test, List<String> bad) {
		bad.forEach(System.out::println);
		test.assertTrue(bad.isEmpty(), String.join("; ", bad));
		test.succeed();
	}

	public static void lookouts(GameTestHelper test) {
		List<String> bad = new ArrayList<>();
		ServerLevel level = test.getLevel();
		for (int kind = 0; kind < 3; kind++) {     // вид один, разные зёрна
			int[] decks = {24, 22, 27, 25, 23, 26};
			for (int i = 0; i < decks.length; i++) {
				int tilt = i;
				Site site = new Site(level, Sites.TOWERS, kind, decks[i], plot(kind, i), Rotation.values()[i == 5 ? 0 : i % 4], 11 + kind * 7 + i, 26,
						(x, z) -> switch (tilt) {
							case 0 -> 0;
							case 1 -> Math.floorDiv(x, 4);
							case 2 -> Math.floorDiv(-z, 3);
							case 3 -> (int) Math.round(Math.sin(x * .35) * 2 + Math.cos(z * .3) * 2);
							case 4 -> Math.floorDiv(x + z, 5);
							default -> x < -7 ? -13 : 0;      // обрыв у самого входа: поворот здесь NONE
						});
				bad.addAll(check(site, "tower_" + kind + "_" + i, "hatch", "terminal", "radio", "bed", "wardrobe", "generator", "deck"));
				bad.addAll(Gallery.check(site, "tower_" + kind + "_" + i));
			}
		}
		end(test, bad);
	}

	public static void places(GameTestHelper test) {
		List<String> bad = new ArrayList<>();
		String[] kinds = {Sites.CAMP, Sites.CRYPT, Sites.HUT, Sites.WELL, Sites.VILLAGE};
		for (int k = 0; k < kinds.length; k++) {
			for (int i = 0; i < 3; i++) {
				int tilt = i;
				boolean village = kinds[k].equals(Sites.VILLAGE);
				Site site = new Site(test.getLevel(), kinds[k], 0, 0, village ? plot(10, i) : plot(4 + k, i), Rotation.values()[i], 5 + i, village ? 32 : 26,
						(x, z) -> tilt == 0 ? 0 : tilt == 1 ? Math.floorDiv(x, 5) : Math.floorDiv(-x - z, 7));
				bad.addAll(check(site, kinds[k] + "_" + i, "chest"));
			}
		}
		end(test, bad);
	}

	public static void castle(GameTestHelper test) {
		List<String> bad = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			int tilt = i;
			Site site = new Site(test.getLevel(), Sites.CASTLE, 0, 0, plot(9, i), Rotation.values()[i * 2 % 4], 3 + i, 46,
					(x, z) -> tilt == 0 ? 0 : tilt == 1 ? Math.floorDiv(z, 6) : Math.floorDiv(-z, 6));
			bad.addAll(check(site, "castle_" + i, "tomb", "bell", "bed", "wardrobe"));
		}
		end(test, bad);
	}

	public static void constellations(GameTestHelper test) {
		int[] counts = new int[4];
		RandomSource random = RandomSource.create(77);
		for (int i = 0; i < 600; i++) {
			double a = random.nextDouble() * 9;
			double tall = random.nextDouble() * 14;
			IntBinaryOperator hills = (x, z) -> 80 + (int) Math.round(Math.sin(x * .021 + a) * tall + Math.cos(z * .017 - a) * tall);
			List<Constellation.Stand> group = Constellation.find(hills, 62, 0, 0, random);
			counts[group.size()]++;
			for (int one = 0; one < group.size(); one++) {
				Constellation.Stand stand = group.get(one);
				test.assertTrue(stand.deck() >= Constellation.LOW && stand.deck() <= Constellation.HIGH, "настил на высоте " + stand.deck());
				test.assertTrue(Math.abs(stand.pos().getX()) < 120 && Math.abs(stand.pos().getZ()) < 120, "вышка вне досягаемости: " + stand.pos());
				for (int two = one + 1; two < group.size(); two++) {
					BlockPos to = group.get(two).pos();
					double far = Math.hypot(stand.pos().getX() - to.getX(), stand.pos().getZ() - to.getZ());
					test.assertTrue(far >= Constellation.NEAR && far <= Constellation.FAR, "между вышками " + far);
					test.assertTrue(Constellation.sees(hills, stand, group.get(two)), "вышки не видят друг друга");
				}
			}
		}
		System.out.println("группы: " + counts[1] + " / " + counts[2] + " / " + counts[3]);
		test.assertTrue(counts[1] < 260 && counts[2] > 200 && counts[3] > 100, "доли групп: " + counts[1] + "/" + counts[2] + "/" + counts[3]);
		test.succeed();
	}
}
