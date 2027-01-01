package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.tests.story.BuildChecks;

/** 1.0: мостик вышки и «между вами» */
public class GalleryTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_footing")
	public void feetOnSteps(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos p = test.absolutePos(new BlockPos(1, 2, 1));
		level.setBlock(p.below(), Blocks.STONE.defaultBlockState(), 2);
		level.setBlock(p, Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST), 2);
		double x = p.getX(), y = p.getY(), z = p.getZ() + .25;
		test.assertTrue(Intruder.floor(level, x + .25, y, z) == .5f, "пятка над нижней ступенью");
		test.assertTrue(Intruder.floor(level, x + .75, y, z) == 1, "носок провалился в верхнюю ступень");
		level.setBlock(p, Blocks.GLASS_PANE.defaultBlockState(), 2);
		test.assertTrue(Intruder.floor(level, x + .15, y, z) == 0, "ступня стоит на воздухе у стекла");
		test.succeed();
	}

	/** Люк открыт: поднялся по настоящей лестнице, закрыл все ставни, ушёл вниз и опустил люк. Люк закрыт - не поднимается. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 2600, batch = "slaviki_gallery")
	public void walksTheGallery(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		int deck = 24;
		BlockPos o = BuildChecks.tower(level, 0, deck).origin;
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
			}
		}
		long time = level.getDayTime(), calm = Memory.of(level).calmUntil;
		level.setDayTime(18000);
		Memory.of(level).calmUntil = level.getGameTime() + 6000;      // иначе от двери он иногда переходит к налёту
		ServerPlayer inside = test.makeMockServerPlayerInLevel();
		inside.setGameMode(GameType.SURVIVAL);
		inside.moveTo(o.getX() + .5, o.getY() + deck + 1, o.getZ() + .5);
		inside.setInvulnerable(true);
		BlockPos[] hatch = {null};
		GalleryAct[] act = {null};
		Runnable end = () -> {
			Director.of(level.getServer()).dismiss();
			level.getServer().getPlayerList().remove(inside);
			level.setDayTime(time);
			Memory.of(level).calmUntil = calm;
		};
		test.runAfterDelay(40, () -> {
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, deck, -7), o.offset(7, deck + 3, 7))) {
				var state = level.getBlockState(pos);
				if (state.getBlock() instanceof ShutterBlock) {
					level.setBlock(pos, state.setValue(ShutterBlock.OPEN, true), 2);
				}
			}
			House.Scan scan = new House.Scan(level, o.above(deck + 1));
			while (!scan.tick(1000)) {
				// до конца
			}
			Stage stage = new Stage(level, inside, scan.result(), 1, 0, true, Memory.of(level).person(inside));
			hatch[0] = StairsAct.plan(stage).hatch();
			for (BlockPos pos : BlockPos.betweenClosed(hatch[0].offset(-3, 0, -3), hatch[0].offset(3, 0, 3))) {
				if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
					level.setBlock(pos, level.getBlockState(pos).setValue(TrapDoorBlock.OPEN, false), 2);
				}
			}
			boolean below = GalleryAct.plan(stage) == null;
			for (BlockPos pos : BlockPos.betweenClosed(hatch[0].offset(-3, 0, -3), hatch[0].offset(3, 0, 3))) {
				if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
					level.setBlock(pos, level.getBlockState(pos).setValue(TrapDoorBlock.OPEN, true), 2);
				}
			}
			act[0] = GalleryAct.plan(stage);
			String problem = !below ? "поднимается при закрытом люке" : act[0] == null ? "не увидел открытый люк"
					: Director.of(level.getServer()).enter(act[0], act[0].stage().add(act[0].stage().subtract(Vec3.atBottomCenterOf(o)).multiply(1, 0, 1).normalize().scale(4)), true);
			if (problem != null) {
				end.run();
				test.fail(problem);
			}
		});
		int[] top = {0};
		StringBuilder trail = new StringBuilder();     // как вылезал из люка
		test.onEachTick(() -> {
			Intruder me = Director.of(level.getServer()).body();
			if (me != null && act[0] != null && me.act() == act[0]) {
				top[0] = Math.max(top[0], (int) Math.round(me.getY() - o.getY()));
				if (act[0].state().startsWith("RISE") && level.getGameTime() % 5 == 0) {
					trail.append(String.format(java.util.Locale.ROOT, " %.1f,%.1f,%.1f", me.getX() - o.getX(), me.getY() - o.getY(), me.getZ() - o.getZ()));
				}
			}
		});
		wait(test, 2400, () -> act[0] != null && (act[0].leaves() || Director.of(level.getServer()).body() == null), () -> {
			int open = 0;
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, deck, -7), o.offset(7, deck + 3, 7))) {
				var state = level.getBlockState(pos);
				open += state.getBlock() instanceof ShutterBlock && state.getValue(ShutterBlock.OPEN) ? 1 : 0;
			}
			boolean shut = !level.getBlockState(hatch[0]).getValue(TrapDoorBlock.OPEN);
			String state = act[0].state() + ", поднялся на " + top[0] + ", открытых створок " + open + (shut ? ", люк закрыт" : ", люк открыт") + ", ушёл: " + act[0].why() + ", вылезал:" + trail;
			end.run();
			test.assertTrue(top[0] >= deck && open == 0 && shut, state);
			test.succeed();
		});
	}

	private static void wait(GameTestHelper test, int left, java.util.function.BooleanSupplier done, Runnable then) {
		if (done.getAsBoolean() || left <= 0) {
			then.run();
			return;
		}
		test.runAfterDelay(5, () -> wait(test, left - 5, done, then));
	}

	/** Разошлись: встал между ними на виду, а насмотрелись - ушёл ко второму */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1500, batch = "slaviki_between")
	public void standsBetween(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 11);
		yard.place(yard.target, 4, 8, -90);
		yard.place(yard.friend, 47, 8, 90);
		// стена площадки между ними, за ней он и выходит; проём открывает вид
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(22, 1, 0), yard.o.offset(22, 5, 16))) {
			yard.level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
		}
		BetweenAct[] act = {null};
		double[] near = {99};
		yard.each(() -> {
			Intruder me = yard.body();
			if (me != null && act[0] != null && me.act() == act[0]) {
				yard.target.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, me.eyes());
				near[0] = Math.min(near[0], me.distanceTo(yard.target));
			}
		});
		yard.later(60, () -> {
			act[0] = BetweenAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act[0] != null, "нет места между ними");
			String problem = Director.of(yard.level.getServer()).enter(act[0], act[0].stage().add(4, 0, 0), true);
			yard.check(problem == null, problem);
		});
		yard.later(700, () -> {
			yard.check(act[0].fear() > .3f && near[0] > 9, "не показался или подошёл сам: " + act[0].state() + ", ближе всего " + near[0]);
			yard.check(act[0].prey() == yard.friend, "не ушёл ко второму: " + act[0].state());
			yard.end();
			test.succeed();
		});
	}
}
