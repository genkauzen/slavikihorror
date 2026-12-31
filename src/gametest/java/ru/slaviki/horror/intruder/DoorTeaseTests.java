package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Locks;

/** Щель в двери: только когда он правда рядом, его не видят и за дверью кто-то есть */
public class DoorTeaseTests implements FabricGameTest {
	private static final BlockPos DOOR = new BlockPos(3, 2, 3);

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_door_tease")
	public void pounceNeedsContact(GameTestHelper test) {
		Vec3 aim = new Vec3(0, 0, 2.4);
		Vec3 near = new Vec3(0, 0, 1.2);
		test.assertTrue(!BurstAct.contact(7, near, aim, aim), "схватил во время замаха");
		test.assertTrue(!BurstAct.contact(10, Vec3.ZERO, aim, aim), "схватил от двери");
		test.assertTrue(BurstAct.contact(10, near, aim, aim), "не достал стоящего на месте");
		test.assertTrue(!BurstAct.contact(11, aim, aim, aim.add(1.3, 0, 0)), "довернул за отскочившим");
		test.assertTrue(!BurstAct.contact(16, near, aim, aim), "схватил после промаха");
		test.succeed();
	}

	private static void door(GameTestHelper test, Block block) {
		var state = block.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
		test.setBlock(DOOR, state.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
		test.setBlock(DOOR.above(), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
	}

	private static void put(GameTestHelper test, net.minecraft.world.entity.Entity who, double x, double z) {
		Vec3 at = test.absoluteVec(new Vec3(x, 2, z));
		who.moveTo(at.x, at.y, at.z, 0, 0);
	}

	@SuppressWarnings("removal")
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_door_tease")
	public void onlyACrack(GameTestHelper test) {
		var level = test.getLevel();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.STONE);
			}
			for (int y = 2; y < 8; y++) {
				test.setBlock(x, y, 3, Blocks.STONE);       // глухая стена с одной дверью: его из-за неё не видно
			}
		}
		door(test, Blocks.SPRUCE_DOOR);
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		put(test, player, 3.5, 7.5);
		Intruder body = IntruderInit.TYPE.create(level);
		put(test, body, 1.4, 2);
		BlockPos low = test.absolutePos(DOOR);
		String bad = null;
		var closed = level.getBlockState(low);
		if (!DoorTease.attempt(level, body)) {
			bad = "не приоткрыл";
		} else if (level.getBlockState(low) != closed) {
			bad = "дверь изменилась: появился проход";
		}
		put(test, body, 1.8, 2.8);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "голова прошла бы сквозь створку";
		}
		put(test, body, 3.5, 2.2);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "мелькнул бы в щели";
		}
		put(test, body, 1.4, 2);
		Locks.Lock lock = (where, pos) -> pos.equals(low);
		Locks.register(lock);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "тронул запертую";
		}
		Locks.unregister(lock);
		put(test, player, 3.5, 4.5);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "игрок вплотную к двери";
		}
		put(test, player, 1.5, .5);
		player.setYHeadRot(180);       // спиной к нему: отказ только из-за стороны
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "игрок с его стороны";
		}
		put(test, player, 3.5, 7.5);
		put(test, body, 3.5, .5);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "дотянулся издалека";
		}
		put(test, body, 1.4, 2);
		test.setBlock(DOOR.north(), Blocks.GLASS);
		test.setBlock(DOOR.north().above(), Blocks.GLASS);
		put(test, body, 3.5, 1.5);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "сквозь стекло";
		}
		test.setBlock(DOOR.north(), Blocks.AIR);
		test.setBlock(DOOR.north().above(), Blocks.AIR);
		put(test, body, 1.4, 2);
		door(test, Blocks.IRON_DOOR);
		if (bad == null && DoorTease.attempt(level, body)) {
			bad = "тронул железную";
		}
		BlockPos pane = low.above();
		test.setBlock(DOOR, Blocks.STONE);
		test.setBlock(DOOR.above(), Blocks.GLASS);
		put(test, body, 3.5, 1.4);
		if (bad == null && DoorTease.canTap(level, body, pane)) {
			bad = "стучит на виду через прозрачное стекло";
		}
		put(test, body, 2.6, 1.4);
		if (bad == null && DoorTease.canTap(level, body, pane)) {
			bad = "стучит, а рука видна в стекле";
		}
		put(test, body, 1.6, 1.5);
		if (bad == null && !DoorTease.canTap(level, body, pane)) {
			bad = "не достал стекло из-за косяка";
		}
		test.setBlock(DOOR.above(), Blocks.AIR);
		if (bad == null && DoorTease.canTap(level, body, pane)) {
			bad = "постучал по разбитому стеклу";
		}
		Omens.Later.clear();
		level.getServer().getPlayerList().remove(player);
		if (bad != null) {
			test.fail(bad);
		}
		test.succeed();
	}
}
