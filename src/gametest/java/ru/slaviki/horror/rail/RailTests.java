package ru.slaviki.horror.rail;

import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.build.Builds;
import ru.slaviki.horror.story.build.Plan;
import ru.slaviki.horror.two.GhostTrain;

/** Автотесты поезда: постановка и снятие целиком, стены, проход через открытую дверь, сохранение дверей, кабина и SiteKit. */
@SuppressWarnings("removal")
public class RailTests implements FabricGameTest {
	private static final String BATCH = "slaviki_rail";

	private static BlockPos clearCenter(GameTestHelper test) {
		return test.absolutePos(new BlockPos(10, 2, 10));
	}

	/** 1. Каждый тип вагона ставится целиком и снимается целиком по любому блоку корпуса. */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void carPlacesAndRemovesWhole(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = clearCenter(test);
		for (CarKind kind : CarKind.values()) {
			test.assertTrue(Rail.place(level, rail, kind, Direction.WEST), "Не поставился " + kind.id);
			BlockPos anchorPos = rail.above(4);
			test.assertTrue(level.getBlockState(anchorPos).is(RailInit.CAR_ANCHOR), "Нет якоря у " + kind.id);
			test.assertTrue(level.getBlockEntity(anchorPos) instanceof CarAnchorEntity be && be.kind() == kind, "Не тот вид якоря: " + kind.id);
			for (CarKind.Cell cell : kind.cells()) {
				BlockPos p = CarKind.world(rail, Direction.WEST, cell.along(), cell.up(), cell.across());
				test.assertTrue(level.getBlockState(p).is(RailInit.HULL), "Пропущен блок корпуса " + kind.id + " в " + p);
			}
			// снимаем по первому же блоку корпуса, а не по якорю
			CarKind.Cell sample = kind.cells().getFirst();
			BlockPos samplePos = CarKind.world(rail, Direction.WEST, sample.along(), sample.up(), sample.across());
			test.assertTrue(Rail.remove(level, samplePos), "Не снялся " + kind.id);
			test.assertTrue(level.getBlockState(anchorPos).isAir(), "Остался якорь у " + kind.id);
			for (CarKind.Cell cell : kind.cells()) {
				BlockPos p = CarKind.world(rail, Direction.WEST, cell.along(), cell.up(), cell.across());
				test.assertTrue(level.getBlockState(p).isAir(), "Остался блок корпуса " + kind.id + " в " + p);
			}
		}
		test.succeed();
	}

	/** 2. Сквозь наружные стены вагона не пройти, а по внутреннему проходу проходит игрок в полный рост (1.8 блока). */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void wallsBlockAndAisleIsPassable(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = clearCenter(test);
		Rail.place(level, rail, CarKind.COACH, Direction.WEST);
		try {
			// в проходе по центру вагона (across = 0) от пола (y = 1.875) вверх на 1.8 блока свободно
			BlockPos aisleCell = CarKind.world(rail, Direction.WEST, 0, 2, 0);
			AABB playerInAisle = new AABB(
					aisleCell.getX() + 0.2, rail.getY() + 1.9, aisleCell.getZ() + 0.2,
					aisleCell.getX() + 0.8, rail.getY() + 3.7, aisleCell.getZ() + 0.8);
			test.assertTrue(level.noCollision(playerInAisle), "Игрок в полный рост не помещается в проходе плацкарта");

			// на границе наружной стены (across = +1, южный борт z = rail.z + 2) столкновение есть
			BlockPos wallCell = CarKind.world(rail, Direction.WEST, 0, 2, 1);
			AABB throughWall = new AABB(
					wallCell.getX() + 0.2, rail.getY() + 2.0, wallCell.getZ() + 0.7,
					wallCell.getX() + 0.8, rail.getY() + 3.6, wallCell.getZ() + 1.3);
			test.assertTrue(!level.noCollision(throughWall), "Игрок прошёл сквозь наружную стену вагона");
		} finally {
			Rail.remove(level, rail.above(4));
		}
		test.succeed();
	}

