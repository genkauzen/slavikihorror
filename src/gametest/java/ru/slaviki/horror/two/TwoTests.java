package ru.slaviki.horror.two;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.park.Place;

/** Вторая глава: начало, сохранение посреди шага, уход игрока, двое у одной рукояти, каждое дело до конца */
@SuppressWarnings("removal")
public class TwoTests implements FabricGameTest {
	private static final String BATCH = "slaviki_two";

	private static Chapter reload(ServerLevel level, Chapter chapter) {
		return Chapter.load(chapter.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
	}

	/** Своя глава вместо общей, потом всё на место */
	private static void alone(GameTestHelper test, java.util.function.Consumer<Chapter> what) {
		ServerLevel level = test.getLevel();
		Chapter before = Chapter.of(level.getServer());
		Chapter mine = new Chapter();
		level.getDataStorage().set(TwoInit.ID, mine);
		try {
			what.accept(mine);
		} finally {
			level.getDataStorage().set(TwoInit.ID, before);
			Frosts.cancel(level.getServer());
		}
	}

	private static ServerPlayer player(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void sleepsUntilStarted(GameTestHelper test) {
		alone(test, chapter -> {
			ServerLevel level = test.getLevel();
			chapter.tick(level.getServer());
			test.assertTrue(!chapter.begun() && chapter.goal(level, null) == null, "Глава началась сама");
			chapter.skip(level);
			test.assertTrue(chapter.begun() && "buran.voice".equals(chapter.goal(level, null).getString("Id")), "Первым должен быть «Буран»: " + chapter.status());
		});
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void stepSurvivesReload(GameTestHelper test) {
		alone(test, chapter -> {
			ServerLevel level = test.getLevel();
			chapter.jump(level, "buran", "trail");
			CompoundTag saved = chapter.save(new CompoundTag(), level.registryAccess());
			saved.getCompound("Main").getCompound("Here").putBoolean("plug", true);
			saved.getCompound("Main").getCompound("Data").putBoolean("can", true);
			Chapter again = reload(level, Chapter.load(saved, level.registryAccess()));
			CompoundTag goal = again.goal(level, null);
			test.assertTrue("buran.trail".equals(goal.getString("Id")) && goal.getInt("Have") == 1 && goal.getInt("Goal") == 3, "Шаг или найденная деталь потерялись: " + goal);
			test.assertTrue(again.save(new CompoundTag(), level.registryAccess()).getCompound("Main").getCompound("Data").getBoolean("can"), "Память дела потерялась");
			saved.getCompound("Main").putString("Id", "нет_такого");
			again = Chapter.load(saved, level.registryAccess());
			test.assertTrue(again.begun() && "rest".equals(again.goal(level, null).getString("Id")), "Дело из другой сборки уронило главу");
		});
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void everyCaseRunsToTheEnd(GameTestHelper test) {
		ServerPlayer player = player(test);
		try {
			alone(test, chapter -> {
				ServerLevel level = test.getLevel();
				for (Mission mission : List.copyOf(Missions.all())) {
					if (mission.number == 0) {
						continue;
					}
					chapter.jump(level, mission.id, "");
					for (String step : mission.steps) {
						test.assertTrue((mission.id + "." + step).equals(chapter.goal(level, player).getString("Id")), "Ждали " + mission.id + "." + step + ", а идёт " + chapter.status());
						chapter.tick(level.getServer());
						Chapter copy = reload(level, chapter);
						test.assertTrue(copy.status().equals(chapter.status()), "После перезапуска другое: " + copy.status());
						chapter.skip(level);
					}
					test.assertTrue(chapter.closed(mission.id), mission.id + " не закрылось: " + chapter.status());
				}
				test.assertTrue(chapter.has("car_radio") && chapter.has("kedrovka"), "Нет наград: " + chapter.status());
				test.assertTrue(Chapter.haven(level, new BlockPos(Place.KEDROVKA.x, 80, Place.KEDROVKA.z)) && !Chapter.haven(level, new BlockPos(Place.AUTOBASE.x, 80, Place.AUTOBASE.z)), "Тёплый дом не там");
			});
		} finally {
			test.getLevel().getServer().getPlayerList().remove(player);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void onlyTheAskedOneAnswers(GameTestHelper test) {
		ServerPlayer asked = player(test), other = player(test);
		try {
			alone(test, chapter -> {
				ServerLevel level = test.getLevel();
				Run run = chapter.start(level, Missions.get("convoy"));
				run.step = run.mission.steps.indexOf("cars");
				Scene scene = new Scene(level, chapter, run);
				scene.ask(asked, "glasses", 4, asked.blockPosition());
				chapter.act(other, TwoNet.ANSWER, 2, "");
				test.assertTrue(!run.here.getBoolean("truck2"), "Ответил тот, кого не спрашивали");
				chapter.act(asked, TwoNet.ANSWER, 9, "");
				test.assertTrue(!run.here.getBoolean("truck2"), "Принят ответ, которого нет");
				scene.ask(asked, "glasses", 4, asked.blockPosition());
				chapter.act(asked, TwoNet.ANSWER, 1, "");
				test.assertTrue(!run.here.getBoolean("truck2"), "Сорок один не сходится");
				scene.ask(asked, "glasses", 4, asked.blockPosition());
				chapter.act(asked, TwoNet.ANSWER, 2, "");
				test.assertTrue(run.here.getBoolean("truck2"), "Сорок два не приняли");
			});
		} finally {
			test.getLevel().getServer().getPlayerList().remove(asked);
			test.getLevel().getServer().getPlayerList().remove(other);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void leaverTakesNothingWithHim(GameTestHelper test) {
		ServerPlayer stays = player(test), leaves = player(test);
		boolean gone = false;
		try {
			ServerLevel level = test.getLevel();
			Chapter before = Chapter.of(level.getServer()), chapter = new Chapter();
			level.getDataStorage().set(TwoInit.ID, chapter);
			try {
				chapter.jump(level, "heat", "stoke");
				chapter.act(leaves, TwoNet.WAY, Place.RADAR.ordinal(), "");
				test.assertTrue("way.radar".equals(chapter.goal(level, leaves).getString("Id")) && "heat.stoke".equals(chapter.goal(level, stays).getString("Id")), "Метка-путь должна быть у каждого своя");
				level.getServer().getPlayerList().remove(leaves);
				gone = true;
				chapter.tick(level.getServer());
				test.assertTrue("heat.stoke".equals(chapter.goal(level, stays).getString("Id")), "Дело ушло вместе с игроком");
				test.assertTrue("way.radar".equals(reload(level, chapter).goal(level, leaves).getString("Id")), "Метка не дождалась хозяина");
			} finally {
				level.getDataStorage().set(TwoInit.ID, before);
				Frosts.cancel(level.getServer());
			}
		} finally {
			test.getLevel().getServer().getPlayerList().remove(stays);
			if (!gone) {
				test.getLevel().getServer().getPlayerList().remove(leaves);
			}
		}
		test.succeed();
	}

	/** Зарегистрировал класс - дело есть: цель, журнал, слежение и сохранение без правки ядра */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void newSideCaseNeedsNoCore(GameTestHelper test) {
		ServerPlayer player = player(test);
		Missions.add(new Mission("test_side", 0, "one", "two") {
			@Override
			protected void tick(Scene s, String step) {
			}

			@Override
			protected Map<String, BlockPos> spots(Scene s, String step) {
				return Map.of("here", player.blockPosition());
			}

			@Override
			protected boolean use(Scene s, String step, ServerPlayer who, String spot, BlockPos pos) {
				s.next();
				return true;
			}
		});
		try {
			alone(test, chapter -> {
				ServerLevel level = test.getLevel();
				chapter.start(level, Missions.get("test_side"));
				test.assertTrue(chapter.side(level, player) == null, "Побочное показалось без спроса");
				chapter.act(player, TwoNet.TRACK, 0, "test_side");
				test.assertTrue("test_side.one".equals(chapter.side(level, player).getString("Id")), "Не следится");
				test.assertTrue(!chapter.use(player, player.blockPosition().offset(5, 0, 0), Chapter.REACH), "Сработало издалека");
				test.assertTrue(chapter.use(player, player.blockPosition().above(), Chapter.REACH) && "test_side.two".equals(reload(level, chapter).side(level, player).getString("Id")), "Шаг не сохранился");
				chapter.use(player, player.blockPosition(), Chapter.REACH);
				test.assertTrue(chapter.closed("test_side") && chapter.view(player).getList("Side", Tag.TAG_COMPOUND).isEmpty(), "Не закрылось");
			});
		} finally {
			Missions.remove("test_side");
			test.getLevel().getServer().getPlayerList().remove(player);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyTextIsTranslated(GameTestHelper test) throws java.io.IOException {
		for (String lang : List.of("ru_ru", "en_us", "de_de")) {
			Map<String, String> all = new HashMap<>();
			for (String space : List.of("slaviki_two", "slaviki_side")) {
				try (var in = TwoTests.class.getResourceAsStream("/assets/" + space + "/lang/" + lang + ".json")) {
					JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
					json.entrySet().forEach(entry -> all.put(entry.getKey(), entry.getValue().getAsString()));
				}
			}
			for (Mission mission : Missions.all()) {
				if (mission.id.startsWith("test_")) {
					continue;
				}
				for (String tail : List.of("", ".line", ".text", ".done", ".after")) {
					test.assertTrue(all.containsKey("two.case." + mission.id + tail), lang + ": нет two.case." + mission.id + tail);
				}
				for (String step : mission.steps) {
					String key = "two.slaviki_story." + mission.id + "." + step;
					test.assertTrue(all.containsKey(key) && all.containsKey(key + ".step"), lang + ": нет " + key);
				}
			}
			for (Leaf leaf : Leaf.ALL) {
				test.assertTrue(all.containsKey("leaf.slaviki_two." + leaf.id()) && all.containsKey("leaf.slaviki_two." + leaf.id() + ".text"), lang + ": нет листа " + leaf.id());
			}
			for (Place place : Place.values()) {
				test.assertTrue(all.containsKey("two.place." + place.id()) && all.containsKey("two.slaviki_story.way." + place.id()), lang + ": нет места " + place.id());
			}
		}
		test.succeed();
	}
}
