package ru.slaviki.horror.story;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import ru.slaviki.horror.story.build.PlacePiece;

/** Его вышка: заманивает, захлопывается один раз, выйти можно всегда */
public class HisTowerTests implements FabricGameTest {
	private static int lit(ServerLevel level, HisTower.Place place) {
		return (int) BlockPos.betweenClosedStream(place.room().offset(-9, -2, -9), place.room().offset(9, 4, 9))
				.filter(pos -> level.getBlockState(pos).getBlock() instanceof CageLampBlock && level.getBlockState(pos).getValue(CageLampBlock.LIT)).count();
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_his")
	public void trapSpringsOnceAndLocksNobody(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos at = new BlockPos(17000, 80, 17000);
		PlacePiece piece = new PlacePiece(Sites.HIS, 0, 24, at, Rotation.NONE, 5, (x, z) -> 80);
		piece.plan().place(level, at, null, RandomSource.create(5));
		HisTower.Place place = HisTower.of(piece);
		test.assertTrue(place.room() != null && place.door() != null && place.zip() != null && place.landing() != null && place.hatch() != null && place.start() != null, "нет меток");
		for (BlockPos clue : place.clues()) {
			test.assertTrue(clue != null && !level.getBlockState(clue).isAir() || clue != null && clue.equals(place.clues().getFirst()), "улики нет на месте: " + clue);
		}
		test.assertTrue(lit(level, place) >= 4, "свет не горит: " + lit(level, place));
		test.assertTrue(level.getBlockState(place.door()).getBlock() instanceof DoorBlock, "дверь не там, где метка");
		for (Towers.Tower tower : Towers.of(level).all()) {
			test.assertTrue(tower.generator == null || !tower.generator.closerThan(at, 60), "его вышка попала в сеть");
		}
		// заглянул и вышел: ничего не случилось
		for (int i = 0; i < 30; i++) {
			HisTower.step(level, place, i < 20);
		}
		test.assertTrue(!HisTower.sprung(level, place), "сработала на пороге");
		int before = lit(level, place), closed = 0;
		boolean open = level.getBlockState(place.door()).getValue(DoorBlock.OPEN);
		for (int i = 0; i < 110; i++) {
			HisTower.step(level, place, true);
			boolean now = level.getBlockState(place.door()).getValue(DoorBlock.OPEN);
			closed += open && !now ? 1 : 0;
			open = now;
		}
		test.assertTrue(HisTower.sprung(level, place), "не сработала");
		test.assertTrue(closed == 1 && !open, "дверь закрылась не так: " + closed);
		test.assertTrue(before > 0 && lit(level, place) == 0, "свет остался: " + lit(level, place));
		// второй раз за день не срабатывает, дверь открывается рукой
		((DoorBlock) level.getBlockState(place.door()).getBlock()).setOpen(null, level, level.getBlockState(place.door()), place.door(), true);
		for (int i = 0; i < 110; i++) {
			HisTower.step(level, place, true);
		}
		test.assertTrue(level.getBlockState(place.door()).getValue(DoorBlock.OPEN), "дверь захлопнулась снова");
		test.succeed();
	}
}
