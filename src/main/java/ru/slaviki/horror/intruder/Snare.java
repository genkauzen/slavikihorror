package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.torch.Torches;

/** Чем кончается дорога за двойником */
enum Snare {
	/** Обернулся, и лицо поехало */
	FACE,
	/** Стоит лицом в стену и не отзывается */
	WALL,
	/** Гаснет весь огонь рядом, и он уже за спиной */
	DARK,
	/** Свернул за угол и пропал, а голос зовёт из глубины */
	GONE;

	/** Внизу, в тесноте, чаще темнота и стена: там им самое место */
	static Snare pick(RandomSource random, Snare last, boolean deep) {
		Snare next = last;
		while (next == last) {
			int roll = random.nextInt(100);
			next = deep ? roll < 15 ? FACE : roll < 45 ? WALL : roll < 80 ? DARK : GONE : roll < 35 ? FACE : roll < 55 ? WALL : roll < 70 ? DARK : GONE;
		}
		return next;
	}

	/** Гасит факелы, свечи и костры. Фонарики и лампы вышек не трогает: они от батарей и от сети. Зажечь обратно можно рукой */
	static int douse(ServerLevel level, BlockPos at, int radius) {
		int out = 0;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-radius, -3, -radius), at.offset(radius, 4, radius))) {
			if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (Torches.snuff(level, pos.immutable())) {
				out++;
			} else if (state.getBlock() instanceof AbstractCandleBlock && state.getValue(AbstractCandleBlock.LIT)) {
				AbstractCandleBlock.extinguish(null, state, level, pos.immutable());
				out++;
			} else if (CampfireBlock.isLitCampfire(state)) {
				CampfireBlock.dowse(null, level, pos.immutable(), state);
				level.setBlock(pos.immutable(), state.setValue(CampfireBlock.LIT, false), 3);
				out++;
			}
		}
		return out;
	}
}
