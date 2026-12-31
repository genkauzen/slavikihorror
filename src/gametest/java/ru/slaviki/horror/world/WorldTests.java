package ru.slaviki.horror.world;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.build.OldLand;

/** Перенос старого мира и закрытые Ад с Краем */
public class WorldTests implements FabricGameTest {
	/** Старый мир обновляется ровно один раз, второй запуск ничего не делает */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_upgrade")
	public void upgradesOnce(GameTestHelper test) {
		var server = test.getLevel().getServer();
		Upgrade.age(server);
		test.assertTrue(Upgrade.version(server) == 0, "мир не притворился старым");
		test.assertTrue(Upgrade.check(server), "старый мир не обновился");
		test.assertTrue(Upgrade.version(server) == Upgrade.NOW && Upgrade.NOW == 4, "нет отметки версии");
		test.assertTrue(Upgrade.BACKUP.equals("до-обновления-1.3"), "неверная папка копии");
		test.assertTrue(!Upgrade.check(server), "обновился второй раз");
		OldLand.rescan(server);
		OldLand.rescan(server);
		int last = 0;
		for (Upgrade.Step step : Upgrade.STEPS) {
			test.assertTrue(step.version() == last + 1, "шаги не по порядку");
			last = step.version();
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void oldLandRescanUnions(GameTestHelper test) throws IOException {
		var folder = Files.createTempDirectory("slaviki-rescan");
		try {
			ByteBuffer first = ByteBuffer.allocate(8192);
			first.putInt((1 + 2 * 32) * 4, 0x201);
			Files.write(folder.resolve("r.0.0.mca"), first.array());
			var land = new LongOpenHashSet();
			OldLand.scan(folder, land);
			ByteBuffer second = ByteBuffer.allocate(8192);
			second.putInt((3 + 4 * 32) * 4, 0x201);
			Files.write(folder.resolve("r.1.0.mca"), second.array());
			OldLand.scan(folder, land);
			test.assertTrue(land.size() == 2
					&& land.contains(ChunkPos.asLong(1, 2))
					&& land.contains(ChunkPos.asLong(32 + 3, 4)), "объединение старой земли потеряло кусок: " + land);
		} finally {
			org.apache.commons.io.FileUtils.deleteDirectory(folder.toFile());
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void interruptedBackupRetries(GameTestHelper test) throws IOException {
		var world = Files.createTempDirectory("slaviki-backup");
		var copy = world.resolve(Upgrade.BACKUP);
		try {
			Files.writeString(world.resolve("level.dat"), "old");
			var data = Files.createFile(world.resolve("data"));
			try {
				Upgrade.backup(world);
				test.fail("вместо папки данных файл, а перенос разрешён");
			} catch (IOException expected) {
				test.assertTrue(Files.notExists(copy), "осталась неполная копия");
			}
			Files.delete(data);
			Files.writeString(Files.createDirectory(data).resolve("journal.dat"), "journal");
			Upgrade.backup(world);
			Files.writeString(world.resolve("level.dat"), "new");
			Upgrade.backup(world);
			test.assertTrue(Files.readString(copy.resolve("level.dat")).equals("old")
					&& Files.readString(copy.resolve("data/journal.dat")).equals("journal"), "резерв потерян");
		} finally {
			org.apache.commons.io.FileUtils.deleteDirectory(world.toFile());
		}
		test.succeed();
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_sealed")
	public void portalStaysDark(GameTestHelper test) {
		for (int x = 1; x < 5; x++) {
			for (int y = 1; y < 6; y++) {
				test.setBlock(x, y, 3, x == 1 || x == 4 || y == 1 || y == 5 ? Blocks.OBSIDIAN : Blocks.AIR);
			}
		}
		test.setBlock(2, 2, 3, Blocks.FIRE);
		test.assertBlockNotPresent(Blocks.NETHER_PORTAL, new BlockPos(2, 2, 3));
		test.assertBlockNotPresent(Blocks.NETHER_PORTAL, new BlockPos(3, 3, 3));
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		var level = test.getLevel();
		BlockPos at = test.absolutePos(new BlockPos(2, 2, 3));
		boolean closed = ((NetherPortalBlock) Blocks.NETHER_PORTAL).getPortalDestination(level, player, at) == null
				&& ((net.minecraft.world.level.block.EndPortalBlock) Blocks.END_PORTAL).getPortalDestination(level, player, at) == null;
		boolean stays = true;
		for (var where : java.util.List.of(Level.NETHER, Level.END)) {
			var there = level.getServer().getLevel(where);
			if (there != null) {
				player.changeDimension(new DimensionTransition(there, new Vec3(0, 90, 0), Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
				player.teleportTo(there, 0, 90, 0, 0, 0);
				stays &= player.level() == level;
			}
		}
		player.setRespawnPosition(Level.NETHER, at, 0, true, false);
		Sealed.home(player);
		boolean home = player.getRespawnDimension() == Level.OVERWORLD;
		level.getServer().getPlayerList().remove(player);
		test.assertTrue(closed, "горящий портал ведёт в другое измерение");
		test.assertTrue(stays, "перенёсся туда командой");
		test.assertTrue(home, "точка возрождения осталась в Аду");
		test.succeed();
	}
}
