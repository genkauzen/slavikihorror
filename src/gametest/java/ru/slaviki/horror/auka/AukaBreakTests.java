package ru.slaviki.horror.auka;

import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Voices;

/** Аука и другое измерение */
public class AukaBreakTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_break_auka")
	public void netherVoiceDoesNotReachOverworldAuka(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		ServerLevel nether = level.getServer().getLevel(Level.NETHER);
		test.assertTrue(nether != null, "в мире тестов нет Нижнего мира");
		BlockPos trunk = new BlockPos(1, 2, 1);
		for (int y = 1; y < 5; y++) {
			test.setBlock(trunk.atY(y), Blocks.SPRUCE_LOG);
		}
		@SuppressWarnings("removal") ServerPlayer player = test.makeMockServerPlayerInLevel();
		BlockPos pos = test.absolutePos(trunk.east());
		Aukas aukas = Aukas.of(level);
		Voices old = Voices.Bank.get();
		Voices.Bank.set(new Voices() {
			@Override
			public boolean has(UUID speaker, Set<Mood> moods, UUID listener) {
				return true;
			}

			@Override
			public int play(ServerLevel where, UUID speaker, Set<Mood> moods, Vec3 at, ServerPlayer listener, float volume) {
				return 20;
			}
		});
		long waits;
		try {
			test.assertTrue(aukas.place(level, pos, Direction.EAST), "на ствол не сел");
			// человек в Нижнем мире говорит на тех же координатах
			Noise.make(nether, pos.getCenter(), player, 24);
			waits = aukas.waits(level, pos);
		} finally {
			Voices.Bank.set(old);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
			level.getServer().getPlayerList().remove(player);
		}
		test.assertTrue(waits == -1, "голос из Нижнего мира запомнила аука в Верхнем, повторит через " + waits);
		test.succeed();
	}
}
