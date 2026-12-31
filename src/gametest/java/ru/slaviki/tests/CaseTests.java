package ru.slaviki.tests;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import ru.slaviki.horror.story.Dossier;
import ru.slaviki.horror.story.Facts;
import ru.slaviki.horror.story.Notes;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.Towers;

/** Папка следователя: записки, факты из них и места, где были. */
public class CaseTests implements FabricGameTest {
	private static final int FIRST_NEW = 27;

	private static JsonObject lang(String name) {
		try (var in = new InputStreamReader(CaseTests.class.getResourceAsStream("/assets/slaviki_story/lang/" + name + ".json"), StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(in).getAsJsonObject();
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Story fresh(ServerLevel level) {
		level.setDayTime(1000);
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		return Story.of(level);
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyNoteAndFactHasWords(GameTestHelper test) {
		for (String name : List.of("ru_ru", "en_us", "de_de")) {
			JsonObject words = lang(name);
			for (int id = 0; id < Notes.COUNT; id++) {
				String key = "note.slaviki_story." + id;
				test.assertTrue(words.has(key + ".title") && words.has(key + ".text"), name + ": нет записки " + id);
				if (id >= FIRST_NEW && name.equals("ru_ru")) {
					int count = words.get(key + ".text").getAsString().split("\\s+").length;
					test.assertTrue(count <= 60, "записка " + id + " длинная: " + count);
				}
				test.assertTrue((Sites.ALL.contains(Notes.place(id)) || Sites.NOOKS.contains(Notes.place(id)) || Set.of("click", "fork", "seat").contains(Notes.place(id))), "записка " + id + " нигде не лежит");
			}
			for (Facts.Fact fact : Facts.ALL) {
				test.assertTrue(words.has("fact.slaviki_story." + fact.id()) && words.has("fact.slaviki_story." + fact.id() + ".text"), name + ": нет факта " + fact.id());
			}
			for (String kind : Dossier.KINDS) {
				test.assertTrue(words.has("place.slaviki_story." + kind), name + ": нет места " + kind);
			}
		}
		test.succeed();
	}

	/** Журнал не знает ничего раньше людей, а прочитав всё, знает всё */
	@GameTest(template = EMPTY_STRUCTURE)
	public void factsFollowNotes(GameTestHelper test) {
		test.assertTrue(Facts.known(new int[0]).isEmpty(), "факты из воздуха");
		int[] all = java.util.stream.IntStream.range(0, Notes.COUNT).toArray();
		test.assertTrue(Facts.known(all).size() == Facts.ALL.size(), "факт без записки");
		test.assertTrue(Facts.known(new int[]{27}).stream().map(Facts.Fact::id).toList().equals(List.of("hatch")), "люк");
		test.assertTrue(Facts.known(new int[]{0, 9}).stream().allMatch(fact -> fact.source(new int[]{0, 9}) == 9), "источник факта");
		test.succeed();
	}

	/** Новые записки попадаются среди старых, а не после всех; старые номера лежат там же */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_notes")
	public void newNotesAreFoundEarly(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level);
		@SuppressWarnings("removal")
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		List<Integer> tower = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			tower.add(story.nextNote(player, Sites.TOWERS));
		}
		test.assertTrue(tower.equals(List.of(0, 2, 27, 3, 5, 8)), "вышки: " + tower);
		test.assertTrue(story.nextNote(player, Sites.CAMP) == 1 && story.nextNote(player, Sites.CAMP) == 31, "лагерь");
		test.assertTrue(story.nextNote(player, Sites.HUT) == 7 && story.nextNote(player, Sites.HUT) == 33, "сторожка");
		CompoundTag view = story.view(level, player);
		test.assertTrue(view.getIntArray("Found")[2] == 27 && view.getIntArray("Notes")[2] == 2, "порядок в журнале");
		level.getServer().getPlayerList().remove(player);
		fresh(level);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_places")
	public void placesAreRemembered(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level);
		BlockPos spawn = level.getSharedSpawnPos();
		test.assertTrue(story.dossier().add(new Dossier.Place(Sites.HUT, spawn.getX() + 300, spawn.getZ())), "место не записалось");
		test.assertTrue(!story.dossier().add(new Dossier.Place(Sites.HUT, spawn.getX() + 310, spawn.getZ() + 5)), "одна сторожка записана дважды");
		test.assertTrue(story.dossier().add(new Dossier.Place(Sites.WELL, spawn.getX() + 310, spawn.getZ())), "колодец у сторожки - другое место");
		ListTag places = story.view(level).getList("Places", Tag.TAG_COMPOUND);
		CompoundTag hut = places.getCompound(0);
		test.assertTrue(hut.getString("Kind").equals(Sites.HUT) && hut.getBoolean("Seen") && hut.getInt("Way") == 2 && hut.getInt("Far") == 300, "сторожка в журнале: " + hut);

		CompoundTag saved = story.save(new CompoundTag(), level.registryAccess());
		test.assertTrue(Story.load(saved, level.registryAccess()).dossier().been().equals(story.dossier().been()), "места не пережили перезагрузку");
		// мир, сохранённый до этого обновления, и мир из будущего с незнакомым местом
		test.assertTrue(!Dossier.KINDS.contains(Sites.HIS), "журнал выдаёт его вышку");
		saved.remove("Been");
		Story old = Story.load(saved, level.registryAccess());
		test.assertTrue(old.dossier().been().isEmpty() && old.view(level).getInt("Act") == 1, "старый мир не открылся");
		ListTag strange = new ListTag();
		CompoundTag moon = new CompoundTag();
		moon.putString("Kind", "moon");
		strange.add(moon);
		saved.put("Been", strange);
		test.assertTrue(Story.load(saved, level.registryAccess()).dossier().been().isEmpty(), "незнакомое место");
		fresh(level);
		test.succeed();
	}

	/** Журнал не выдаёт, кто из смены жив: пока никто не выходил в эфир, все молчат, а привычки ждут памятки */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_case_crew")
	public void crewIsSilentAtFirst(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		Story story = fresh(level);
		CompoundTag view = story.view(level);
		test.assertTrue(java.util.Arrays.stream(view.getIntArray("Air")).allMatch(day -> day == -1) && view.getIntArray("Air").length == 5, "эфир: " + java.util.Arrays.toString(view.getIntArray("Air")));
		test.assertTrue(!view.getBoolean("Roster"), "привычки известны до памятки");
		story.shift().read();
		test.assertTrue(story.view(level).getBoolean("Roster"), "памятка прочитана, а журнал не знает");
		fresh(level);
		test.succeed();
	}
}
