package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.GearState;
import ru.slaviki.horror.gear.Tablets;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.gear.Watch;

/** Камеру съедают: до захвата её можно спасти, после захвата исход один, и железо выпадает ровно один раз */
public class CameraFeastTests implements FabricGameTest {
	private static int yards = 300;

	/** Три камеры в ряд вплотную друг к другу, ест он среднюю. Хозяин далеко за стеной */
	private static final class Scene {
		final DoubleTests.Yard yard;
		final TripodEntity[] cams = new TripodEntity[3];
		final ItemStack tablet;
		final GearState.Tablet data;
		final BlockPos pos;
		SmashAct act;
		/** Самый длинный шаг тела за тик: телепортов быть не должно */
		double leap;
		private Vec3 was;
		private boolean done;

		Scene(GameTestHelper test) {
			yard = new DoubleTests.Yard(test, yards++);
			yard.place(yard.friend, 44, 44, 0);
			tablet = new ItemStack(Things.TABLET);
			yard.target.setItemInHand(InteractionHand.MAIN_HAND, tablet);
			for (int i = 0; i < 3; i++) {
				cams[i] = camera(BlockPos.containing(yard.at(33 + i, 20)), 0);
				Tablets.link(yard.target, tablet, cams[i]);
			}
			pos = cams[1].getBlockPos();
			data = Tablets.of(yard.target, tablet);
			yard.later(12, this::sweep);
			yard.each(() -> {
				Intruder me = yard.body();
				if (me != null && was != null) {
					leap = Math.max(leap, me.position().distanceTo(was));
				}
				was = me == null ? null : me.position();
			});
		}

		TripodEntity camera(BlockPos at, float yaw) {
			yard.level.setBlockAndUpdate(at, Things.TRIPOD.defaultBlockState());
			TripodEntity camera = (TripodEntity) yard.level.getBlockEntity(at);
			camera.setCharge(TripodEntity.CAPACITY);
			camera.turn(yaw);
			return camera;
		}

		/** Выйти на сцену в точке площадки */
		void begin(double x, double z, Runnable then) {
			boolean[] begun = {false};
			for (int wait = 20; wait <= 100; wait += 20) {
				boolean last = wait == 100;
				yard.later(wait, () -> {
					if (begun[0]) {
						return;
					}
					SmashAct next = new SmashAct(yard.level, yard.target, pos);
					yard.check(next.stage() != null, "негде встать");
					String problem = Director.of(yard.level.getServer()).enter(next, yard.at(x, z), true);
					yard.check(problem == null || !last, "не вышел: " + problem);
					if (problem == null) {
						begun[0] = true;
						act = next;
						then.run();
					}
				});
			}
		}

		int age() {
			return yard.body() == null ? -1 : (int) yard.body().feastAge(0);
		}

		/** Выполнить один раз, когда сцена дойдёт до этого тика */
		void when(int tick, Runnable run) {
			boolean[] ran = {false};
			yard.each(() -> {
				if (!ran[0] && !done && age() >= tick) {
					ran[0] = true;
					run.run();
				}
			});
		}

		int items(Item item) {
			return yard.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(8), e -> e.getItem().is(item)).stream().mapToInt(e -> e.getItem().getCount()).sum();
		}

		boolean linked(TripodEntity camera) {
			return data.cams.stream().anyMatch(cam -> cam.pos.equals(camera.where()));
		}

		boolean stands(TripodEntity camera) {
			return yard.level.getBlockEntity(camera.getBlockPos()) == camera && !camera.headless();
		}

		/** Камера съедена: штатива нет, канала нет, железо одно, а соседние стоят и показывают */
		void eaten(String when) {
			yard.check(!yard.level.getBlockState(pos).is(Things.TRIPOD), when + ": ноги штатива остались");
			yard.check(!linked(cams[1]), when + ": канал съеденной камеры жив");
			yard.check(items(Items.IRON_NUGGET) == 4, when + ": железа " + items(Items.IRON_NUGGET));
			yard.check(items(Things.CAMERA_ITEM) == 0, when + ": камера выпала предметом");
			neighbours(when);
		}