	/** 3. Закрытая дверь (и тамбурная, и сдвижная купе) не пускает, после open(true) пропускает, после open(false) снова держит. */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void openDoorAllowsPassage(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = clearCenter(test);
		Rail.place(level, rail, CarKind.COMPARTMENT, Direction.WEST);
		try {
			List<Rail.Door> doors = Rail.doors(level, rail);
			test.assertTrue(doors.size() == CarKind.COMPARTMENT.doors().size(), "Неверное число дверей: " + doors.size());

			Rail.Door swing = doors.stream().filter(d -> !d.sliding()).findFirst().orElseThrow();
			Rail.Door slide = doors.stream().filter(Rail.Door::sliding).findFirst().orElseThrow();

			for (Rail.Door door : List.of(swing, slide)) {
				BlockPos p = door.pos();
				AABB pass = new AABB(p.getX() + 0.1, p.getY() + 0.05, p.getZ() + 0.1, p.getX() + 0.9, p.getY() + 1.85, p.getZ() + 0.9);
				test.assertTrue(!door.open(), "Дверь открыта изначально: " + door.name());
				test.assertTrue(!level.noCollision(pass), "Закрытая дверь не блокирует проход: " + door.name());

				door.open(true);
				test.assertTrue(door.open(), "Дверь не открылась: " + door.name());
				test.assertTrue(level.noCollision(pass), "Открытая дверь всё ещё мешает пройти: " + door.name());

				door.open(false);
				test.assertTrue(!door.open(), "Дверь не закрылась: " + door.name());
				test.assertTrue(!level.noCollision(pass), "Закрытая снова дверь не блокирует проход: " + door.name());
			}
		} finally {
			Rail.remove(level, rail.above(4));
		}
		test.succeed();
	}

	/** 4. Состояние открытых и закрытых дверей переживает сохранение и загрузку NBT. */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void doorStateSurvivesSave(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = clearCenter(test);
		Rail.place(level, rail, CarKind.COMPARTMENT, Direction.WEST);
		try {
			List<Rail.Door> doors = Rail.doors(level, rail);
			doors.get(0).open(true);
			Rail.Door sliding = doors.stream().filter(Rail.Door::sliding).findFirst().orElseThrow();
			sliding.open(true);

			BlockPos anchorPos = rail.above(4);
			BlockState state = level.getBlockState(anchorPos);
			CarAnchorEntity before = (CarAnchorEntity) level.getBlockEntity(anchorPos);
			test.assertTrue(before != null, "Нет CarAnchorEntity");
			CompoundTag saved = before.saveWithFullMetadata(level.registryAccess());

			BlockEntity reloaded = BlockEntity.loadStatic(anchorPos, state, saved, level.registryAccess());
			test.assertTrue(reloaded instanceof CarAnchorEntity, "Не восстановился CarAnchorEntity");
			CarAnchorEntity after = (CarAnchorEntity) reloaded;
			for (int i = 0; i < CarKind.COMPARTMENT.doors().size(); i++) {
				test.assertTrue(after.doorOpen(i) == before.doorOpen(i), "Состояние двери " + i + " изменилось после сохранения");
			}
		} finally {
			Rail.remove(level, rail.above(4));
		}
		test.succeed();
	}

	/** 5. Тепловоз: прожектор ставит и убирает блок света, рычаги переключаются; GhostTrain создаётся, едет и убирается. */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void locoControlsAndGhostTrain(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = clearCenter(test);
		Rail.place(level, rail, CarKind.LOCO, Direction.WEST);
		try {
			CarAnchorEntity loco = (CarAnchorEntity) level.getBlockEntity(rail.above(4));
			test.assertTrue(loco != null, "Нет якоря тепловоза");
			BlockPos lampPos = CarKind.world(rail, Direction.WEST, CarKind.LOCO.half, 3, 0);
			test.assertTrue(!loco.headlight(), "Фара включена сама");
			loco.toggleHeadlight(null);
			test.assertTrue(loco.headlight() && level.getBlockState(lampPos).is(Blocks.LIGHT), "Фара не поставила блок света");
			loco.toggleHeadlight(null);
			test.assertTrue(!loco.headlight() && level.getBlockState(lampPos).isAir(), "Фара не убрала блок света");
			int beforeLever = loco.throttle();
			loco.cycleLevers(null);
			test.assertTrue(loco.throttle() != beforeLever, "Рычаг контроллера не сдвинулся");

			GhostTrain ghost = GhostTrain.put(level, Vec3.atBottomCenterOf(rail));
			ghost.move(Vec3.atBottomCenterOf(rail.west(4)));
			ghost.remove();
		} finally {
			Rail.remove(level, rail.above(4));
		}
		test.succeed();
	}

	/** 6. Чертёж site_train ставит 6 вагонов (loco, 2 coach, compartment, luggage, tank) и сохраняет метки wagon, start, coupe1. */
	@GameTest(template = EMPTY_STRUCTURE, batch = BATCH)
	public void siteTrainKeepsMarksAndSixCars(GameTestHelper test) {
		Plan plan = Builds.make("site_train", 0, 0, 1L, (x, z) -> 0);
		test.assertTrue(plan.marks.containsKey("wagon"), "Пропала метка wagon");
		test.assertTrue(plan.marks.containsKey("start"), "Пропала метка start");
		test.assertTrue(plan.marks.containsKey("coupe1"), "Пропала метка coupe1 для дела Полустанок");
		long anchors = plan.blocks.values().stream().filter(s -> s.is(RailInit.CAR_ANCHOR)).count();
		test.assertTrue(anchors == 6, "Ждали 6 вагонов на станции, а в чертеже: " + anchors);
		test.succeed();
	}
}
