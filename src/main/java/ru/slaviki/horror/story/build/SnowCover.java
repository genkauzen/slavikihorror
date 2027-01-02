package ru.slaviki.horror.story.build;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Первый снег: на полянах сплошной, с наносами, под елями пятнами, на кронах и крышах шапки. Ложится один раз, когда мир создаётся,
 * дальше его прибавляет погода. На нём видно следы, поэтому он нужен и в чаще.
 */
public final class SnowCover extends Feature<NoneFeatureConfiguration> {
	public SnowCover() {
		super(NoneFeatureConfiguration.CODEC);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		WorldGenLevel level = context.level();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int x0 = context.origin().getX() & ~15, z0 = context.origin().getZ() & ~15;
		for (int x = x0; x < x0 + 16; x++) {
			for (int z = z0; z < z0 + 16; z++) {
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				double drift = drift(x, z);
				int road = top > ground ? -1 : ru.slaviki.horror.park.Earthworks.snow(x, z);
				if (road >= 0) {
					if (road > 0) {
						lay(level, at.set(x, top, z), road);
					}
					continue;
				}
				lay(level, at.set(x, top, z), top > ground ? 1 : 1 + (int) Math.max(0, drift * 2.6));
				// под кроной снег лежит не везде, пятнами
				if (top > ground && drift > -.25) {
					lay(level, at.set(x, ground, z), 1);
				}
			}
		}
		return true;
	}

	/** Плавные наносы, -1..1. Зависит только от места, поэтому на стыках кусков мира швов нет */
	static double drift(int x, int z) {
		return .5 * Math.sin(x * .19 + 1.7 * Math.sin(z * .083)) + .5 * Math.sin(z * .23 + 1.3 * Math.sin(x * .071 + 2));
	}

	private static void lay(WorldGenLevel level, BlockPos at, int layers) {
		BlockState snow = Blocks.SNOW.defaultBlockState();
		BlockState here = level.getBlockState(at);
		// зимой трава под снегом, наружу торчат редкие кустики
		if ((here.is(Blocks.SHORT_GRASS) || here.is(Blocks.FERN)) && ru.slaviki.horror.park.Atlas.on() && ru.slaviki.horror.park.Land.weight(at.getX(), at.getZ()) > .5 && ru.slaviki.horror.park.Land.noise(at.getX(), at.getZ(), 9, 61) < .45) {
			here = Blocks.AIR.defaultBlockState();
		}
		if (!here.isAir() && !here.is(Blocks.SNOW) || !snow.canSurvive(level, at)) {
			return;
		}
		level.setBlock(at, snow.setValue(SnowLayerBlock.LAYERS, Math.min(7, layers)), 2);
		BlockPos under = at.below();
		BlockState soil = level.getBlockState(under);
		if (soil.hasProperty(SnowyDirtBlock.SNOWY)) {
			level.setBlock(under, soil.setValue(SnowyDirtBlock.SNOWY, true), 2);
		}
	}
}
