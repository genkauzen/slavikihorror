package ru.slaviki.horror.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Блок с тонкими стенками по краям клетки: внутри стоят, но выйти можно не через любую сторону. Так устроены вагоны и
 * другие сооружения, где модель рисует якорь, а столкновения держат невидимые блоки.
 */
public interface Thin {
	/** Середина клетки свободна для тела */
	boolean hollow(BlockState state);

	/** На нём стоят, хотя верхняя грань и не вровень с блоком */
	boolean floor(BlockState state);

	/** Стенка или закрытая дверь на этой стороне */
	boolean wall(BlockState state, Direction side);

	/** Стенку на этой стороне можно открыть: это дверь */
	boolean door(BlockState state, Direction side);

	/** Открыть дверь, которой принадлежит блок */
	void open(ServerLevel level, BlockPos pos, Entity who);

	/** Мешает ли стенка телу в два блока перейти из клетки feet на сторону side. doors - закрытые двери он откроет сам */
	static boolean blocks(BlockGetter level, BlockPos feet, Direction side, boolean doors) {
		for (int up = 0; up < 2; up++) {
			BlockPos from = feet.above(up);
			if (shut(level.getBlockState(from), side, doors) || shut(level.getBlockState(from.relative(side)), side.getOpposite(), doors)) {
				return true;
			}
		}
		return false;
	}

	/** Мешают ли стенки шагу между соседними клетками, в том числе наискосок */
	static boolean blocks(BlockGetter level, BlockPos from, int dx, int dz, boolean doors) {
		Direction along = dx == 0 ? null : dx > 0 ? Direction.EAST : Direction.WEST, across = dz == 0 ? null : dz > 0 ? Direction.SOUTH : Direction.NORTH;
		if (along == null || across == null) {
			return along == null && across == null ? false : blocks(level, from, along == null ? across : along, doors);
		}
		return blocks(level, from, along, doors) || blocks(level, from, across, doors)
				|| blocks(level, from.relative(along), across, doors) || blocks(level, from.relative(across), along, doors);
	}

	static boolean shut(BlockState state, Direction side, boolean doors) {
		return state.getBlock() instanceof Thin thin && thin.wall(state, side) && !(doors && thin.door(state, side));
	}

	/** Открыть двери между двумя соседними клетками. true - было что открывать */
	static boolean pass(ServerLevel level, BlockPos feet, Direction side, Entity who) {
		boolean opened = false;
		for (int up = 0; up < 2; up++) {
			BlockPos from = feet.above(up), to = from.relative(side);
			BlockState here = level.getBlockState(from), there = level.getBlockState(to);
			if (here.getBlock() instanceof Thin thin && thin.door(here, side)) {
				thin.open(level, from, who);
				opened = true;
			}
			if (there.getBlock() instanceof Thin thin && thin.door(there, side.getOpposite())) {
				thin.open(level, to, who);
				opened = true;
			}
		}
		return opened;
	}
}
