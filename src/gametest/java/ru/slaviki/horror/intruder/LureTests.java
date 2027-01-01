package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;

/** 1.5.2: живые руки двойника, чем кончается дорога за ним, дела вдали и сюрприз в шкафу */
public class LureTests implements FabricGameTest {
	private static void scene(DoubleTests.Yard yard, java.util.function.Consumer<DoubleAct> then) {
		boolean[] begun = {false};
		for (int wait = 20; wait <= 100; wait += 20) {
			boolean last = wait == 100;
			yard.later(wait, () -> {
				if (!begun[0]) {
					DoubleAct act = yard.begin();
					begun[0] = act != null;
					yard.check(act != null || !last, "сцена не началась");
					if (act != null) {
						then.accept(act);
					}
				}
			});
		}
	}

	/** В темноте достаёт свет, при мобах меч, и только то, что лежит у настоящего */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_hands", timeoutTicks = 300)
	public void handsAreAlive(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 540);
		yard.friend.getInventory().clearContent();
		yard.friend.getInventory().setItem(0, new ItemStack(Items.DIRT));
		yard.friend.getInventory().setItem(3, new ItemStack(Items.LANTERN));
		yard.friend.getInventory().setItem(5, new ItemStack(Items.STONE_SWORD));
		yard.friend.getInventory().selected = 0;
		scene(yard, act -> {
			Intruder body = yard.body();
			yard.check(body.getMainHandItem().is(Items.DIRT), "вышел не с тем, что в руке у друга: " + body.getMainHandItem());
			ItemStack need = Hands.needs(yard.level, body, yard.friend);
			yard.check(need != null && need.is(Items.LANTERN), "в темноте не достал фонарь: " + need);
			var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(yard.level);
			zombie.moveTo(body.position().add(3, 0, 0));
			zombie.setNoAi(true);
			yard.level.addFreshEntity(zombie);
			need = Hands.needs(yard.level, body, yard.friend);
			yard.check(need != null && need.is(Items.STONE_SWORD), "рядом зомби, а меча не достал: " + need);
			zombie.discard();
			body.talks(20);
			yard.check(body.talking(), "говорит, а значка нет");
			yard.later(30, () -> {
				yard.check(!body.talking(), "замолчал, а значок горит");
				yard.end();
				test.succeed();
			});
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_wall", timeoutTicks = 700)
	public void facesTheWall(GameTestHelper test) {
		ends(test, 541, Snare.WALL);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_dark", timeoutTicks = 700)
	public void putsOutTheLight(GameTestHelper test) {
		ends(test, 542, Snare.DARK);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_gone", timeoutTicks = 900)
	public void vanishesAroundTheCorner(GameTestHelper test) {
		ends(test, 543, Snare.GONE);
	}

	/** Каждая ловушка доходит до конца, снимает лицо и пугает */
	private static void ends(GameTestHelper test, int number, Snare how) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, number);
		scene(yard, act -> {
			Intruder body = yard.body();
			Vec3 near = yard.target.position().add(3, 0, 2);
			body.moveTo(near.x, near.y, near.z);
			BlockPos torch = yard.target.blockPosition().offset(0, 0, 3);
			yard.level.setBlock(torch, Blocks.TORCH.defaultBlockState(), 3);
			act.spring(how);
			boolean[] done = {false};
			yard.each(() -> {
				if (!done[0] && (act.leaves() || act.followUp() != null)) {
					done[0] = true;
					yard.check(body.mimic() == null, how + ": ушёл в чужом лице");
					yard.check(act.fear() >= .5f, how + ": не страшно, " + act.fear());
					yard.check(how != Snare.DARK || !yard.level.getBlockState(torch).is(Blocks.TORCH), "огонь не погас");
					yard.level.removeBlock(torch, false);
					yard.end();
					test.succeed();
				}
			});
		});
	}

	/** Дела далеко: ни одно место не ближе 36 блоков к людям, и увиденный издалека он замирает и уходит сам */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_chore", timeoutTicks = 200)
	public void choresStayFar(GameTestHelper test) {
		var player = test.makeMockServerPlayerInLevel();
		Vec3 at = test.absoluteVec(Vec3.atBottomCenterOf(new BlockPos(4, 2, 4)));
		player.moveTo(at.x, at.y, at.z);
		Stage stage = Stage.of(test.getLevel(), player, null, true);
		for (int i = 0; i < 30; i++) {
			ChoreAct act = ChoreAct.plan(stage);
			if (act == null) {
				continue;
			}
			for (ChoreAct.Stop stop : act.stops()) {
				double far = stop.stand().distanceTo(player.position());
				test.assertTrue(far > ChoreAct.MIN - 10, "дело у самых людей: " + far);
			}
		}
		test.getLevel().getServer().getPlayerList().remove(player);
		test.succeed();
	}

	/** Залез в пустой шкаф, ждёт невидимым за закрытыми дверцами, открыли - вышел целиком наружу */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_closet", timeoutTicks = 1400)
	public void waitsInTheCloset(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 544);
		BlockPos base = yard.o.offset(36, 1, 30);
		WardrobeBlock block = (WardrobeBlock) HomeInit.WARDROBES.values().iterator().next();
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				yard.level.setBlock(base.offset(x, y, 0), block.partState(Direction.NORTH, x, y), 3);
			}
		}
		yard.place(yard.friend, 2, 40, 0);
		yard.later(40, () -> {
			WardrobeEntity wardrobe = (WardrobeEntity) yard.level.getBlockEntity(base);
			ClosetAct act = ClosetAct.into(Stage.of(yard.level, yard.target, null, true), wardrobe);
			String problem = Director.of(yard.level.getServer()).enter(act, yard.at(36, 20), true);
			yard.check(problem == null, "не вышел: " + problem);
			Intruder body = yard.body();
			int[] since = {0};
			yard.each(() -> {
				if (act.waits() && since[0]++ == 30) {
					yard.check(body.isInvisible() && wardrobe.hides(), "торчит из шкафа");
					yard.place(yard.target, 37, 27, 0);
					wardrobe.set(0, 1);
				}
				if (since[0] > 0 && !act.waits() && !body.isInvisible()) {
					yard.check(body.distanceTo(yard.target) < 5 && act.fear() > .5f, "открыли, а его нет");
					yard.check(yard.level.noCollision(body), "вышел, но застрял в досках");
					yard.end();
					test.succeed();
					since[0] = -100000;
				}
			});
		});
	}

	/** Столкнули в яму: доигрывает, молчит, берёт лицо смотрящего и вылезает сам */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_pit", timeoutTicks = 1900)
	public void climbsOutOfThePit(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 545);
		scene(yard, act -> {
			Intruder body = yard.body();
			BlockPos hole = yard.o.offset(8, 1, 30);
			for (BlockPos pos : BlockPos.betweenClosed(hole.offset(-3, 0, -3), hole.offset(3, 2, 3))) {
				yard.level.setBlock(pos, pos.getX() == hole.getX() && pos.getZ() == hole.getZ() ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
			}
			body.getNavigation().stop();
			body.moveTo(hole.getX() + .5, hole.getY(), hole.getZ() + .5);
			yard.target.moveTo(hole.getX() + .5, hole.getY() + 3, hole.getZ() + 1.35, 180, 72);
			yard.target.setYHeadRot(180);
			boolean[] seen = {false, false, false};
			yard.later(1550, () -> yard.check(seen[2], "не вылез: в яме " + act.sunk() + ", был " + seen[0] + ", лицо " + seen[1] + ", высота " + (body.getY() - hole.getY()) + ", дно " + body.blockPosition().subtract(hole)
					+ ", ходов " + ru.slaviki.horror.intruder.path.Reach.around(yard.level, body.blockPosition(), 9).size()));
			yard.each(() -> {
				if (seen[2]) {
					return;
				}
				seen[0] |= act.sunk() > 0;
				seen[1] |= yard.target.getUUID().equals(body.mimic());
				if (seen[0] && body.mimic() == null && (act.leaves() || act.followUp() != null)) {
					seen[2] = true;
					yard.check(seen[1], "не примерил лицо того, кто смотрит");
					yard.check(body.getY() > hole.getY() + 1.5 || act.leaves(), "остался на дне");
					for (BlockPos pos : BlockPos.betweenClosed(hole.offset(-3, 0, -3), hole.offset(3, 2, 3))) {
						yard.level.removeBlock(pos, false);
					}
					yard.end();
					test.succeed();
				}
			});
		});
	}

	/** В закрытую шахту он не попадает, в открытую входит только из-под неба */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_mine", timeoutTicks = 1100)
	public void entersMinesOnFoot(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 546);
		yard.later(40, () -> {
			BlockPos o = yard.o.offset(4, 1, 36);
			for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(34, 11, 6))) {
				yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(2, 0, 3), o.offset(33, 1, 3))) {
				yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
			yard.place(yard.target, 7, 39, 90);
			yard.place(yard.friend, 2, 2, 0);
			Director director = Director.of(yard.level.getServer());
			// свет неба пересчитывается не сразу, а при полном прогоне ещё и в очереди: ждём, пока внутри правда стемнеет
			int[] age = {0}, opened = {0};
			yard.each(() -> {
				if (opened[0] < 0 || ++age[0] % 10 != 0) {
					return;
				}
				if (opened[0] == 0) {
					yard.check(age[0] < 600, "внутри так и не стемнело");
					if (Stage.under(yard.level, yard.target.blockPosition())) {
						yard.check(director.mouths(yard.target).isEmpty(), "нашёл вход в глухой штольне");
						long now = yard.level.getGameTime();
						yard.check(Director.homely(yard.level, yard.target) || director.reaches(yard.target, now), "в обычную шахту не приходит вовсе");
						IntruderTestAccess.settle(yard.level, yard.target);
						yard.check(Director.homely(yard.level, yard.target), "не узнал базу под землёй");
						yard.check(!director.reaches(yard.target, now), "лезет на базу без причины");
						yard.check(director.reaches(yard.friend, now), "из-за того, кто в шахте, не идёт и к тому, кто наверху");
						Memory.of(yard.level).person(yard.target).loudAt = now;
						yard.check(director.reaches(yard.target, now), "внизу кричали, а он не слышит");
						var deep = director.burrows(yard.target);
						yard.check(!deep.isEmpty() && deep.stream().allMatch(at -> at.distanceTo(yard.target.position()) > 18), "не нашёл тёмного конца шахты: " + deep);
						Memory.of(yard.level).person(yard.target).loudAt = Long.MIN_VALUE / 2;
						for (int y = 0; y < 2; y++) {
							yard.level.setBlock(o.offset(34, y, 3), Blocks.AIR.defaultBlockState(), 2);
						}
						opened[0] = age[0];
					}
					return;
				}
				var in = director.mouths(yard.target);
				if (in.isEmpty() && age[0] < opened[0] + 300) {
					return;
				}
				yard.check(!in.isEmpty() && in.stream().allMatch(at -> yard.level.canSeeSky(BlockPos.containing(at))), "вход есть, а он его не нашёл: " + in);
				opened[0] = -1;
				for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(34, 11, 6))) {
					yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
				yard.end();
				test.succeed();
			});
		});
	}

	/** Мир, где его прогнали до 1.5.4: возвращается за минуты и тем же охотником. Данные как в мире, где это случилось */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_exile")
	public void exileEndsSoon(GameTestHelper test) {
		var level = test.getLevel();
		long now = level.getGameTime(), day = level.getDayTime();
		level.setDayTime(24000L * 35 + 18000);
		var old = new net.minecraft.nbt.CompoundTag();
		old.putLong("banished", now + 45540);
		old.putFloat("forgot", 34.7f);
		old.putFloat("pace", 1.05f);
		old.putLong("observed", 783500);
		Memory memory = Memory.load(old, level.registryAccess());
		int was = memory.phase(level);
		memory.pardonExile(level);
		test.assertTrue(was < 2, "данные не те: фаза " + was);
		test.assertTrue(memory.gone(level) && memory.late(level) >= -20 * 60 * 3, "вернётся нескоро: " + -memory.late(level) / 20 + " с");
		test.assertTrue(memory.phase(level) >= 3, "вернётся незнакомцем, фаза " + memory.phase(level));
		Memory again = Memory.load(memory.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
		long late = again.late(level);
		again.pardonExile(level);
		test.assertTrue(again.late(level) == late, "сокращает срок дважды");
		again.banish(level);
		test.assertTrue(again.late(level) >= -20 * 60 * 25 && again.phase(level) >= 3, "новое изгнание длиннее 25 минут или стирает память");
		level.setDayTime(day);
		test.succeed();
	}

	/** Спрятался в шкафу у себя дома - он всё равно дома, и домашним трюкам есть к кому прийти */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_lure_inside", timeoutTicks = 200)
	public void closetIsStillHome(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 547);
		BlockPos o = yard.o.offset(6, 1, 24);
		for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 4, 8))) {
			boolean wall = pos.getX() == o.getX() || pos.getX() == o.getX() + 8 || pos.getZ() == o.getZ() || pos.getZ() == o.getZ() + 8 || pos.getY() == o.getY() + 4;
			yard.level.setBlock(pos, wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
		}
		yard.level.setBlock(o.offset(4, 0, 0), Blocks.OAK_DOOR.defaultBlockState(), 3);
		yard.level.setBlock(o.offset(4, 1, 0), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
		yard.level.setBlock(o.offset(0, 1, 4), Blocks.GLASS.defaultBlockState(), 3);
		BlockPos base = o.offset(3, 0, 7);
		WardrobeBlock block = (WardrobeBlock) HomeInit.WARDROBES.values().iterator().next();
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				yard.level.setBlock(base.offset(x, y, 0), block.partState(Direction.NORTH, x, y), 3);
			}
		}
		yard.target.moveTo(base.getX() + .5, base.getY() + .04, base.getZ() + .55, 180, 0);
		yard.later(20, () -> {
			yard.check(ru.slaviki.horror.api.Hiding.of(yard.target) != null, "не спрятался");
			House house = Director.of(yard.level.getServer()).look(yard.target);
			yard.check(house != null, "из шкафа не узнал дома");
			Stage stage = Stage.of(yard.level, yard.target, house, false);
			yard.check(stage.inside(), "в шкафу дома, а числится не дома");
			yard.check(Trick.ALL.stream().anyMatch(t -> t.weight().applyAsDouble(stage) > 0 && !Evening.attacks(t.id())), "спрятавшемуся нечем пугать");
			for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 4, 8))) {
				yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
			yard.end();
			test.succeed();
		});
	}
}
