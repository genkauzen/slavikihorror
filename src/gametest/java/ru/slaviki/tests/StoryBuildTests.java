package ru.slaviki.tests;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import ru.slaviki.horror.intruder.TowerChecks;
import ru.slaviki.tests.story.BuildChecks;

/** Постройки: вход достижим, лестницы непрерывны, ничего не висит, сундуки с добычей, созвездие на своих расстояниях */
public class StoryBuildTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_builds")
	public void lookoutsStandAndCanBeClimbed(GameTestHelper test) {
		BuildChecks.lookouts(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_builds")
	public void smallPlacesStand(GameTestHelper test) {
		BuildChecks.places(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_builds")
	public void castleCanBeWalked(GameTestHelper test) {
		BuildChecks.castle(test);
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void constellationsKeepDistanceAndSeeEachOther(GameTestHelper test) {
		BuildChecks.constellations(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_builds")
	public void towerWindowsAndHatchAreFound(GameTestHelper test) {
		TowerChecks.run(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 320, batch = "slaviki_power_act", skyAccess = true)
	public void intruderCutsGenerator(GameTestHelper test) {
		TowerChecks.power(test);
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_lights")
	public void towerLightsObeySwitches(GameTestHelper test) {
		TowerChecks.lights(test);
	}
}
