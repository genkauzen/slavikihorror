package ru.slaviki.tests;

import java.lang.reflect.Field;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import ru.slaviki.horror.story.Errand;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.trail.WaymarkBlock;
import ru.slaviki.horror.story.yule.Yule;

/** Поломки: перезапуск и повторная награда */
public class BreakTests implements FabricGameTest {
	/** Искрящий столбик без обрыва (так бывает после рассветной починки выгруженного участка) не должен закрывать дело «линия» */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_break_line")
	public void staleSparkDoesNotPayForLine(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rel = new BlockPos(1, 2, 1);
		test.setBlock(rel.below(), Blocks.STONE);
		test.setBlock(rel, StoryInit.WAYMARK.defaultBlockState().setValue(WaymarkBlock.CUT, true));
		BlockPos pos = test.absolutePos(rel);
		@SuppressWarnings("removal") ServerPlayer player = test.makeMockServerPlayerInLevel();
		Story story = Story.of(level);
		story.set(Errand.LINE, Story.day(level));
		boolean done;
		try {
			BlockState state = level.getBlockState(pos);
			state.useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
			done = story.errandDone();
		} finally {
			story.set(Errand.BREAD, Story.day(level));
			level.getServer().getPlayerList().remove(player);
		}
		test.assertTrue(!done, "обрыва ни на одной вышке нет, а поручение «линия» зачтено и оплачено");
		test.succeed();
	}

	/** Перезапуск мира, пока свёртки разнесены не по всем домам: уже обойдённые дома должны помниться */
	@SuppressWarnings("unchecked")
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_break_gifts")
	public void deliveredHousesSurviveRestart(GameTestHelper test) throws Exception {
		var registries = test.getLevel().registryAccess();
		Yule before = Yule.copy(Yule.of(test.getLevel().getServer()), registries);
		Field doors = Yule.class.getDeclaredField("doors");
		doors.setAccessible(true);
		BlockPos house = new BlockPos(100, 64, 100);
		((Set<BlockPos>) doors.get(before)).add(house);
		Yule after = Yule.copy(before, registries);
		test.assertTrue(((Set<BlockPos>) doors.get(after)).contains(house), "после перезагрузки дом забыт: той же ночью ему принесут второй свёрток");
		test.succeed();
	}
}
