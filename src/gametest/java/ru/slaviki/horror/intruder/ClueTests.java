package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.path.Reach;

/** 1.0: двойник приходит и в дом, из-за дерева выглядывает тот, кто там уже стоял */
public class ClueTests implements FabricGameTest {
	/** Дом вокруг цели; door - есть ли деревянная дверь */
	private static void house(DoubleTests.Yard yard, boolean door) {
		BlockPos o = yard.o.offset(6, 1, 12);
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 4, 8))) {
			BlockPos in = pos.subtract(o);
			boolean wall = in.getX() == 0 || in.getX() == 8 || in.getZ() == 0 || in.getZ() == 8 || in.getY() == 4;
			yard.level.setBlock(pos, (wall ? Blocks.OAK_PLANKS : Blocks.AIR).defaultBlockState(), 2);
		}
		if (door) {
			var state = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
			yard.level.setBlock(o.offset(4, 0, 8), state, 2);
			yard.level.setBlock(o.offset(4, 1, 8), state.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
		}
	}

	/** Друг ушёл, человек один в доме: двойник входит в дверь, как живой */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_clue_door")
	public void doubleComesIn(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 8);
		house(yard, true);
		boolean[] done = {false};
		for (int wait = 40; wait <= 160; wait += 40) {
			boolean last = wait == 160;
			yard.later(wait, () -> {
				if (done[0]) {
					return;
				}
				DoubleAct act = yard.begin();
				yard.check(act != null || !last, "не нашёл дороги к человеку в доме");
				if (act == null) {
					return;
				}
				done[0] = true;
				act.leadsAt = 100000;
				yard.check(!Sight.anyoneSees(yard.level, yard.body().position()), "появился на глазах");
				yard.later(600, () -> {
					yard.check(yard.body() != null && yard.friend.getUUID().equals(yard.body().mimic()), "нет чужого лица");
					yard.check(yard.body().distanceTo(yard.target) < 7, "не вошёл в дом; " + act.state() + ", " + act.why());
					yard.end();
					test.succeed();
				});
			});
		}
	}

	/** Повторы для приёмки: число лежит в repeat.txt, см. DoubleTests.repeats */
	@net.minecraft.gametest.framework.GameTestGenerator
	public java.util.Collection<net.minecraft.gametest.framework.TestFunction> repeats() {
		return DoubleTests.times("cluetests.repeat.door", 1300, this::doubleComesIn);
	}

	/** Глухая коробка: дороги нет, и он честно не появляется */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_clue_box")
	public void noWayNoDouble(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 9);
		house(yard, false);
		yard.later(20, () -> {
			var spots = Reach.around(yard.level, yard.target.blockPosition(), 90);
			yard.check(!spots.isEmpty() && spots.size() <= 49, "волна прошла сквозь стену: " + spots.size());
			yard.check(DoubleAct.plan(Stage.of(yard.level, yard.target, null, true)) == null, "собрался пройти сквозь стену");
			yard.end();
			test.succeed();
		});
	}

	/** Он уже за стволом. Заметили - и через секунду за деревом никого */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_clue_peek")
	public void peekLeavesNobody(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 10);
		yard.place(yard.target, 8, 40, -90);
		yard.place(yard.friend, 6, 40, 90);
		for (int y = 1; y < 8; y++) {
			yard.level.setBlock(yard.o.offset(20, y, 40), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
		}
		boolean[] state = new boolean[2];
		int[] whole = {0};
		PeekAct[] act = {null};
		yard.each(() -> {
			Intruder me = yard.body();
			if (act[0] == null || me == null) {
				if (act[0] != null && !state[0]) {
					state[0] = true;
					yard.check(act[0].fear() > 0, "ушёл, хотя его видели, без испуга");
					yard.check(whole[0] < 3, "показался целиком: тиков " + whole[0]);
					yard.end();
					test.succeed();
				}
				return;
			}
			// видны и голова, и ноги сразу - значит, вышел из-за ствола
			Vec3 eye = yard.target.getEyePosition();
			if (Sight.clear(yard.level, eye, me.position().add(0, .4, 0), 1) && Sight.clear(yard.level, eye, me.position().add(0, 1.6, 0), 1)) {
				whole[0]++;
			}
			yard.check(!act[0].leaves(), "побежал вместо того, чтобы пропасть");
		});
		for (int wait = 40; wait <= 160; wait += 40) {
			boolean last = wait == 160;
			yard.later(wait, () -> {
				if (act[0] != null) {
					return;
				}
				// ствол во дворе один, а ищет он наугад: в лесу найдёт сразу, здесь может промахнуться
				PeekAct plan = null;
				for (int i = 0; i < 40 && plan == null; i++) {
					plan = PeekAct.plan(yard.level, yard.target, false);
				}
				String problem = plan == null ? "нет дерева" : Director.of(yard.level.getServer()).enter(plan, plan.entry(), true);
				yard.check(problem == null || !last, "не вышел: " + problem);
				if (problem == null) {
					act[0] = plan;
					yard.check(yard.body().distanceTo(yard.target) < 16, "стоит не за деревом");
				}
			});
		}
	}

	/** Счётчик листвы и травы по лучу */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80, batch = "slaviki_stealth_foliage")
	public void foliageCountsAndReducesSight(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 520);
		BlockPos base = yard.o.offset(10, 2, 16);
		yard.level.setBlock(base.offset(2, 0, 0), Blocks.OAK_LEAVES.defaultBlockState(), 2);
		yard.level.setBlock(base.offset(4, 0, 0), Blocks.SHORT_GRASS.defaultBlockState(), 2);
		yard.level.setBlock(base.offset(6, 0, 0), Blocks.POPPY.defaultBlockState(), 2);
		yard.level.setBlock(base.offset(8, 0, 0), Blocks.SWEET_BERRY_BUSH.defaultBlockState(), 2);
		yard.later(5, () -> {
			yard.check(Sight.isFoliage(Blocks.OAK_LEAVES.defaultBlockState()), "листва не считается укрытием");
			yard.check(Sight.isFoliage(Blocks.SHORT_GRASS.defaultBlockState()), "трава не считается укрытием");
			yard.check(Sight.isFoliage(Blocks.POPPY.defaultBlockState()), "цветок не считается укрытием");
			yard.check(Sight.isFoliage(Blocks.SWEET_BERRY_BUSH.defaultBlockState()), "куст не считается укрытием");
			yard.check(!Sight.isFoliage(Blocks.STONE.defaultBlockState()), "камень посчитался листвой");
			int count = Sight.foliage(yard.level, Vec3.atCenterOf(base), Vec3.atCenterOf(base.offset(10, 0, 0)));
			yard.check(count == 4, "ожидалось 4 блока растительности, получено " + count);
			yard.end();
			test.succeed();
		});
	}

	/** Ползком и без движения в тёмной листве дальность взгляда падает до 3.5..5.0 блоков */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80, batch = "slaviki_stealth_crawl")
	public void crawlFoliageStealthRange(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 521);
		yard.place(yard.target, 10, 16, 0);
		BlockPos feet = yard.target.blockPosition();
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				yard.level.setBlock(feet.offset(dx, 3, dz), Blocks.STONE.defaultBlockState(), 2);
			}
		}
		yard.later(5, () -> {
			yard.target.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			yard.target.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			yard.target.setDeltaMovement(Vec3.ZERO);
			yard.target.setPose(Pose.STANDING);
			double openStanding = Senses.range(yard.level, yard.target);

			yard.level.setBlock(feet, Blocks.OAK_LEAVES.defaultBlockState(), 2);
			double leavesStanding = Senses.range(yard.level, yard.target);
			yard.check(leavesStanding < openStanding, "листва не уменьшила дальность: " + leavesStanding + " vs " + openStanding);

			yard.target.setPose(Pose.SWIMMING);
			double crawlLeaves = Senses.range(yard.level, yard.target);
			yard.check(crawlLeaves >= 3.5 && crawlLeaves <= 5.0, "ожидалась дальность 3.5..5.0, получено " + crawlLeaves);

			yard.target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TORCH));
			yard.check(Senses.range(yard.level, yard.target) > 50, "факел в листве не выдал игрока");
			yard.end();
			test.succeed();
		});
	}

	/** Ручной запуск uncanny отмечает ближайшего зомби для зрителя */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 80, batch = "slaviki_uncanny")
	public void uncannyVeilAndTrigger(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 522);
		UncannyCam.clear();
		BlockPos camPos = yard.o.offset(12, 3, 16);
		Zombie zombie = EntityType.ZOMBIE.create(yard.level);
		yard.check(zombie != null, "не создался зомби");
		zombie.moveTo(yard.o.getX() + 18.5, yard.o.getY() + 1, yard.o.getZ() + 16.5, 0, 0);
		yard.level.addFreshEntity(zombie);
		yard.later(5, () -> {
			boolean started = UncannyCam.trigger(yard.target, camPos);
			yard.check(started && UncannyCam.active(), "uncanny не запустился");
			yard.check(Veils.has(yard.target, Veils.Kind.UNCANNY, zombie), "нет маски UNCANNY для зрителя");
			UncannyCam.clear();
			Veils.forget(yard.level, zombie);
			zombie.discard();
			yard.end();
			test.succeed();
		});
	}
}
