package ru.slaviki.horror.two;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import ru.slaviki.horror.two.side.TwoSides;

/** Побочные: каждое проходится до конца, переживает перезапуск посреди шага и не падает от рук */
@SuppressWarnings("removal")
public class SideTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_two_side")
	public void everySideRunsToTheEnd(GameTestHelper test) {
		TwoSides.init();
		ServerLevel level = test.getLevel();
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Chapter before = Chapter.of(level.getServer()), chapter = new Chapter();
		level.getDataStorage().set(TwoInit.ID, chapter);
		try {
			for (Mission mission : TwoSides.all()) {
				test.assertTrue(Missions.get(mission.id) == mission, "Не записано в Missions: " + mission.id);
				Run run = chapter.start(level, mission);
				for (int i = 0; i < mission.steps.size(); i++) {
					String step = mission.steps.get(i);
					test.assertTrue(run.step().equals(step), mission.id + ": ждали " + step + ", а идёт " + run.step());
					Scene s = new Scene(level, chapter, run);
					mission.enter(s, step);
					mission.tick(s, step);
					mission.count(s, step);
					mission.target(s, step, player);
					for (var spot : mission.spots(s, step).entrySet()) {
						player.moveTo(spot.getValue().getBottomCenter());
						mission.use(new Scene(level, chapter, run), step, player, spot.getKey(), spot.getValue());
						if (!run.step().equals(step) || chapter.closed(mission.id)) {
							break;
						}
					}
					Chapter copy = Chapter.load(chapter.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
					test.assertTrue(copy.status().equals(chapter.status()), mission.id + ": после перезапуска другое: " + copy.status());
					if (chapter.closed(mission.id)) {
						break;
					}
					if (run.step().equals(step)) {
						chapter.move(new Scene(level, chapter, run), run.step + 1);
					}
				}
				test.assertTrue(chapter.closed(mission.id), mission.id + " не закрылось: " + chapter.status());
			}
		} finally {
			level.getDataStorage().set(TwoInit.ID, before);
			level.getServer().getPlayerList().remove(player);
		}
		test.succeed();
	}
}
