package ru.slaviki.horror.story.cases;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.Towers;

public class CasesTests implements FabricGameTest {
	private static Cases reload(ServerLevel level, Cases cases) {
		return Cases.load(cases.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void oldWorldAndOneClue(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Cases cases = Cases.load(new CompoundTag(), level.registryAccess());
		test.assertTrue(cases.goal(level, null) == null && !cases.spare() && cases.count() == 0, "В старом мире уже есть награда");
		cases.clue(level, BlockPos.ZERO);
		cases.clue(level, BlockPos.ZERO.above());
		cases = reload(level, cases);
		test.assertTrue("skier".equals(cases.goal(level, null).getString("Id")), "Вторая зацепка вытеснила первую");
		test.succeed();
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_signals")
	public void relaySurvivesReloadAndMistake(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long before = level.getDayTime();
		ServerPlayer reader = test.makeMockServerPlayerInLevel();
		ServerPlayer writer = test.makeMockServerPlayerInLevel();
		try {
			reader.setGameMode(GameType.SURVIVAL);
			writer.setGameMode(GameType.SURVIVAL);
			level.setDayTime(1000);
			Cases cases = new Cases();
			cases.note(reader, 8);
			test.assertTrue(cases.goal(level, reader) == null, "Климов пришёл первым");
			cases.note(reader, 27);
			cases.note(writer, 29);
			test.assertTrue(!cases.enter(writer, "11 22 33"), "Ввели числа до мачты");
			cases.relay(reader);
			String numbers = cases.save(new CompoundTag(), level.registryAccess()).getString("Readings");
			Cases solo = reload(level, cases);
			test.assertTrue(solo.enter(reader, numbers) && "night".equals(solo.goal(level, reader).getString("Id")), "Не приняли верную сводку в одиночку");
			cases = reload(level, cases);
			test.assertTrue(!cases.goal(level, writer).toString().contains(numbers), "Числа попали в цель");
			test.assertTrue(!cases.enter(writer, "Принято") && cases.enter(writer, "0 0 0") && !cases.enter(reader, numbers), "Ответ должен быть один");
			cases = reload(level, cases);
			cases.tick(level);
			test.assertTrue("visit".equals(cases.goal(level, reader).getString("Id")) && !cases.has(Gift.FORECAST), "Ошибка не дождалась ночи");
			level.setDayTime(14000);
			cases.tick(level);
			test.assertTrue(cases.goal(level, reader) == null && cases.has(Gift.FORECAST), "Ошибка лишила смену прогноза");
		} finally {
			level.setDayTime(before);
			level.getServer().getPlayerList().remove(reader);
			level.getServer().getPlayerList().remove(writer);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void klimovLastAndMercyOnce(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		CompoundTag tag = new CompoundTag();
		for (Case done : Case.values()) {
			if (done != Case.KLIMOV) {
				tag.putBoolean(done.name(), true);
			}
		}
		Cases cases = Cases.load(tag, level.registryAccess());
		cases.clue(level, BlockPos.ZERO);
		test.assertTrue("grave".equals(cases.goal(level, null).getString("Id")) && !cases.spare(), "После четверых нужна могила");
		tag.putBoolean("KLIMOV", true);
		cases = Cases.load(tag, level.registryAccess());
		cases.clue(level, BlockPos.ZERO);
		test.assertTrue(cases.goal(level, null) == null && cases.count() == 5, "Закрытое дело началось снова");
		test.assertTrue(cases.spare() && !reload(level, cases).spare() && cases.has(Gift.MERCY), "Климов спас дважды или пропал из журнала");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_rewards")
	public void crewAndReserveAfterReload(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Cases before = Cases.of(level.getServer());
		Story story = Story.of(level);
		try {
			CompoundTag tag = new CompoundTag();
			for (Case done : Case.values()) {
				tag.putBoolean(done.name(), true);
			}
			level.getDataStorage().set("slaviki_cases", Cases.load(tag, level.registryAccess()));
			level.getDataStorage().set("slaviki_story", new Story());
			Story current = Story.of(level);
			test.assertTrue(current.shift().helpers() == 5, "В финале ждём всех пятерых");
			CompoundTag journal = current.view(level);
			for (Case done : Case.values()) {
				test.assertTrue(journal.getBoolean("Returned" + done.who), "Нет отметки о возвращении " + done);
			}

			CompoundTag tower = new CompoundTag();
			tower.putLong("Generator", BlockPos.ZERO.asLong());
			tower.putInt("Reserve", 2 * Towers.RESERVE);
			ListTag all = new ListTag();
			all.add(tower);
			CompoundTag data = new CompoundTag();
			data.put("Towers", all);
			Towers towers = Towers.load(data, level.registryAccess());
			Towers.Tower first = towers.all().iterator().next();
			towers.burn(level, Towers.RESERVE);
			test.assertTrue(first.talks() && first.reserve == Towers.RESERVE, "После загрузки пропала вторая половина резерва");
			towers.burn(level, Towers.RESERVE);
			test.assertTrue(!first.talks(), "Резерв не кончился");
		} finally {
			level.getDataStorage().set("slaviki_cases", before);
			level.getDataStorage().set("slaviki_story", story);
		}
		test.succeed();
	}
}
