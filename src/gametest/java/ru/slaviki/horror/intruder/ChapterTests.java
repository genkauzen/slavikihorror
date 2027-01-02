package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Place;

/** Повадки второй главы: дороги, машины, посёлки и память о них. Карта и машина здесь свои: прямая дорога и лодка вместо снегохода */
public class ChapterTests implements FabricGameTest {
	private static final int ROAD = 10;

	/** Площадка с дорогой вдоль z и машиной. Всё чужое возвращает на место сама */
	private static final class Park {
		final DoubleTests.Yard yard;
		final ServerLevel level;
		final Roadbook book;
		final Director director;
		final Evening evening;
		final List<BoundingBox> houses = new ArrayList<>();
		final Wheels.Source wheels = Wheels.source();
		boolean park = true, key = true, deadly;
		double fuel = 30;
		Place place;
		Boat car;

		Park(GameTestHelper test) {
			yard = new DoubleTests.Yard(test, 0);
			level = yard.level;
			book = Roadbook.of(level);
			book.clear();
			director = Director.of(level.getServer());
			director.dismiss();
			director.settle();
			director.quench();
			director.pause(20 * 60 * 30);
			evening = Memory.of(level).evening(level);
			Memory.of(level).provoke(level, Evening.WATCH);      // в охотничью ночь сцены кончались бы погоней
			Ways.use(new Ways.Source() {
				@Override
				public boolean park(double x, double z) {
					return park;
				}

				@Override
				public Ways.Lane lane(double x, double z, double reach) {
					double off = x - yard.at(ROAD, 0).x, along = z - yard.o.getZ();
					if (along < 1 || along > 46 || Math.abs(off) > 2.5 + reach) {
						return null;
					}
					return new Ways.Lane(Atlas.Way.FOREST, "a-b", new Vec3(yard.at(ROAD, 0).x, yard.o.getY() + 1, z), new Vec3(0, 0, 1), Math.abs(off), 2.5);
				}

				@Override
				public Place place(int x, int z) {
					return place;
				}

				@Override
				public List<BoundingBox> houses(Place where) {
					return houses;
				}

				@Override
				public List<BlockPos> speakers(ServerLevel where, Place at) {
					return List.of(yard.o.offset(4, 6, 20));
				}
			});
			Wheels.set(new Wheels.Source() {
				@Override
				public Wheels.Car read(Entity entity) {
					return entity == car ? new Wheels.Car(entity, "buran", 2, false, key, false, false, fuel) : null;
				}

				@Override
				public ItemStack takeKey(Entity entity) {
					key = false;
					return new ItemStack(Items.TRIPWIRE_HOOK);
				}

				@Override
				public void fuel(Entity entity, double litres) {
					fuel = litres;
				}

				@Override
				public boolean deadly(ServerLevel where) {
					return deadly;
				}
			});
		}

		void car(double x, double z) {
			car = new Boat(level, yard.at(x, z).x, yard.o.getY() + 1, yard.at(x, z).z);
			car.setYRot(0);
			level.addFreshEntity(car);
		}

		void check(boolean good, String what) {
			if (!good) {
				free();
			}
			yard.check(good, what);
		}