		/** Мир живёт между прогонами: железо от прошлого раза считать нельзя */
		private void sweep() {
			yard.level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(12)).forEach(net.minecraft.world.entity.Entity::discard);
		}

		void neighbours(String when) {
			yard.check(stands(cams[0]) && stands(cams[2]) && linked(cams[0]) && linked(cams[2]), when + ": пострадала соседняя камера");
		}

		void end() {
			done = true;
			Watch.close(yard.target);
			Watch.close(yard.friend);
			Director.of(yard.level.getServer()).dismiss();
			if (act != null) {
				act.undo();
			}
			sweep();
			yard.end();
			yard.test.succeed();
		}
	}

	private static TestFunction test(String name, int ticks, Consumer<GameTestHelper> run) {
		return new TestFunction("slaviki_feast_" + name, "feasttests." + name, EMPTY_STRUCTURE, Rotation.NONE, ticks, 0, true, run);
	}

	/** Чем мешают */
	private enum Harm {
		NEAR, HIT, BATTERY, BREAK, QUIT, GONE;

		void on(Scene s) {
			Intruder me = s.yard.body();
			switch (this) {
				case NEAR -> s.yard.friend.moveTo(me.getX(), me.getY(), me.getZ() + 2.2);
				case HIT -> me.hurt(s.yard.level.damageSources().playerAttack(s.yard.friend), 4);
				case BATTERY -> s.cams[1].setCharge(0);
				case BREAK -> s.yard.level.destroyBlock(s.pos, true);
				case QUIT -> s.yard.level.getServer().getPlayerList().remove(s.yard.target);
				case GONE -> Director.of(s.yard.level.getServer()).dismiss();
			}
		}
	}

	/** До захвата: любая помеха в любой фазе - камера цела, канал жив, железа нет */
	@GameTestGenerator
	public Collection<TestFunction> spared() {
		List<TestFunction> all = new ArrayList<>();
		for (int tick : new int[]{Feast.NOTICE + 3, Feast.STUDY + 4, Feast.REACH + 5, Feast.GRAB - 1}) {
			for (Harm harm : Harm.values()) {
				all.add(test("spared." + harm.name().toLowerCase(java.util.Locale.ROOT) + tick, 700, test -> {
					Scene s = new Scene(test);
					s.begin(34, 30, () -> s.when(tick, () -> {
						Intruder me = s.yard.body();
						s.yard.check(me.feasts().equals(s.pos) && s.stands(s.cams[1]), "сцена не дошла до помехи");
						harm.on(s);
						s.yard.later(3, () -> s.yard.check(me.isRemoved() || me.feasts() == null, "сцена не сорвалась"));
						s.yard.later(Feast.END - tick + 20, () -> {
							if (harm == Harm.BREAK) {
								s.yard.check(s.items(Things.CAMERA_ITEM) == 1, "камер выпало " + s.items(Things.CAMERA_ITEM));
							} else {
								s.yard.check(s.stands(s.cams[1]) && s.linked(s.cams[1]), "камеру не спасли");
								s.yard.check(s.items(Things.CAMERA_ITEM) == 0, "лишняя камера");
							}
							s.yard.check(s.items(Items.IRON_NUGGET) == 0, "железо от целой камеры");
							s.neighbours("после отмены");
							s.end();
						});
					}));
				}));
			}
		}
		return all;
	}

	/** После захвата: что бы ни случилось, исход один и тот же */
	@GameTestGenerator
	public Collection<TestFunction> doomed() {
		List<TestFunction> all = new ArrayList<>();
		for (int tick : new int[]{Feast.GRAB + 1, Feast.TORN + 6, Feast.BITE + 3, Feast.LOOK + 3}) {
			for (Harm harm : Harm.values()) {
				all.add(test("doomed." + harm.name().toLowerCase(java.util.Locale.ROOT) + tick, 700, test -> {
					Scene s = new Scene(test);
					s.begin(34, 30, () -> s.when(tick, () -> {
						Intruder me = s.yard.body();
						s.yard.check(s.cams[1].headless(), "к тику " + tick + " камера ещё на штативе");
						harm.on(s);
						boolean on = harm != Harm.HIT && harm != Harm.GONE;
						s.yard.later(3, () -> s.yard.check(on ? s.pos.equals(me.feasts()) : me.isRemoved() || me.feasts() == null, on ? "бросил есть" : "ест, хотя его прогнали"));
						if (!on) {
							s.yard.later(6, () -> s.eaten("сразу после помехи"));
						}
						s.yard.later(Feast.END - tick + 20, () -> {
							s.eaten("в конце");
							s.end();
						});
					}));
				}));
			}
		}
		return all;
	}

	/** Вся сцена на глазах у зрителя: пришёл ногами, встал перед объективом, съел среднюю, а картинка соседней камеры у друга не дрогнула */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_feast_whole")
	public void eatsTheWatchedOne(GameTestHelper test) {
		Scene s = new Scene(test);
		// у друга свой планшет и своя камера: она снимает это сбоку
		TripodEntity side = s.camera(BlockPos.containing(s.yard.at(39, 23)), 90);
		ItemStack own = new ItemStack(Things.TABLET);
		s.yard.friend.setItemInHand(InteractionHand.MAIN_HAND, own);
		Tablets.link(s.yard.friend, own, side);
		s.yard.later(15, () -> {
			s.tablet.use(s.yard.level, s.yard.target, InteractionHand.MAIN_HAND);
			own.use(s.yard.level, s.yard.friend, InteractionHand.MAIN_HAND);
			s.yard.check(Watch.watch(s.yard.target, 1) && Watch.watch(s.yard.friend, 0), "камеры не включились");
		});
		boolean[] shown = {false};
		s.begin(44, 40, () -> {
			s.yard.check(s.act.stage().distanceTo(s.pos.getCenter()) > 5, "не показывается вдали: " + s.act.stage());
			s.yard.each(() -> shown[0] |= s.age() < 0 && Watch.films(s.yard.level, s.yard.body() == null ? Vec3.ZERO : s.yard.body().position()));
			s.when(0, () -> {
				Intruder me = s.yard.body();
				Vec3 way = me.position().subtract(Vec3.atBottomCenterOf(s.pos));
				s.yard.check(shown[0], "в кадре его не было");
				s.yard.check(Math.abs(way.horizontalDistance() - Feast.STAND) < .08 && Math.abs(way.x) < .1 && way.z > 0, "встал не перед объективом: " + way);
				s.yard.check(Math.abs(net.minecraft.util.Mth.wrapDegrees(me.yBodyRot - 180)) < 3, "стоит боком: " + me.yBodyRot);
			});
			s.when(Feast.GRAB - 1, () -> s.yard.check(!s.cams[1].headless(), "головка снята раньше захвата"));
			s.when(Feast.GRAB, () -> s.yard.check(s.cams[1].headless() && s.linked(s.cams[1]), "в тик захвата головка на месте или канал пропал"));
			s.when(Feast.BITE - 1, () -> s.yard.check(s.pos.equals(Watch.camera(s.yard.target)) && s.linked(s.cams[1]), "картинка пропала до укуса"));
			s.when(Feast.BITE, () -> s.yard.check(!s.linked(s.cams[1]) && s.data.cams.size() == 2, "после укуса канал жив"));
			s.when(Feast.BITE + 12, () -> {
				s.yard.check(Watch.camera(s.yard.target) == null && Watch.isOpen(s.yard.target), "планшет не вернулся к выбору камер");
				s.yard.check(side.getBlockPos().equals(Watch.camera(s.yard.friend)), "у друга погасла чужая камера");
				s.yard.check(Watch.watch(s.yard.target, 1), "соседняя камера не включается");
			});
			s.when(Feast.END - 2, () -> s.yard.later(8, () -> {
				s.eaten("в конце");
				s.yard.check(s.cams[2].getBlockPos().equals(Watch.camera(s.yard.target)), "новая картинка пропала");
				s.yard.check(s.leap < .5, "прыгнул на " + s.leap + " за тик");
				s.end();
			}));
		});
		s.yard.later(1600, () -> s.yard.check(false, "сцена не кончилась, тик " + s.age()));
	}

	/** Ноги сломали и поставили на то же место новую камеру: её он не трогает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_replaced")
	public void newCameraInTheSamePlaceIsSafe(GameTestHelper test) {
		Scene s = new Scene(test);
		s.begin(34, 30, () -> s.when(Feast.GRAB + 25, () -> {
			s.yard.level.destroyBlock(s.pos, true);
			s.yard.check(s.items(Items.IRON_NUGGET) == 4 && s.items(Things.CAMERA_ITEM) == 0, "из ног штатива выпало не то");
			TripodEntity fresh = s.camera(s.pos, 40);
			Tablets.link(s.yard.target, s.tablet, fresh);
			s.yard.check(!fresh.taken(s.age()), "на экране у новой камеры не будет головки");
			s.yard.later(Feast.END - Feast.GRAB, () -> {
				s.yard.check(s.stands(fresh) && s.linked(fresh) && fresh.works(), "новую камеру тоже съели");
				s.yard.check(s.items(Items.IRON_NUGGET) == 4, "железа " + s.items(Items.IRON_NUGGET));
				s.end();
			});
		}));
	}

	/** Перезапуск посреди еды: пустой штатив помнит, что он пустой, и сам доводит дело до конца */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_feast_restart")
	public void headlessTripodFinishesAfterRestart(GameTestHelper test) {
		Scene s = new Scene(test);
		s.yard.later(20, () -> {
			var registries = s.yard.level.registryAccess();
			s.cams[1].grip(s.yard.level.getGameTime() + 5);
			s.cams[1].behead();
			var saved = s.cams[1].saveWithFullMetadata(registries);
			// как после загрузки мира: другой объект, и рядом никто не ест
			TripodEntity loaded = new TripodEntity(s.pos, s.cams[1].getBlockState());
			loaded.loadWithComponents(saved, registries);
			s.yard.check(loaded.headless(), "после загрузки камера снова на штативе");
			s.yard.level.setBlockEntity(loaded);
			s.yard.later(3, () -> s.eaten("после перезапуска"));
			s.yard.later(40, () -> {
				s.eaten("через две секунды");
				s.end();
			});
		});
	}

	/** Перед объективом стена: встаёт с ближайшей свободной стороны и к захвату разворачивает головку к себе короткой дорогой */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_corner")
	public void turnsTheHeadToHimself(GameTestHelper test) {
		Scene s = new Scene(test);
		s.cams[1].turn(170);
		for (int x = 30; x <= 38; x++) {
			for (int y = 0; y < 4; y++) {
				s.yard.level.setBlock(BlockPos.containing(s.yard.at(x, 18)).above(y), Blocks.STONE.defaultBlockState(), 2);
			}
		}
		float[] last = {170, 0};
		s.begin(34, 30, () -> {
			s.yard.each(() -> {
				float step = Math.abs(net.minecraft.util.Mth.wrapDegrees(s.cams[1].yaw() - last[0]));
				last[1] = Math.max(last[1], step);
				last[0] = s.cams[1].yaw();
			});
			s.when(Feast.REACH - 1, () -> s.yard.check(Math.abs(s.cams[1].yaw() - 170) < .1, "повернул раньше времени: " + s.cams[1].yaw()));
			s.when(Feast.REACH + 1, () -> s.yard.check(s.cams[1].gripped(), "камеру ещё можно вертеть с планшета"));
			s.when(Feast.GRAB, () -> {
				Intruder me = s.yard.body();
				Vec3 to = me.position().subtract(Vec3.atBottomCenterOf(s.pos));
				float want = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
				s.yard.check(Math.abs(net.minecraft.util.Mth.wrapDegrees(s.cams[1].yaw() - want)) < 2, "головка смотрит мимо: " + s.cams[1].yaw() + ", надо " + want);
				s.yard.check(last[1] < 26, "головка дёрнулась на " + last[1] + " за тик");
				s.end();
			});
		});
		s.yard.later(700, () -> s.yard.check(false, "не дошёл, тик " + s.age()));
	}

	/** Камера в клетке: места рядом есть, а дороги нет. Отказывается быстро и не возвращается к ней тут же */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_cage")
	public void refusesWhatHeCannotReach(GameTestHelper test) {
		Scene s = new Scene(test);
		s.begin(34, 40, () -> {
			// клетку закрыли, пока он шёл
			for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(s.yard.at(28, 14)), BlockPos.containing(s.yard.at(40, 26)).above(4))) {
				BlockPos in = at.subtract(BlockPos.containing(s.yard.at(28, 14)));
				if (in.getX() == 0 || in.getX() == 12 || in.getZ() == 0 || in.getZ() == 12 || in.getY() == 4) {
					s.yard.level.setBlock(at, Blocks.STONE.defaultBlockState(), 2);
				}
			}
			boolean[] over = {false};
			s.yard.each(() -> {
				if (!over[0] && s.act.leaves()) {
					over[0] = true;
					s.yard.check(s.act.failed(), "отказ не записан");
					s.yard.check(!Smash.due(s.yard.level), "тут же пойдёт к ней снова");
					s.yard.check(s.stands(s.cams[1]) && s.linked(s.cams[1]), "недоступная камера пострадала");
					s.end();
				}
			});
		});
		s.yard.later(800, () -> s.yard.check(false, "ждёт у закрытой камеры вечно"));
	}

	/** Уходил мимо: берётся за камеру другим трюком, а не посреди ухода */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_passing")
	public void noticesCameraOnTheWayOut(GameTestHelper test) {
		Scene s = new Scene(test);
		s.begin(34, 30, () -> {
			Intruder me = s.yard.body();
			new AwayAct(s.yard.level, s.yard.target).begin(me);
			s.yard.later(2, () -> {
				Memory.of(s.yard.level).smashAt = 0;
				BlockPos near = Smash.near(s.yard.level, me);
				s.yard.check(near != null, "не заметил камеру рядом");
				s.yard.check(java.util.Arrays.stream(s.cams).anyMatch(cam -> cam.getBlockPos().equals(near)), "заметил не то: " + near);
				new SmashAct(s.yard.level, s.yard.target, near).begin(me);
				s.when(Feast.BITE + 2, () -> {
					s.yard.check(s.data.cams.size() == 2, "каналов осталось " + s.data.cams.size());
					s.yard.later(Feast.END - Feast.BITE + 5, () -> {
						s.yard.check(s.items(Items.IRON_NUGGET) == 4, "железа " + s.items(Items.IRON_NUGGET));
						s.end();
					});
				});
			});
		});
		s.yard.later(800, () -> s.yard.check(false, "не съел, тик " + s.age()));
	}

	/** Друг в десяти шагах не сводит с него глаз: сцену со стороны видно до конца, взгляд её не срывает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_stared")
	public void lookingDoesNotSaveTheCamera(GameTestHelper test) {
		Scene s = new Scene(test);
		s.yard.place(s.yard.friend, 43, 22, 90);
		s.begin(34, 34, () -> {
			s.yard.each(() -> {
				Intruder me = s.yard.body();
				if (me != null) {
					s.yard.friend.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, me.eyes());
				}
			});
			s.when(Feast.END - 2, () -> s.yard.later(6, () -> {
				s.eaten("на глазах у друга");
				s.end();
			}));
		});
		s.yard.later(700, () -> s.yard.check(false, "взгляд сорвал сцену, тик " + s.age()));
	}

	/** Пустой штатив отдаёт железо, целый - камеру, и так при любой поломке, взрыве тоже */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_feast_drops")
	public void legsNeverGiveTheCameraBack(GameTestHelper test) {
		Scene s = new Scene(test);
		s.yard.later(20, () -> {
			var whole = net.minecraft.world.level.block.Block.getDrops(s.cams[1].getBlockState(), s.yard.level, s.pos, s.cams[1]);
			s.yard.check(whole.size() == 1 && whole.getFirst().is(Things.CAMERA_ITEM), "целая камера отдаёт " + whole);
			s.cams[1].grip(s.yard.level.getGameTime() + 5);
			s.cams[1].behead();
			s.yard.level.explode(null, s.pos.getX() + .5, s.pos.getY() + .5, s.pos.getZ() + .5, 1.2f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
			s.yard.later(3, () -> {
				s.yard.check(!s.yard.level.getBlockState(s.pos).is(Things.TRIPOD) && s.items(Items.IRON_NUGGET) == 4, "после взрыва железа " + s.items(Items.IRON_NUGGET));
				s.yard.check(!s.linked(s.cams[1]), "канал взорванной жив");
				s.end();
			});
		});
	}

	/** Камера в руке, а с ногами штатива ничего не сделать: ни привязать, ни зарядить, ни наклонить */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_feast_hands")
	public void legsIgnoreTabletAndBattery(GameTestHelper test) {
		Scene s = new Scene(test);
		s.begin(34, 30, () -> s.when(Feast.GRAB + 4, () -> {
			s.cams[1].setCharge(1000);
			var hit = new net.minecraft.world.phys.BlockHitResult(s.pos.getCenter(), net.minecraft.core.Direction.UP, s.pos, false);
			for (ItemStack held : new ItemStack[]{s.tablet, new ItemStack(Things.BATTERY)}) {
				s.yard.level.getBlockState(s.pos).useItemOn(held, s.yard.level, s.yard.target, InteractionHand.MAIN_HAND, hit);
			}
			s.yard.check(s.linked(s.cams[1]) && s.cams[1].charge() <= 1000, "ноги штатива отвязались или зарядились");
			s.end();
		}));
	}
}
