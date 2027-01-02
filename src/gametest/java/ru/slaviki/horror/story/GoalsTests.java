package ru.slaviki.horror.story;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.story.cases.Cases;

/** Одно главное и одно рядом */
public class GoalsTests implements FabricGameTest {
	/** Своя история, чтобы не трогать общую: поручение дня и две вылазки */
	private static Story story(GameTestHelper test, Errand errand, boolean errandDone, CompoundTag far, CompoundTag near) {
		CompoundTag tag = new CompoundTag();
		tag.putString("Errand", errand.name());
		tag.putLong("ErrandDay", 1);
		tag.putInt("ErrandCount", errandDone ? errand.goal : 0);
		Story story = Story.load(tag, test.getLevel().registryAccess());
		CompoundTag board = new CompoundTag();
		if (far != null) {
			board.put("Far", far);
		}
		if (near != null) {
			board.put("Near", near);
		}
		story.board().load(board);
		return story;
	}

	private static CompoundTag slot(Outing outing, BlockPos at, boolean came) {
		CompoundTag tag = new CompoundTag();
		tag.putString("Id", outing.name());
		tag.putLong("At", at.asLong());
		tag.putInt("Goal", outing.goal);
		tag.putBoolean("Came", came);
		return tag;
	}

	private static String side(GameTestHelper test, Story story, ServerPlayer player) {
		CompoundTag side = Goals.side(test.getLevel(), story, player);
		return side == null ? "" : side.getString("Id");
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_priority")
	public void caseBeforeDutyAndBoard(GameTestHelper test) {
		var level = test.getLevel();
		Cases old = Cases.of(level.getServer());
		try {
			Cases cases = new Cases();
			level.getDataStorage().set("slaviki_cases", cases);
			cases.clue(level, BlockPos.ZERO);
			Story story = story(test, Errand.FIRES, false, slot(Outing.WELL_LIGHT, BlockPos.ZERO, true), null);
			CompoundTag side = Goals.side(level, story, null);
			test.assertTrue(side != null && "case".equals(side.getString("Kind")) && "skier".equals(side.getString("Id")), "Дело смены потерялось");
		} finally {
			level.getDataStorage().set("slaviki_cases", old);
		}
		test.succeed();
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void sideFollowsOrder(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		BlockPos here = player.blockPosition();
		CompoundTag far = slot(Outing.WELL_LIGHT, here.offset(300, 0, 0), false), near = slot(Outing.TWO_HALVES, here.offset(50, 0, 0), false);
		check(test, side(test, story(test, Errand.SKIER, false, far, near), player), "skier", "сначала дело дня");
		check(test, side(test, story(test, Errand.SKIER, true, far, near), player), "two_halves", "потом ближайшая вылазка");
		check(test, side(test, story(test, Errand.COAL, false, far, near), player), "two_halves", "вылазка важнее хлопот");
		CompoundTag came = slot(Outing.WELL_LIGHT, here.offset(300, 0, 0), true);
		check(test, side(test, story(test, Errand.COAL, false, came, near), player), "well_light", "начатая важнее ближней");
		check(test, side(test, story(test, Errand.COAL, false, null, null), player), "", "хлопоты не показываем");
		test.assertTrue(Goals.side(test.getLevel(), story(test, Errand.COAL, true, null, null), player) == null, "всё сделано, а дело осталось");
		test.getLevel().getServer().getPlayerList().remove(player);
		test.succeed();
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void sideDoesNotJump(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		BlockPos here = player.blockPosition();
		Story story = story(test, Errand.COAL, true, slot(Outing.WELL_LIGHT, here.offset(100, 0, 0), false), slot(Outing.TWO_HALVES, here.offset(-110, 0, 0), false));
		check(test, side(test, story, player), "well_light", "ближе колодец");
		player.setPos(player.getX() - 40, player.getY(), player.getZ());
		check(test, side(test, story, player), "well_light", "показанное дело прыгнуло из-за пары шагов");
		story.board().load(new CompoundTag());
		test.assertTrue(Goals.side(test.getLevel(), story, player) == null, "вылазок нет, а дело есть");
		test.getLevel().getServer().getPlayerList().remove(player);
		test.succeed();
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE)
	public void goalSentOnJoinAndOnChange(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		Story story = story(test, Errand.SKIER, false, null, null);
		CompoundTag first = Goals.fresh(test.getLevel(), story, player);
		test.assertTrue(first != null && first.contains("Main") && first.getCompound("Side").getString("Id").equals("skier"), "при входе цель не ушла: " + first);
		test.assertTrue(Goals.fresh(test.getLevel(), story, player) == null, "без перемен послано второй раз");
		story.set(Errand.FIRES, 2);
		CompoundTag next = Goals.fresh(test.getLevel(), story, player);
		test.assertTrue(next != null && next.getCompound("Side").getString("Id").equals("fires"), "смена дела не ушла: " + next);
		test.getLevel().getServer().getPlayerList().remove(player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyGoalHasTitleAndStepInThreeLanguages(GameTestHelper test) {
		List<String> keys = new ArrayList<>();
		for (Errand errand : Errand.values()) {
			keys.add("errand.slaviki_story." + errand.id());
		}
		for (Outing outing : Outing.values()) {
			keys.add("outing.slaviki_story." + outing.id());
		}
		for (String id : new String[]{"skier", "relay", "weather", "power", "line", "supper", "grave", "book", "night", "visit"}) {
			keys.add("case.slaviki_story." + id);
		}
		// у Lead нет enum: все имена, что он отдаёт
		for (String lead : new String[]{"last_hold", "after_line", "after_echo", "after_wait", "after_post", "after_book", "after_end", "last_wait", "start_tower", "start_power", "start_note", "start_map",
				"net_line", "net_known", "net_find", "net_camp", "net_answer", "stuck_sector", "thing_ledger", "thing_soil", "thing_bell", "stuck_castle", "thing_rules", "last_lost", "last_voice", "last_lay"}) {
			keys.add("lead.slaviki_story." + lead);
		}
		for (String lang : new String[]{"ru_ru", "en_us", "de_de"}) {
			var stream = GoalsTests.class.getResourceAsStream("/assets/slaviki_story/lang/" + lang + ".json");
			test.assertTrue(stream != null, "нет файла " + lang);
			JsonObject words = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
			for (String key : keys) {
				test.assertTrue(words.has(key) && words.has(key + ".step"), lang + ": нет " + key + " или .step");
			}
		}
		test.succeed();
	}

	private static void check(GameTestHelper test, String got, String want, String what) {
		test.assertTrue(got.equals(want), what + ": " + got);
	}
}
