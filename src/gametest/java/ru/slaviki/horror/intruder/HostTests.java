package ru.slaviki.horror.intruder;

import java.util.function.BooleanSupplier;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.HisTower;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.build.PlacePiece;

/** 1.0: хозяин возвращается в свою вышку */
public class HostTests implements FabricGameTest {
	private static final int DECK = 24;

	/** Земля, вышка и гость у стола. Вышка каждого теста стоит отдельно */
	private static HisTower.Place build(ServerLevel level, BlockPos at) {
		for (int x = (at.getX() >> 4) - 3; x <= (at.getX() >> 4) + 3; x++) {
			for (int z = (at.getZ() >> 4) - 3; z <= (at.getZ() >> 4) + 3; z++) {
				level.setChunkForced(x, z, true);
			}
		}
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-26, -1, -26), at.offset(26, -1, 26))) {
			level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		PlacePiece piece = new PlacePiece(Sites.HIS, 0, DECK, at, Rotation.NONE, 5, (x, z) -> at.getY());
		piece.plan().place(level, at, null, RandomSource.create(5));
		return HisTower.of(piece);
	}

	private static void wait(GameTestHelper test, int left, BooleanSupplier done, Runnable then) {
		if (done.getAsBoolean() || left <= 0) {
			then.run();
			return;
		}
		test.runAfterDelay(5, () -> wait(test, left - 5, done, then));
	}

	private void visit(GameTestHelper test, int x, boolean stays, boolean falls) {
		ServerLevel level = test.getLevel();
		BlockPos at = new BlockPos(x, 80, 17400);
		HisTower.Place place = build(level, at);
		ServerPlayer guest = test.makeMockServerPlayerInLevel();
		guest.setGameMode(GameType.SURVIVAL);
		Vec3 room = Vec3.atBottomCenterOf(place.room());
		Vec3 stand = BlockPos.betweenClosedStream(place.room().offset(-2, 0, -2), place.room().offset(2, 0, 2)).filter(p -> Sight.standable(level, p)).map(Vec3::atBottomCenterOf)
				.max(java.util.Comparator.comparingDouble(p -> p.distanceTo(Vec3.atBottomCenterOf(place.door())))).orElse(room);
		guest.moveTo(stand.x, stand.y, stand.z, 90, 0);
		HostAct[] act = {null};
		int[] steps = {0};
		Runnable end = () -> {
			Director.of(level.getServer()).dismiss();
			level.getServer().getPlayerList().remove(guest);
		};
		test.runAfterDelay(60, () -> {
			House.Scan scan = new House.Scan(level, place.room());
			while (!scan.tick(2000)) {
				// до конца
			}
			Stage stage = new Stage(level, guest, scan.result(), 1, 0, true, Memory.of(level).person(guest));
			// заготовка вышки в тестовом мире в списке построек не числится, поэтому место передаётся прямо
			act[0] = HostAct.plan(stage, place);
			String problem = act[0] == null ? "не нашёл лестницу к себе" : Director.of(level.getServer()).enter(act[0], act[0].stage().add(act[0].stage().subtract(Vec3.atBottomCenterOf(at)).multiply(1, 0, 1).normalize().scale(6)), true);
			if (problem != null) {
				end.run();
				test.fail(problem);
			} else if (falls) {
				// пещера под ногами: голые стены, наверх не вылезти
				BlockPos deep = at.offset(20, -18, 18);
				for (BlockPos pos : BlockPos.betweenClosed(deep.offset(-3, -1, -3), deep.offset(3, 6, 3))) {
					boolean air = Math.abs(pos.getX() - deep.getX()) < 3 && Math.abs(pos.getZ() - deep.getZ()) < 3 && pos.getY() >= deep.getY() && pos.getY() < deep.getY() + 6;
					level.setBlock(pos, (air ? Blocks.AIR : Blocks.STONE).defaultBlockState(), 2);
				}
				Vec3 floor = Vec3.atBottomCenterOf(deep);
				Director.of(level.getServer()).body().moveTo(floor.x, floor.y, floor.z);
			}
		});
		test.onEachTick(() -> {
			if (!stays && act[0] != null && act[0].state() == HostAct.Step.RISE && steps[0]++ == 0) {
				Vec3 down = Vec3.atBottomCenterOf(at).add(14, 0, 14);
				guest.moveTo(down.x, down.y, down.z);        // съехал по тросу
			}
		});
		wait(test, 1500, () -> act[0] != null && (act[0].leaves() || act[0].holding() || Director.of(level.getServer()).body() == null), () -> {
			boolean caught = act[0].holding();
			String state = act[0].state() + (act[0].failed() ? ", сорвалось: " + act[0].why() : "") + ", схватил " + caught;
			boolean alive = guest.isAlive();
			end.run();
			test.assertTrue(stays == caught && !act[0].failed() && alive && (stays || act[0].state() == HostAct.Step.WATCH), state);
			test.succeed();
		});
	}

	/** Остался у стола - пойман, и первая поимка не убивает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_host_1")
	public void catchesWhoStays(GameTestHelper test) {
		visit(test, 17400, true, false);
	}

	/** Успел уйти, пока он поднимался, - только провожает взглядом */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_host_2")
	public void watchesWhoLeaves(GameTestHelper test) {
		visit(test, 17700, false, false);
	}

	/** Провалился по дороге в пещеру: выбирается там, где никто не видит, и всё равно приходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_host_3")
	public void climbsOutOfCaves(GameTestHelper test) {
		visit(test, 18000, true, true);
	}
}
