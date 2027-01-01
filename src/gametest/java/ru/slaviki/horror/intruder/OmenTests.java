package ru.slaviki.horror.intruder;

import java.util.HashSet;
import java.util.Set;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.TrapDoorBlock;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.tests.story.BuildChecks;

/** 1.0: рисунок вечера и знаки, которые появляются без него самого */
public class OmenTests implements FabricGameTest {
	/** Два одинаковых отдыха подряд не бывают, знаки идут по порядку, один и тот же приём подряд почти невозможен */
	@GameTest(template = EMPTY_STRUCTURE)
	public void restsDiffer(GameTestHelper test) {
		Tempo tempo = new Tempo();
		RandomSource random = RandomSource.create(7);
		Tempo.Shape before = tempo.shape();
		Set<Tempo.Shape> met = new HashSet<>();
		for (int i = 0; i < 200; i++) {
			long from = i * 100000L, until = tempo.rest(from, from + 10000, random);
			test.assertTrue(tempo.shape() != before, "два одинаковых отдыха подряд: " + before);
			test.assertTrue(until >= from + 10000 && until <= from + 14000, "отдых стал другой длины: " + (until - from));
			int signs = 0;
			for (long now = from; now < until; now += 20) {
				signs += tempo.sign(now) ? 1 : 0;
			}
			test.assertTrue(signs == tempo.shape().signs.length, tempo.shape() + ": знаков " + signs);
			before = tempo.shape();
			met.add(before);
		}
		test.assertTrue(met.size() == Tempo.Shape.values().length, "бывает не всё: " + met);
		tempo.played(PeekAct.ID);
		test.assertTrue(tempo.pull(PeekAct.ID) < .2 && tempo.pull(FollowAct.ID) >= 1, "повторяется подряд");
		tempo.rest(0, 20 * 60, random);
		for (long now = 0; now < 20 * 90; now++) {
			test.assertTrue(!tempo.sign(now), "знак в коротком отдыхе");
		}
		test.succeed();
	}

	/** На вышке, пока смотрят в потолок: люк приподнят, ставня закрыта. Тому, кто смотрит прямо на люк, ничего не покажут */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_omens")
	public void leavesSigns(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		int deck = 24;
		BlockPos o = BuildChecks.tower(level, 2, deck).origin;
		for (int x = -4; x <= 4; x++) {
			for (int z = -4; z <= 4; z++) {
				level.setChunkForced((o.getX() >> 4) + x, (o.getZ() >> 4) + z, true);
			}
		}
		ServerPlayer inside = test.makeMockServerPlayerInLevel();
		inside.setGameMode(GameType.SURVIVAL);
		inside.setInvulnerable(true);
		inside.moveTo(o.getX() + .5, o.getY() + deck + 1, o.getZ() + .5, 0, -90);
		test.runAfterDelay(60, () -> {
			String bad = null;
			BlockPos hatch = null;
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, deck - 1, -7), o.offset(7, deck + 3, 7))) {
				var state = level.getBlockState(pos);
				if (state.getBlock() instanceof ShutterBlock) {
					level.setBlock(pos, state.setValue(ShutterBlock.OPEN, true), 2);
				} else if (state.getBlock() instanceof HatchBlock) {
					level.setBlock(pos, state.setValue(TrapDoorBlock.OPEN, false).setValue(HatchBlock.AJAR, false), 2);
					hatch = pos.immutable();
				}
			}
			House.Scan scan = new House.Scan(level, o.above(deck + 1));
			while (!scan.tick(1000)) {
				// до конца
			}
			Stage stage = new Stage(level, inside, scan.result(), 1, 0, true, Memory.of(level).person(inside));
			if (hatch == null || !Omens.one(Omens.Kind.HATCH, stage, .5) || !ajar(level, o, deck)) {
				bad = "люк не приподнят";
			} else if (!Omens.one(Omens.Kind.SHUTTER, stage, .5)) {
				bad = "ставня не закрылась";
			} else if (!Omens.one(Omens.Kind.CREAK, stage, .5)) {
				bad = "вышка не скрипнула";
			} else if (!Omens.one(Omens.Kind.CANDLE, stage, .5) || Omens.one(Omens.Kind.CANDLE, stage, .5)) {
				bad = "свеча на полу должна быть одна";
			} else {
				BlockPos.betweenClosedStream(o.offset(-7, deck, -7), o.offset(7, deck + 3, 7)).filter(pos -> level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.CANDLE)).map(BlockPos::immutable).toList()
						.forEach(pos -> level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2));
				for (BlockPos pos : BlockPos.betweenClosed(o.offset(-7, deck - 1, -7), o.offset(7, deck + 3, 7))) {
					if (level.getBlockState(pos).getBlock() instanceof HatchBlock) {
						level.setBlock(pos, level.getBlockState(pos).setValue(HatchBlock.AJAR, false), 2);
					}
				}
				BlockPos beside = BlockPos.betweenClosedStream(hatch.offset(-4, 1, -4), hatch.offset(4, 1, 4)).filter(p -> Sight.standable(level, p) && !scan.result().contains(p) && Math.sqrt(p.distSqr(hatchOf(level, o, deck))) > 2.9)
						.map(BlockPos::immutable).findFirst().orElse(null);
				if (beside != null) {
					inside.moveTo(beside.getX() + .5, beside.getY(), beside.getZ() + .5);
					inside.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, hatchOf(level, o, deck).getCenter());
					if (Sight.looks(inside, hatchOf(level, o, deck).getCenter(), 50) && Omens.one(Omens.Kind.HATCH, stage, .5)) {
						bad = "люк приподнялся на глазах";
					}
				}
			}
			Omens.Later.clear();
			level.getServer().getPlayerList().remove(inside);
			if (bad != null) {
				test.fail(bad);
			}
			test.succeed();
		});
	}

	private static BlockPos hatchOf(ServerLevel level, BlockPos o, int deck) {
		return BlockPos.betweenClosedStream(o.offset(-7, deck - 1, -7), o.offset(7, deck + 3, 7)).filter(p -> level.getBlockState(p).getBlock() instanceof HatchBlock).map(BlockPos::immutable).findFirst().orElse(o);
	}

	private static boolean ajar(ServerLevel level, BlockPos o, int deck) {
		return BlockPos.betweenClosedStream(o.offset(-7, deck - 1, -7), o.offset(7, deck + 3, 7)).anyMatch(p -> level.getBlockState(p).getBlock() instanceof HatchBlock && level.getBlockState(p).getValue(HatchBlock.AJAR));
	}
}