		private void free() {
			director.settle();
			director.dismiss();
			Ways.use(null);
			Wheels.set(wheels);
			book.clear();
			Memory.of(level).provoke(level, evening);
			if (car != null) {
				car.ejectPassengers();
				car.discard();
			}
			level.getEntitiesOfClass(ItemEntity.class, new AABB(yard.o).inflate(70)).forEach(ItemEntity::discard);
			for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(0, 1, 0), yard.o.offset(47, 7, 47))) {
				if (!level.getBlockState(pos).isAir()) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2 | 16);
				}
			}
		}

		void finish() {
			free();
			yard.end();
			yard.test.succeed();
		}

		Stage stage(boolean force) {
			return Stage.of(level, yard.target, director.home(yard.target), force);
		}

		/** Выйти с готовой сценой от этого места */
		<T extends Act> T enter(T act, Vec3 from) {
			check(act != null, "сцене не нашлось места");
			String problem = director.enter(act, from, true);
			check(problem == null, act.id + " не вышел: " + problem);
			return act;
		}

		boolean plays(Act act) {
			return director.body() != null && director.body().act() == act;
		}

		/** Дом 9x9: окно на юг, дверь на восток, внутри факел и цель */
		void house() {
			BlockPos o = yard.o.offset(6, 1, 12);
			for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(8, 4, 8))) {
				BlockPos in = pos.subtract(o);
				if (in.getX() == 0 || in.getX() == 8 || in.getZ() == 0 || in.getZ() == 8 || in.getY() == 4) {
					level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), 2);
				}
			}
			level.setBlock(o.offset(4, 1, 8), Blocks.GLASS.defaultBlockState(), 2);
			BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
			level.setBlock(o.offset(8, 0, 4), door, 2);
			level.setBlock(o.offset(8, 1, 4), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
			level.setBlock(o.offset(2, 0, 2), Blocks.TORCH.defaultBlockState(), 3);
			yard.place(yard.target, 9, 15, 90);
			yard.place(yard.friend, 9, 17, 90);
		}

		BlockPos door() {
			return yard.o.offset(14, 1, 16);
		}
	}

	/** Три раза за ночь: у обочины, ближе, посреди дороги. Остановились, не глядя на него, - его нет */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_chapter1")
	public void hitchhikerComesThreeTimes(GameTestHelper test) {
		var park = new Park(test);
		park.car(ROAD, 14);
		park.yard.place(park.yard.target, ROAD, 14, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		List<Double> sides = new ArrayList<>();
		park.yard.later(20, () -> {
			park.check(park.yard.target.startRiding(park.car, true), "цель не села");
			park.check(HitchAct.weight(Stage.of(park.level, park.yard.target, null, false)) > 0, "едущего ночью по дороге не ждёт");
			String problem = park.director.play(HitchAct.ID, park.yard.target, true);
			park.check(problem == null, "не вышел: " + problem);
			int[] last = {0};
			park.yard.each(() -> {
				park.yard.target.setYRot(180);
				park.yard.target.setYHeadRot(180);
				if (park.director.body() != null && park.director.body().act() instanceof HitchAct act && act.turn() > last[0]) {
					park.check(act.turn() == last[0] + 1, "перескочил через раз: " + act.turn());
					last[0] = act.turn();
					sides.add(Math.abs(act.stage().x - park.yard.at(ROAD, 0).x));
				} else if (park.director.body() == null && park.director.expects(HitchAct.ID)) {
					park.director.hurry();
				}
				if (sides.size() == 3 && park.director.body() == null) {
					park.check(sides.get(0) > sides.get(1) && sides.get(1) > sides.get(2) && sides.get(2) < .6, "не приближается к полотну: " + sides);
					park.check(!park.director.expects(HitchAct.ID) && park.book.hitch(park.level) == HitchAct.TURNS, "придёт и в четвёртый раз");
					park.check(HitchAct.weight(Stage.of(park.level, park.yard.target, null, false)) == 0, "ночь та же, а он готов начать снова");
					park.finish();
				}
			});
		});
		park.yard.later(880, () -> park.check(false, "появился раз: " + sides.size()));
	}

	/** Садится в пустую машину, руль остаётся у человека, через пятнадцать секунд выходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_chapter2")
	public void passengerRidesAndLeaves(GameTestHelper test) {
		var park = new Park(test);
		park.car(ROAD, 30);
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		float health = park.yard.target.getHealth();
		park.yard.later(20, () -> {
			PassengerAct act = park.enter(PassengerAct.plan(park.stage(true)), park.yard.at(14, 44));
			long[] rides = {0};
			park.yard.each(() -> {
				if (rides[0] == 0) {
					if (act.seated()) {
						Intruder body = park.director.body();
						park.check(body != null && body.getVehicle() == park.car, "сцена идёт, а он не в машине");
						park.yard.place(park.yard.target, ROAD, 28, 0);
						park.check(park.yard.target.startRiding(park.car, true), "человеку не сесть");
						park.check(park.car.getFirstPassenger() == park.yard.target, "руль у него");
						rides[0] = park.level.getGameTime();
					}
					return;
				}
				long gone = park.level.getGameTime() - rides[0];
				boolean in = park.car.getPassengers().stream().anyMatch(Intruder.class::isInstance);
				park.check(in || gone > 20 * 10, "вышел слишком рано, на тике " + gone);
				if (!in) {
					park.check(act.ending().equals("доехал молча"), "вышел иначе: " + act.ending());
					park.check(park.yard.target.getHealth() == health, "тронул водителя");
					park.finish();
				}
			});
		});
		park.yard.later(1180, () -> park.check(false, "не сел или не вышел"));
	}

	/** Вернулись к машине раньше, чем он дошёл: не садится */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, batch = "slaviki_chapter3")
	public void passengerGivesUpWhenTheyReturn(GameTestHelper test) {
		var park = new Park(test);
		park.car(ROAD, 24);
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		park.yard.later(20, () -> {
			PassengerAct act = park.enter(PassengerAct.plan(park.stage(true)), park.yard.at(14, 46));
			park.yard.later(10, () -> park.yard.place(park.yard.target, ROAD, 21, 180));
			park.yard.later(40, () -> {
				park.check(!act.seated() && act.leaves(), "сел при людях");
				park.finish();
			});
		});
	}

	/** Ключ висит на столбе рядом, на виду, и его можно взять. Бак при этом полон */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_chapter4")
	public void keyHangsInSight(GameTestHelper test) {
		var park = new Park(test);
		park.fuel = 8;
		park.car(ROAD, 30);
		for (int y = 1; y < 3; y++) {
			park.level.setBlock(park.yard.o.offset(17, y, 34), Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
		}
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		park.yard.later(20, () -> {
			KeyAct act = park.enter(KeyAct.plan(park.stage(true)), park.yard.at(12, 44));
			park.check(act.hook() != null && act.hook().at().distanceTo(park.yard.at(17, 34)) < 2.5, "столба не заметил: " + act.hook());
			park.yard.each(() -> {
				var keys = park.level.getEntitiesOfClass(ItemEntity.class, new AABB(park.yard.o).inflate(60), item -> item.getItem().is(Items.TRIPWIRE_HOOK));
				if (!keys.isEmpty()) {
					park.check(!park.key && keys.size() == 1 && keys.getFirst().isNoGravity(), "ключей " + keys.size());
					park.check(keys.getFirst().position().distanceTo(act.hook().at()) < .6, "висит не там: " + keys.getFirst().position().subtract(park.yard.at(0, 0)));
					park.check(park.fuel == 8, "ещё и бензин слил");
					park.finish();
				}
			});
		});
		park.yard.later(880, () -> park.check(false, "ключ не повесил"));
	}

	/** Вспугнули с ключом в руке: ключ не пропал */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_chapter5")
	public void keyIsNeverLost(GameTestHelper test) {
		var park = new Park(test);
		park.fuel = 8;
		park.car(ROAD, 30);
		for (int y = 1; y < 3; y++) {
			park.level.setBlock(park.yard.o.offset(17, y, 40), Blocks.SPRUCE_FENCE.defaultBlockState(), 3);
		}
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		park.yard.later(20, () -> {
			park.enter(KeyAct.plan(park.stage(true)), park.yard.at(12, 44));
			boolean[] done = {false};
			park.yard.each(() -> {
				if (!done[0] && !park.key) {
					done[0] = true;
					park.director.dismiss();
					park.yard.later(5, () -> {
						park.check(park.level.getEntitiesOfClass(ItemEntity.class, new AABB(park.yard.o).inflate(60), item -> item.getItem().is(Items.TRIPWIRE_HOOK)).size() == 1, "ключ исчез вместе с ним");
						park.finish();
					});
				}
			});
		});
		park.yard.later(880, () -> park.check(false, "ключ не вынул"));
	}

	/** Ключа в машине нет - сливает половину бака, остаются пятна */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_chapter6")
	public void drainsHalfTheTank(GameTestHelper test) {
		var park = new Park(test);
		park.key = false;
		park.car(ROAD, 30);
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		park.yard.later(20, () -> {
			park.enter(KeyAct.plan(park.stage(true)), park.yard.at(12, 44));
			park.yard.each(() -> {
				if (park.fuel < 30) {
					park.check(park.fuel == 15, "осталось " + park.fuel);
					long spots = BlockPos.betweenClosedStream(park.yard.o.offset(4, 1, 24), park.yard.o.offset(16, 1, 36)).filter(pos -> park.level.getBlockState(pos).is(Props.FUEL_STAIN)).count();
					park.check(spots > 0, "пятна нет");
					park.finish();
				}
			});
		});
		park.yard.later(680, () -> park.check(false, "бак цел"));
	}

	/** Дерево падает не на глазах, поперёк всей дороги; отвал убирает его целиком, топор - в три удара */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_chapter7")
	public void treeBlocksTheRoad(GameTestHelper test) {
		var park = new Park(test);
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		// стена леса, чтобы было где ждать
		BlockPos.betweenClosed(park.yard.o.offset(18, 1, 24), park.yard.o.offset(18, 5, 44)).forEach(pos -> park.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2));
		park.yard.later(20, () -> {
			park.car(ROAD, 4);
			park.yard.target.startRiding(park.car, true);
			Stage stage = park.stage(true);
			BlockadeAct act = BlockadeAct.plan(stage);
			park.enter(act, act == null ? null : act.stage());
			park.yard.later(120, () -> {
				park.check(act.fallen() && park.book.trees.size() == 1, "не упало");
				Roadbook.Tree tree = park.book.trees.getFirst();
				for (int x = ROAD - 2; x <= ROAD + 2; x++) {
					int at = x;
					park.check(tree.blocks().stream().anyMatch(pos -> pos.getX() == park.yard.o.getX() + at && Props.trunk(park.level.getBlockState(pos))), "щель на полосе " + at);
				}
				park.check(park.book.blocked(park.level) && BlockadeAct.weight(stage) == 0, "готов уронить второе");
				BlockPos middle = tree.blocks().get(tree.blocks().size() / 3);
				park.check(!Wheels.plow(park.level, new AABB(middle).move(0, 0, 9)), "отвал достал издалека");
				park.check(Wheels.plow(park.level, new AABB(middle)), "отвал не берёт");
				park.check(tree.blocks().stream().noneMatch(pos -> Props.trunk(park.level.getBlockState(pos))) && !park.book.blocked(park.level), "ствол остался");
				park.finish();
			});
		});
	}

	/** Под снегом пусто - тулуп. Он сам под снегом - встаёт в снегу, когда разгребли, и не раньше */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_chapter8")
	public void someoneIsUnderTheSnow(GameTestHelper test) {
		var park = new Park(test);
		park.car(ROAD, 4);
		park.yard.place(park.yard.target, ROAD, 4, 180);
		park.yard.place(park.yard.friend, 36, 4, 180);
		park.yard.later(20, () -> {
			park.yard.target.startRiding(park.car, true);
			DriftAct act = DriftAct.plan(park.stage(true), true);
			park.enter(act, act == null ? null : act.stage());
			park.yard.later(60, () -> {
				BlockPos head = park.book.drift;
				park.check(head != null && park.level.getBlockState(head).is(Props.SNOW_FIGURE), "заноса нет");
				park.check(park.plays(act) && park.director.body().isInvisible(), "не лёг под снег");
				park.level.getBlockState(head).useWithoutItem(park.level, park.yard.friend, new BlockHitResult(head.getCenter(), Direction.UP, head, false));
				park.check(!park.level.getBlockState(head).is(Props.SNOW_FIGURE) && park.book.drift == null, "не разгребается");
				park.check(!park.level.getEntitiesOfClass(ItemEntity.class, new AABB(head).inflate(3), item -> item.getItem().is(Props.SHEEPSKIN)).isEmpty(), "тулупа нет");
				park.yard.later(5, () -> {
					park.check(park.director.body() != null && !park.director.body().isInvisible() && park.director.body().guise() == Intruder.Guise.SNOW, "не встал");
					park.finish();
				});
			});
		});
	}

	/** Идёт по колее: всегда в ней, не на глазах; обернулись - стоит, где застали */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_chapter9")
	public void followsInTheTrack(GameTestHelper test) {
		var park = new Park(test);
		List<Vec3> trail = new ArrayList<>();
		for (int z = 2; z < 46; z += 2) {
			trail.add(park.yard.at(ROAD, z));
		}
		park.check(TrackAct.back(trail, park.yard.at(ROAD, 46), 20).distanceTo(park.yard.at(ROAD, 26)) < 2.5, "не та точка колеи");
		park.check(TrackAct.back(trail, park.yard.at(ROAD, 46), 90) == null, "колея длиннее, чем наездили");
		park.car(ROAD, 2);
		park.yard.place(park.yard.target, ROAD, 2, 0);
		park.yard.place(park.yard.friend, 36, 46, 0);
		TrackAct[] act = {null};
		park.yard.later(20, () -> {
			park.yard.target.startRiding(park.car, true);
			int[] tick = {0};
			park.yard.each(() -> {
				park.yard.target.setYRot(0);
				park.yard.target.setYHeadRot(0);
				double z = Math.min(46, 2 + ++tick[0] * .25);
				park.car.setPos(park.yard.at(ROAD, z).x, park.car.getY(), park.yard.at(ROAD, z).z);
				Intruder body = park.director.body();
				if (body != null && act[0] != null && park.plays(act[0]) && !act[0].leaves()) {
					park.check(Math.abs(body.getX() - park.yard.at(ROAD, 0).x) < 1.3, "сошёл с колеи");
				}
			});
			park.yard.later(185, () -> {
				act[0] = TrackAct.plan(park.stage(true));
				park.enter(act[0], act[0] == null ? null : act[0].entry());
				park.yard.later(60, () -> {
					park.check(act[0].glimpses() == 0, "водитель не оборачивался, а будто видел");
					park.finish();
				});
			});
		});
	}

	/** Дома впереди гаснут по одному, в последнем загорается и накрыт стол на одного больше. Ушёл - свет вернулся */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1400, batch = "slaviki_chapter10")
	public void windowsGoOutAhead(GameTestHelper test) {
		var park = new Park(test);
		park.place = Place.KEDROVKA;
		List<BlockPos> lamps = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			BlockPos o = park.yard.o.offset(3, 1, 12 + i * 11);
			for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(7, 4, 7))) {
				BlockPos in = pos.subtract(o);
				if (in.getY() == 4 || i == 2 && (in.getX() == 0 || in.getX() == 7 || in.getZ() == 0 || in.getZ() == 7)) {
					park.level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), 2);
				}
			}
			BlockPos lamp = o.offset(4, 3, 4);
			park.level.setBlock(lamp, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, i < 2), 2 | 16);
			lamps.add(lamp);
			park.houses.add(BoundingBox.fromCorners(o, o.offset(7, 4, 7)));
		}
		park.yard.place(park.yard.target, 7, 1, 0);
		park.yard.place(park.yard.friend, 9, 1, 0);
		java.util.function.IntPredicate lit = i -> park.level.getBlockState(lamps.get(i)).getValue(RedstoneLampBlock.LIT);
		park.yard.later(20, () -> {
			WindowsAct act = WindowsAct.plan(park.stage(true));
			park.enter(act, act == null ? null : act.stage());
			boolean[] first = {false, false};
			park.yard.each(() -> {
				if (act.darkened() == 1 && !first[0]) {
					first[0] = true;
					park.check(!lit.test(0) && lit.test(1), "первым погас не ближний");
				}
				if (act.table() != null && !first[1]) {
					first[1] = true;
					park.check(!lit.test(1) && lit.test(2), "в последнем доме не зажёгся свет: " + lit.test(0) + lit.test(1) + lit.test(2) + " стол " + act.table().subtract(lamps.get(2)));
					BlockState mugs = park.level.getBlockState(act.table().above());
					park.check(mugs.getBlock() instanceof MugsBlock && mugs.getValue(MugsBlock.COUNT) == 3, "на столе " + mugs);
					park.director.dismiss();
					park.yard.later(5, () -> {
						park.check(lit.test(0) && lit.test(1), "свет не вернулся");
						park.finish();
					});
				}
			});
		});
		park.yard.later(1380, () -> park.check(false, "стол не накрыт"));
	}

	/** Зовёт всех, кто здесь, и одного лишнего; кто отозвался на чужое имя, тот и нужен */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1400, batch = "slaviki_chapter11")
	public void rollCallHasOneTooMany(GameTestHelper test) {
		var park = new Park(test);
		park.place = Place.YOLOCHKA;
		park.yard.place(park.yard.target, 4, 4, 180);
		park.yard.place(park.yard.friend, 8, 4, 180);
		park.yard.later(20, () -> {
			SpeakerAct act = SpeakerAct.plan(park.stage(true));
			park.enter(act, act == null ? null : act.stage());
			List<String> names = act.names();
			park.check(names.size() == 3 && names.stream().filter(String::isEmpty).count() == 1 && !names.getFirst().isEmpty(), "список: " + names);
			int absent = names.indexOf("") + 1;
			int[] spoke = {0};
			park.yard.each(() -> {
				if (act.called() == absent && ++spoke[0] == 30) {
					Noise.make(park.level, park.yard.friend.position(), park.yard.friend, 30, Noise.Kind.VOICE);
				}
				if (spoke[0] > 30 && !act.ending().isEmpty()) {
					park.check(act.ending().equals("отозвались на чужое имя") && act.prey() == park.yard.friend, "ответа не услышал: " + act.ending());
					park.finish();
				}
			});
		});
		park.yard.later(1380, () -> park.check(false, "не дозвался"));
	}

	/** Поёт под дверью в маске. Открыли и дали хлеб - берёт, кланяется, и до утра сыт */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_chapter12")
	public void carolTakesBread(GameTestHelper test) {
		var park = new Park(test);
		park.house();
		park.yard.later(20, () -> {
			park.check(park.director.look(park.yard.target) != null, "дом не нашёлся");
			CarolAct act = park.enter(CarolAct.plan(park.stage(true)), park.yard.at(20, 40));
			boolean[] open = {false}, fed = {false};
			park.yard.each(() -> {
				Intruder body = park.director.body();
				if (!open[0] && body != null && body.position().distanceTo(act.stage()) < 1.5 && body.onGround()) {
					open[0] = true;
					park.check(body.guise() == Intruder.Guise.HARE, "без маски");
					park.yard.later(30, () -> {
						BlockState door = park.level.getBlockState(park.door());
						((DoorBlock) door.getBlock()).setOpen(null, park.level, door, park.door(), true);
					});
				}
				if (act.waitsTreat() && !fed[0]) {
					fed[0] = true;
					park.check(!act.offered(park.yard.target, new ItemStack(Items.STICK)), "взял палку");
					ItemStack bread = new ItemStack(Items.BREAD, 2);
					park.check(act.offered(park.yard.target, bread) && bread.getCount() == 1, "хлеба не взял");
					park.check(park.book.fed(park.level), "не запомнил");
					park.yard.later(70, () -> {
						park.check(act.leaves() || park.director.body() == null, "остался у двери");
						park.finish();
					});
				}
			});
		});
		park.yard.later(1180, () -> park.check(false, "до угощения не дошло"));
	}

	/** На двери на одного больше. Уголь убавляет; сошлось - этой ночью у этого дома ни охоты, ни дверей */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1000, batch = "slaviki_chapter13")
	public void chalkCountsOneMore(GameTestHelper test) {
		var park = new Park(test);
		park.house();
		Memory.of(park.level).provoke(park.level, Evening.HUNT);
		park.yard.later(20, () -> {
			park.check(park.director.look(park.yard.target) != null, "дом не нашёлся");
			ChalkAct act = park.enter(ChalkAct.plan(park.stage(true)), park.yard.at(20, 40));
			boolean[] done = {false};
			park.yard.each(() -> {
				BlockState mark = park.level.getBlockState(act.mark());
				if (done[0] || !mark.is(Props.CHALK_MARK)) {
					return;
				}
				done[0] = true;
				int people = ChalkBlock.lodgers(park.level, act.mark());
				park.check(people == 2 && mark.getValue(ChalkBlock.COUNT) == people + 1, "написал " + mark.getValue(ChalkBlock.COUNT) + ", людей " + people);
				park.check(!park.book.passes(park.level, park.yard.target), "проходит мимо и без нас");
				park.yard.target.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHARCOAL));
				BlockHitResult hit = new BlockHitResult(act.mark().getCenter(), Direction.EAST, act.mark(), false);
				mark.useItemOn(park.yard.target.getMainHandItem(), park.level, park.yard.target, InteractionHand.MAIN_HAND, hit);
				park.check(park.level.getBlockState(act.mark()).getValue(ChalkBlock.COUNT) == people && park.book.passes(park.level, park.yard.target), "не сошлось");
				var wants = park.director.weights(Memory.of(park.level), park.yard.target, Stage.of(park.level, park.yard.target, park.director.home(park.yard.target), false), park.level.getGameTime());
				park.check(wants.keySet().stream().noneMatch(trick -> Evening.attacks(trick.id()) || Evening.HOUSE.has(trick.id())), "всё равно придёт: " + wants.keySet());
				// стёрли верное число - договора нет
				park.level.getBlockState(act.mark()).useWithoutItem(park.level, park.yard.target, hit);
				park.check(park.level.getBlockState(act.mark()).isAir() && !park.book.passes(park.level, park.yard.target), "стёрли, а он помнит");
				park.finish();
			});
		});
		park.yard.later(980, () -> park.check(false, "не написал"));
	}

	/** Смертельный мороз: весь в инее, медленный, тянет к тёплому окну, и ключей он не трогает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_chapter14")
	public void frostSlowsHim(GameTestHelper test) {
		var park = new Park(test);
		park.house();
		park.yard.later(20, () -> {
			park.check(park.director.look(park.yard.target) != null, "дом не нашёлся");
			Stage stage = Stage.of(park.level, park.yard.target, park.director.home(park.yard.target), false);
			park.check(WarmAct.weight(stage) == 0, "греется и без мороза");
			park.deadly = true;
			park.check(WarmAct.weight(stage) > 2 && CarolAct.weight(stage) == 0, "в мороз ему не до окна");
			park.enter(WarmAct.plan(park.stage(true)), park.yard.at(20, 40));
			Intruder body = park.director.body();
			double usual = body.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
			park.yard.later(30, () -> {
				park.check(body.guise() == Intruder.Guise.RIME && body.getAttributeValue(Attributes.MOVEMENT_SPEED) < usual * .7, "не замёрз: " + body.guise());
				park.deadly = false;
				park.yard.later(30, () -> {
					park.check(body.isRemoved() || body.guise() == Intruder.Guise.NONE && body.getAttributeValue(Attributes.MOVEMENT_SPEED) > usual * .9, "не оттаял");
					park.finish();
				});
			});
		});
	}

	/** Вне парка и на базе сцен главы нет, в парке их две за ночь, остальное остаётся старым */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_chapter15")
	public void twoScenesANight(GameTestHelper test) {
		var park = new Park(test);
		park.car(ROAD, 20);
		park.yard.place(park.yard.target, ROAD, 20, 0);
		park.yard.later(20, () -> {
			park.yard.target.startRiding(park.car, true);
			Memory memory = Memory.of(park.level);
			memory.provoke(park.level, Evening.WATCH);
			java.util.function.BooleanSupplier any = () -> park.director.weights(memory, park.yard.target, new Stage(park.level, park.yard.target, null, 3, 0, false, memory.person(park.yard.target)), park.level.getGameTime())
					.keySet().stream().anyMatch(trick -> Trick.chapter(trick.id()));
			park.check(any.getAsBoolean(), "в парке их нет");
			park.park = false;
			park.check(!any.getAsBoolean(), "сцены главы на базе");
			park.park = true;
			park.book.played(park.level);
			park.check(any.getAsBoolean(), "хватило и одной");
			park.book.played(park.level);
			park.check(!any.getAsBoolean() && park.book.scenes(park.level) == Roadbook.MOST, "третья за ночь");
			long was = park.level.getDayTime();
			park.level.setDayTime(was + 24000);
			park.check(any.getAsBoolean(), "новой ночью тоже молчит");
			park.level.setDayTime(was);
			park.finish();
		});
	}

	/** Дорога становится привычкой через неделю и три поездки, второй дом - через десять минут ночёвок; всё переживает запись */
	@GameTest(template = EMPTY_STRUCTURE)
	public void remembersRoadsAndTheSecondHome(GameTestHelper test) {
		Roadbook book = new Roadbook();
		UUID who = UUID.randomUUID();
		book.drove(who, "kedrovka-most", 40);
		book.drove(who, "kedrovka-most", 42);
		test.assertTrue(!book.habit(who, "kedrovka-most", 48), "двух поездок хватило");
		book.drove(who, "kedrovka-most", 45);
		test.assertTrue(!book.habit(who, "kedrovka-most", 46), "недели ещё не прошло");
		test.assertTrue(book.habit(who, "kedrovka-most", 47) && !book.habit(who, "most-zaryansk", 47) && !book.habit(UUID.randomUUID(), "kedrovka-most", 47), "не запомнил дорогу");
		test.assertTrue(!book.habit(who, "kedrovka-most", 70), "помнит брошенную дорогу");
		book.driver(who).drove.put("buran", 12);
		for (int i = 0; i < Roadbook.SETTLED; i++) {
			test.assertTrue(book.second() == null, "второй дом с " + i + " раз");
			book.sleeps(new BlockPos(480 + i % 3, 70, 620), 40);
		}
		test.assertTrue(book.second() != null && book.second().closerThan(new BlockPos(480, 70, 620), 4), "дом не там: " + book.second());
		book.trees.add(new Roadbook.Tree(41, List.of(new BlockPos(1, 2, 3), new BlockPos(2, 2, 3))));
		book.drift = new BlockPos(5, 6, 7);
		book.chalk = new BlockPos(8, 9, 10);
		Roadbook copy = Roadbook.load(book.save(new net.minecraft.nbt.CompoundTag(), test.getLevel().registryAccess()), test.getLevel().registryAccess());
		test.assertTrue(copy.habit(who, "kedrovka-most", 47) && copy.driver(who).wheel() == 12 && book.second().equals(copy.second()), "дороги не пережили запись");
		test.assertTrue(copy.trees.equals(book.trees) && copy.drift.equals(book.drift) && copy.chalk.equals(book.chalk), "дерево, занос или мел не пережили запись");
		test.succeed();
	}
}
