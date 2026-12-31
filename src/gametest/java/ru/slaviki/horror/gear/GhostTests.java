package ru.slaviki.horror.gear;

import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;

/** Ложные тревоги камер */
public class GhostTests implements FabricGameTest {
	/** Одна тревога из шести ложная, приходит через минуты и никогда не копится */
	@GameTest(template = EMPTY_STRUCTURE)
	public void oneAlarmInSixIsFalse(GameTestHelper test) {
		GearState.Tablet tablet = new GearState.Tablet(UUID.randomUUID());
		for (int i = 0; i < 3; i++) {
			tablet.cams.add(new GearState.Cam(GlobalPos.of(test.getLevel().dimension(), test.absolutePos(net.minecraft.core.BlockPos.ZERO).above(i))));
		}
		RandomSource random = RandomSource.create(12);
		int real = 6000, ghosts = 0;
		for (int i = 0; i < real; i++) {
			long now = 1000 + i * 8000L;
			Alarms.haunt(tablet, now, random);
			if (tablet.ghostAt > 0) {
				test.assertTrue(tablet.ghostAt - now >= 20 * 90 && tablet.ghostAt - now < 20 * 300 && tablet.ghostCam >= 0 && tablet.ghostCam < 3, "не вовремя или не та камера");
				long at = tablet.ghostAt;
				Alarms.haunt(tablet, now + 1, random);
				test.assertTrue(tablet.ghostAt == at, "ложная тревога переназначена");
				tablet.ghostAt = 0;
				ghosts++;
			}
		}
		double share = ghosts / (double) (ghosts + real);
		test.assertTrue(share > .145 && share < .19, "доля ложных " + share);
		test.succeed();
	}
}
