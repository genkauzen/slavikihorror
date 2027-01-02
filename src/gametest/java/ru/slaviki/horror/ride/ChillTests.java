package ru.slaviki.horror.ride;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.frost.HeatSources;
import ru.slaviki.horror.ride.RideInit.Control;

/** Мороз и машины: печка кабины, выбитое стекло, ветер на снегоходе */
@SuppressWarnings("removal")
public class ChillTests implements FabricGameTest {
	private static ServerPlayer player(GameTestHelper test) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		Vec3 at = test.absoluteVec(new Vec3(1.5, 2, 1.5));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		return player;
	}

	private static Vehicle car(GameTestHelper test, String kind) {
		for (int x = 1; x <= 6; x++) for (int z = 1; z <= 6; z++) test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
		return Vehicles.spawn(test.getLevel(), kind, test.absolutePos(new BlockPos(4, 2, 4)), 0, false, 10, false);
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, timeoutTicks = 200, batch = "ride_chillCab")
	public void cabWarmsUntilGlassBreaksOrYouLeave(GameTestHelper test) {
		Vehicle car = car(test, "rover");
		ServerPlayer driver = player(test);
		driver.getInventory().add(car.key());
		test.assertTrue(car.board(driver, 0), "не сел");
		test.assertTrue(HeatSources.of(driver) == 0, "холодная кабина греет");
		car.control(driver, Control.PRESS);
		car.control(driver, Control.PRESS);
		car.control(driver, Control.PRESS);
		boolean[] done = {false};
		test.onEachTick(() -> {
			if (done[0]) return;
			if (car.caught()) car.control(driver, Control.RELEASE);
			if (!car.engine()) return;
			done[0] = true;
			test.assertTrue(HeatSources.of(driver) > 0, "прогретая кабина не греет");
			car.kmh = 30;
			test.assertTrue(HeatSources.wind(driver) == 1, "в закрытой кабине дует");
			test.assertTrue(car.pluck(4), "стекло не выбилось");
			test.assertTrue(HeatSources.of(driver) == 0, "кабина без стекла греет");
			driver.stopRiding();
			test.assertTrue(HeatSources.of(driver) == 0, "вышел, а печка греет: " + HeatSources.of(driver));
			test.assertTrue(HeatSources.wind(driver) == 1, "вышел, а ветер дует");
			car.discard();
			test.getLevel().getServer().getPlayerList().remove(driver);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, batch = "ride_chillOpen")
	public void openSnowmobileIsWindy(GameTestHelper test) {
		Vehicle car = car(test, "buran");
		ServerPlayer driver = player(test), other = player(test);
		test.assertTrue(car.board(driver, 0) && car.board(other, 1), "не сели");
		car.kmh = 0;
		test.assertTrue(HeatSources.wind(driver) == 1, "дует на стоянке");
		car.kmh = 30;
		test.assertTrue(HeatSources.wind(driver) == 1.5f && HeatSources.wind(other) == 1.5f, "на ходу не дует: " + HeatSources.wind(driver));
		driver.stopRiding();
		other.stopRiding();
		test.assertTrue(HeatSources.wind(driver) == 1, "дует на пешего");
		car.discard();
		test.getLevel().getServer().getPlayerList().remove(driver);
		test.getLevel().getServer().getPlayerList().remove(other);
		test.succeed();
	}
}
