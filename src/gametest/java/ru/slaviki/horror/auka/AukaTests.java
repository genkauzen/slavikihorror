package ru.slaviki.horror.auka;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Аука: повторяет услышанное, молчит при огне и людях, к утру исчезает */
public class AukaTests implements FabricGameTest {
	private static final BlockPos TRUNK = new BlockPos(1, 2, 1), HERE = TRUNK.east();

	private interface Scene {
		void run(ServerLevel level, Aukas aukas, BlockPos pos, ServerPlayer player);
	}

	/** Ночь, ствол с наростом и человек в стороне. Время мира и игрок возвращаются, даже если проверка упала. */
	private static void night(GameTestHelper test, int lasts, Scene scene, Scene end) {
		ServerLevel level = test.getLevel();
		long was = level.getDayTime();
		level.setDayTime(was - was % 24000 + 18000);
		for (int y = 1; y < 5; y++) {
			test.setBlock(TRUNK.atY(y), Blocks.SPRUCE_LOG);
		}
		@SuppressWarnings("removal") ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		BlockPos pos = test.absolutePos(HERE);
		player.moveTo(pos.getX() + 9, pos.getY(), pos.getZ());
		Aukas aukas = new Aukas();
		Runnable tidy = () -> {
			level.setDayTime(was);
			level.getServer().getPlayerList().remove(player);
		};
		test.assertTrue(aukas.place(level, pos, Direction.EAST), "на ствол не сел");
		try {
			scene.run(level, aukas, pos, player);
		} catch (RuntimeException e) {
			tidy.run();
			throw e;
		}
		test.onEachTick(() -> aukas.tick(level));
		test.runAfterDelay(lasts, () -> {
			try {
				end.run(level, aukas, pos, player);
			} finally {
				tidy.run();
			}
			test.succeed();
		});
	}

	/** Срок повтора от 20 до 90 секунд, рот открывается только на время звука, повторяется один раз */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_auka1", timeoutTicks = 200, skyAccess = true)
	public void repeatsLater(GameTestHelper test) {
		boolean[] opened = {false};
		night(test, 100, (level, aukas, pos, player) -> {
			aukas.heard(level, pos.getCenter().add(4, 0, 0), player, Echo.STONE);
			long wait = aukas.waits(level, pos);
			test.assertTrue(wait >= Aukas.SOONEST && wait <= Aukas.LATEST, "отзовётся через " + wait);
			aukas.heard(level, pos.getCenter().add(20, 0, 0), player, Echo.DOOR);
			aukas.hurry(level);
			test.onEachTick(() -> opened[0] |= level.getBlockState(pos).is(Aukas.BLOCK) && level.getBlockState(pos).getValue(AukaBlock.OPEN));
		}, (level, aukas, pos, player) -> {
			test.assertTrue(opened[0], "молчит");
			test.assertTrue(!level.getBlockState(pos).getValue(AukaBlock.OPEN) && aukas.waits(level, pos) == -1, "услышала дальше двенадцати блоков или не закрыла рот");
		});
	}

	/** Горит факел или подошёл человек - ни звука */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_auka2", timeoutTicks = 200, skyAccess = true)
	public void torchShutsIt(GameTestHelper test) {
		boolean[] opened = {false}, lit = {false};
		night(test, 140, (level, aukas, pos, player) -> {
			aukas.heard(level, pos.getCenter().add(4, 0, 0), player, Echo.WOOD);
			test.setBlock(HERE.offset(2, -1, 0), Blocks.STONE);
			test.setBlock(HERE.offset(2, 0, 0), Blocks.TORCH);
			test.onEachTick(() -> {
				// свет считается в другом потоке, и на полной скорости двадцати тиков ему не хватает
				if (!lit[0] && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos) >= 11) {
					lit[0] = true;
					aukas.hurry(level);
				}
				opened[0] |= level.getBlockState(pos).is(Aukas.BLOCK) && level.getBlockState(pos).getValue(AukaBlock.OPEN);
			});
		}, (level, aukas, pos, player) -> {
			test.assertTrue(lit[0], "свет факела не дошёл");
			test.assertTrue(!opened[0], "отозвалась при огне");
		});
	}

	/** Утром её нет, где бы ни стоял человек, а список переживает перезапуск */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_auka3", timeoutTicks = 200, skyAccess = true)
	public void goneByMorning(GameTestHelper test) {
		night(test, 60, (level, aukas, pos, player) -> {
			Aukas again = Aukas.load(aukas.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
			test.assertTrue(again.near(pos.getCenter(), 1), "забыта после перезапуска");
			level.setDayTime(level.getDayTime() + 24000 - 12000);
			test.runAfterDelay(20, () -> again.tick(level));
		}, (level, aukas, pos, player) -> test.assertTrue(level.getBlockState(pos).isAir(), "утром на месте"));
	}
}
