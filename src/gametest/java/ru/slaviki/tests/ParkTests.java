package ru.slaviki.tests;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import ru.slaviki.horror.story.build.OldLand;
import ru.slaviki.tests.story.ParkChecks;
import ru.slaviki.tests.story.WinterChecks;

/** Новые места: стоят, до всего можно дойти, спуск натянут, старый мир не задет */
public class ParkTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600, batch = "slaviki_park")
	public void parkPlacesStand(GameTestHelper test) {
		ParkChecks.places(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600, batch = "slaviki_park")
	public void oldPlacesStayWhereTheyWere(GameTestHelper test) {
		ParkChecks.nothingMoved(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600, batch = "slaviki_park")
	public void winterPlacesStand(GameTestHelper test) {
		WinterChecks.places(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 600, batch = "slaviki_winter_places")
	public void winterPlacesLeaveOlderNooks(GameTestHelper test) {
		WinterChecks.olderStay(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_winter_outings")
	public void winterOutingsCountAndSurviveReload(GameTestHelper test) {
		WinterChecks.outings(test);
	}

	/** Созданные раньше куски мира читаются из заголовка файла, рядом с ними новое не начинается */
	@GameTest(template = EMPTY_STRUCTURE)
	public void oldLandIsReadFromRegionFiles(GameTestHelper test) throws IOException {
		Path folder = Files.createTempDirectory("slaviki-region");
		ByteBuffer head = ByteBuffer.allocate(8192);
		head.putInt((5 + 7 * 32) * 4, 0x201);
		Files.write(folder.resolve("r.-1.2.mca"), head.array());
		Files.write(folder.resolve("r.0.0.mca"), new byte[0]);     // пустой файл остаётся после сбоя
		var land = new LongOpenHashSet();
		OldLand.scan(folder, land);
		test.assertTrue(land.size() == 1 && land.contains(ChunkPos.asLong(-32 + 5, 64 + 7)), "прочитано не то: " + land);
		test.assertTrue(OldLand.near(land, new ChunkPos(-27 + 9, 71), 9) && !OldLand.near(land, new ChunkPos(-27 + 10, 71), 9), "граница старой земли не на девяти кусках");
		OldLand.scan(folder.resolve("нет"), land);
		test.succeed();
	}
}
