package ru.slaviki.tests.story;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.ShutterBlock;

/** Правила вышки: мостик в два свободных блока, перила из люков, окна в два блока со ставнями */
final class Gallery {
	private Gallery() {
	}

	static List<String> check(Site site, String name) {
		List<String> bad = new ArrayList<>();
		int deck = site.piece.size;
		for (Direction local : Direction.Plane.HORIZONTAL) {
			Direction side = site.piece.turn.rotate(local);
			Direction along = local.getClockWise();
			for (int i = -6; i <= 6; i++) {
				for (int far = 5; far <= 6; far++) {
					BlockPos at = at(site, local, along, far, i, deck);
					BlockState floor = site.level.getBlockState(at);
					// последняя ступень лестницы лежит в самом настиле
					if (!(floor.getBlock() instanceof HatchBlock) && !(floor.getBlock() instanceof net.minecraft.world.level.block.StairBlock) && !floor.isFaceSturdy(site.level, at, Direction.UP)) {
						bad.add(name + ": дыра в мостике " + local + " " + i + "/" + far);
					}
					for (int up = 1; up <= 2; up++) {
						BlockState state = site.level.getBlockState(at.above(up));
						if (!(state.getBlock() instanceof ShutterBlock) && !state.getCollisionShape(site.level, at.above(up)).isEmpty()) {
							bad.add(name + ": мостик занят " + local + " " + i + "/" + far + " " + state.getBlock());
						}
					}
				}
				BlockPos rail = at(site, local, along, 7, i, deck).above();
				BlockState state = site.level.getBlockState(rail);
				VoxelShape shape = state.getCollisionShape(site.level, rail);
				if (!(state.getBlock() instanceof TrapDoorBlock) || !state.getValue(TrapDoorBlock.OPEN) || state.getValue(TrapDoorBlock.FACING) != side
						|| shape.max(Direction.Axis.Y) < 1) {
					bad.add(name + ": нет перил " + local + " " + i + " " + state);
				} else if ((shape.bounds().getCenter().x - .5) * side.getStepX() + (shape.bounds().getCenter().z - .5) * side.getStepZ() >= 0) {
					bad.add(name + ": перила не прижаты к проходу " + local + " " + i);
				}
			}
			// окна: где в стене стекло, оно в два блока и за каждым ставня лицом наружу
			int panes = 0;
			for (int i = -3; i <= 3; i++) {
				BlockPos low = at(site, local, along, 4, i, deck).above(2);
				if (site.level.getBlockState(low).is(net.minecraft.world.level.block.Blocks.GLASS_PANE)) {
					for (BlockPos pane : new BlockPos[]{low, low.above()}) {
						BlockState shutter = site.level.getBlockState(pane.relative(side));
						if (!site.level.getBlockState(pane).is(net.minecraft.world.level.block.Blocks.GLASS_PANE)
								|| !(shutter.getBlock() instanceof ShutterBlock) || shutter.getValue(ShutterBlock.FACING) != side) {
							bad.add(name + ": окно " + local + " " + i + " не в два блока или без ставни");
						}
					}
					panes++;
				}
			}
			// на западе дверь с простенком, остальные стены стеклянные от угла до угла
			if (panes != (local == Direction.WEST ? 3 : 7)) {
				bad.add(name + ": стекла на " + local + " только " + panes);
			}
		}
		return bad;
	}

	/** Клетка настила: far от середины в сторону out, i вдоль стены */
	private static BlockPos at(Site site, Direction out, Direction along, int far, int i, int deck) {
		return new BlockPos(out.getStepX() * far + along.getStepX() * i, deck, out.getStepZ() * far + along.getStepZ() * i)
				.rotate(site.piece.turn).offset(site.piece.origin);
	}
}
