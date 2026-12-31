package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Двойник при живом друге, личные видения, масштаб и честность тела */
public class DoubleTests implements FabricGameTest {
	private static final int SIZE = 48;

	/** Площадка в небе: слева цель, справа за стеной друг. Стена не до края, за ней можно пройти. */
	static final class Yard {
		final GameTestHelper test;
		final ServerLevel level;
		final BlockPos o;
		final long time;
		ServerPlayer target, friend, third;
		final java.util.List<ServerPlayer> others = new java.util.ArrayList<>();
		DoubleAct act;

		Yard(GameTestHelper test, int number) {
			this.test = test;
			test.onEachTick(this::tick);
			level = test.getLevel();
			o = new BlockPos(6000 + number * 160, 180, 6000);
			for (int x = o.getX() >> 4; x <= o.getX() + SIZE >> 4; x++) {
				for (int z = o.getZ() >> 4; z <= o.getZ() + SIZE >> 4; z++) {
					level.setChunkForced(x, z, true);
				}
			}
			// живым участок становится, только когда готовы и соседи
			for (int x = (o.getX() >> 4) - 3; x <= (o.getX() + SIZE >> 4) + 3; x++) {
				for (int z = (o.getZ() >> 4) - 3; z <= (o.getZ() + SIZE >> 4) + 3; z++) {
					level.getChunk(x, z);
				}
			}
			for (BlockPos pos : BlockPos.betweenClosed(o, o.offset(SIZE, 0, SIZE))) {
				level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			// мир живёт между прогонами: чужой дом на площадке остаётся навсегда
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(0, 1, 0), o.offset(SIZE, 7, SIZE))) {
				if (!level.getBlockState(pos).isAir()) {
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
			}
			for (BlockPos pos : BlockPos.betweenClosed(o.offset(22, 1, 0), o.offset(22, 5, 34))) {
				level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			time = level.getDayTime();
			level.setDayTime(18000);
			target = person(10, 16, 90);
			friend = person(36, 16, -90);
			friend.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
			friend.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TORCH));
		}

		private record Step(int when, Runnable run) {
		}

		private final java.util.ArrayDeque<Step> added = new java.util.ArrayDeque<>();
		private final java.util.List<Step> queue = new java.util.ArrayList<>();
		private final java.util.List<Runnable> always = new java.util.ArrayList<>();
		private int age;

		/** Своя очередь: ставить отложенные шаги изнутри шага сам движок тестов не умеет */
		void later(int ticks, Runnable run) {
			added.add(new Step(age + ticks, run));
		}

		void each(Runnable run) {
			always.add(run);
		}

		private void tick() {
			age++;
			java.util.List.copyOf(always).forEach(Runnable::run);
			queue.addAll(added);
			added.clear();
			java.util.List<Step> due = queue.stream().filter(s -> s.when <= age).toList();
			queue.removeAll(due);
			due.forEach(s -> s.run.run());
		}

		Vec3 at(double x, double z) {
			return new Vec3(o.getX() + x + .5, o.getY() + 1, o.getZ() + z + .5);
		}

		@SuppressWarnings("removal")
		ServerPlayer person(double x, double z, float yaw) {
			ServerPlayer player = test.makeMockServerPlayerInLevel();
			player.setGameMode(GameType.SURVIVAL);
			place(player, x, z, yaw);
			return player;
		}

		void place(ServerPlayer player, double x, double z, float yaw) {
			Vec3 at = at(x, z);
			player.moveTo(at.x, at.y, at.z, yaw, 0);
			player.setYHeadRot(yaw);
		}

		/** Манекен ходит бесшумно, а живой нет */
		void sounds(ServerPlayer player) {
			if (age % 6 == 0) {
				level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.STEP, player.position());
			}
		}

		/** null - вышел на сцену */
		DoubleAct begin() {
			DoubleAct act = DoubleAct.plan(Stage.of(level, target, null, true));
			if (act == null) {
				return null;
			}
			String problem = Director.of(level.getServer()).enter(act, act.entry(), true);
			this.act = act;
			return problem == null ? act : null;
		}

		void end() {
			Director.of(level.getServer()).dismiss();
			for (ServerPlayer player : new ServerPlayer[]{ target, friend, third }) {
				if (player != null && level.getServer().getPlayerList().getPlayer(player.getUUID()) != null) {
					level.getServer().getPlayerList().remove(player);
				}
			}
			for (ServerPlayer player : others) {
				if (level.getServer().getPlayerList().getPlayer(player.getUUID()) != null) {
					level.getServer().getPlayerList().remove(player);
				}
			}
			level.setDayTime(time);
			for (int x = o.getX() >> 4; x <= o.getX() + SIZE >> 4; x++) {
				for (int z = o.getZ() >> 4; z <= o.getZ() + SIZE >> 4; z++) {
					level.setChunkForced(x, z, false);
				}
			}
		}

		void check(boolean good, String what) {
			if (!good) {
				Intruder me = body();
				String about = me == null ? "тела нет" : "тело " + me.position().subtract(at(0, 0)) + " до цели " + me.distanceTo(target);
				about += act == null ? "" : ", " + act.state();
				end();
				test.fail(what + "; " + about);
			}
		}

		Intruder body() {
			return Director.of(level.getServer()).body();
		}
	}

	/** Дать участкам загрузиться и начать */
	private static void scene(Yard yard, java.util.function.Consumer<DoubleAct> then) {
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

	/**
	 * Сцены живут на случайностях, поэтому перед приёмкой их гоняют помногу раз: число повторов лежит в repeat.txt рядом с миром тестов.
	 * Без файла повторов нет, остаются обычные тесты ниже.
	 */
	@net.minecraft.gametest.framework.GameTestGenerator
	public java.util.Collection<net.minecraft.gametest.framework.TestFunction> repeats() {
		java.util.List<net.minecraft.gametest.framework.TestFunction> all = new java.util.ArrayList<>();
		int times;
		try {
			times = Integer.parseInt(java.nio.file.Files.readString(java.nio.file.Path.of("repeat.txt")).trim());
		} catch (java.io.IOException | NumberFormatException e) {
			return all;
		}
		java.util.Map<String, java.util.function.Consumer<GameTestHelper>> scenes = java.util.Map.of("beside", this::walksBeside, "returns", this::slipsWhenFriendReturns,
				"alone", this::followedAlone, "together", this::followedTogether);
		scenes.forEach((name, run) -> {
			for (int i = 0; i < times; i++) {
				all.add(new net.minecraft.gametest.framework.TestFunction("slaviki_repeat_" + name + i, "doubletests.repeat." + name + "." + i, EMPTY_STRUCTURE,
						net.minecraft.world.level.block.Rotation.NONE, 1700, 0, true, run));
			}
		});
		return all;
	}

	/** Одна сцена столько раз, сколько велит repeat.txt */
	static java.util.List<net.minecraft.gametest.framework.TestFunction> times(String name, int ticks, java.util.function.Consumer<GameTestHelper> run) {
		int times;
		try {
			times = Integer.parseInt(java.nio.file.Files.readString(java.nio.file.Path.of("repeat.txt")).trim());
		} catch (java.io.IOException | NumberFormatException e) {
			return java.util.List.of();
		}
		java.util.List<net.minecraft.gametest.framework.TestFunction> all = new java.util.ArrayList<>();
		for (int i = 0; i < times; i++) {
			all.add(new net.minecraft.gametest.framework.TestFunction("slaviki_" + name + i, name + "." + i, EMPTY_STRUCTURE, net.minecraft.world.level.block.Rotation.NONE, ticks, 0, true, run));
		}
		return all;
	}

	/** Подошёл, одет как друг, идёт рядом и не лезет в лицо */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_double1")
	public void walksBeside(GameTestHelper test) {
		Yard yard = new Yard(test, 0);
		scene(yard, act -> {
			act.leadsAt = 100000;
			yard.later(420, () -> {
				Intruder me = yard.body();
				yard.check(me != null && yard.friend.getUUID().equals(me.mimic()), "нет чужого лица");
				yard.check(me.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET) && me.getMainHandItem().is(Items.TORCH), "одет не как друг");
				double far = me.distanceTo(yard.target);
				yard.check(far > 1.4 && far < 8, "стоит не рядом: " + far);
				yard.check(!act.leaves(), "ушёл без причины");
				int[] step = {0};
				double[] worst = {0};
				yard.each(() -> {
					if (yard.body() == null || step[0] >= 100) {
						return;
					}
					step[0]++;
					// обычный шаг человека
					yard.target.setKnownMovement(new Vec3(0, 0, .21));
					yard.place(yard.target, 10, 16 + step[0] * .21, 0);
					yard.sounds(yard.target);
					worst[0] = Math.max(worst[0], step[0] > 30 ? yard.body().distanceTo(yard.target) : 0);
				});
				yard.later(110, () -> {
					yard.check(yard.body() != null && worst[0] < 11, "отстал на ходу: " + worst[0]);
					yard.end();
					test.succeed();
				});
			});
		});
	}

	/** Дал ему чай: берёт, держит и не пьёт. Настоящий друг допил бы за две секунды */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1200, batch = "slaviki_double_tells")
	public void holdsTeaUndrunk(GameTestHelper test) {
		Yard yard = new Yard(test, 0);
		scene(yard, act -> {
			act.leadsAt = 100000;
			yard.later(420, () -> {
				Intruder me = yard.body();
				yard.check(me != null && me.mimic() != null, "нет двойника");
				yard.target.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ru.slaviki.horror.home.Tea.TEA));
				net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(yard.target, yard.level, net.minecraft.world.InteractionHand.MAIN_HAND, me, null);
				yard.check(me.getMainHandItem().is(ru.slaviki.horror.home.Tea.TEA) && yard.target.getMainHandItem().isEmpty(), "не взял чай");
			});
			yard.later(900, () -> {
				Intruder me = yard.body();
				yard.check(me != null && me.getMainHandItem().is(ru.slaviki.horror.home.Tea.TEA), "выпил чай или ушёл: " + act.state());
				yard.end();
				test.succeed();
			});
		});
	}

	/** Настоящий вышел из-за стены на глаза цели: миг их двое, потом двойник бежит, но лица не сбрасывает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_double2")
	public void slipsWhenFriendReturns(GameTestHelper test) {
		Yard yard = new Yard(test, 1);
		scene(yard, act -> {
			act.leadsAt = 100000;
			yard.later(300, () -> {
				yard.check(!act.leaves(), "ушёл раньше времени");
				yard.place(yard.friend, 4, 16, -90);
				yard.later(45, () -> {
					yard.check(act.leaves(), "не заметил, что настоящий вернулся");
					yard.check(act.ending().equals("хозяин вернулся"), "итог: " + act.ending());
					yard.check(yard.body() == null || yard.friend.getUUID().equals(yard.body().mimic()), "раскрылся сам");
					yard.end();
					test.succeed();
				});
			});
		});
	}

	/** Друг вышел из игры: изображать некого */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_double3")
	public void slipsWhenFriendQuits(GameTestHelper test) {
		Yard yard = new Yard(test, 2);
		scene(yard, act -> yard.later(60, () -> {
			yard.level.getServer().getPlayerList().remove(yard.friend);
			yard.later(5, () -> {
				yard.check(act.leaves() && (yard.body() == null || yard.body().mimic() == null), "остался в лице вышедшего");
				yard.end();
				test.succeed();
			});
		}));
	}

	/** Два удара он терпит, как живой, на третьем лицо сходит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700, batch = "slaviki_double4")
	public void thirdBlowUnmasks(GameTestHelper test) {
		Yard yard = new Yard(test, 3);
		scene(yard, act -> {
			act.leadsAt = 100000;
			yard.later(300, () -> {
				var blow = yard.level.damageSources().playerAttack(yard.target);
				yard.body().hurt(blow, 1);
				yard.body().hurt(blow, 1);
				yard.later(30, () -> {
					yard.check(yard.body() != null && yard.body().mimic() != null && !act.leaves(), "выдал себя с двух ударов");
					yard.body().hurt(blow, 1);
					yard.later(20, () -> {
						yard.check(act.leaves() && (yard.body() == null || yard.body().mimic() == null), "стерпел и третий");
						yard.end();
						test.succeed();
					});
				});
			});
		});
	}

	/** Друг погиб: мёртвого не изображает ни секунды */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, batch = "slaviki_double7")
	public void deadAreNotWorn(GameTestHelper test) {
		Yard yard = new Yard(test, 0);
		scene(yard, act -> yard.later(80, () -> {
			yard.friend.setHealth(0);
			yard.later(3, () -> {
				yard.check(act.leaves() && (yard.body() == null || yard.body().mimic() == null), "ходит в лице погибшего");
				Stage s = Stage.of(yard.level, yard.target, null, true);
				yard.check(DoubleAct.friend(s) != yard.friend && MimicAct.absent(s) != yard.friend, "погибшего можно изобразить снова");
				yard.end();
				test.succeed();
			});
		}));
	}

	/** Из двух пропавших берёт того, кто отстал */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_double8")
	public void takesTheLast(GameTestHelper test) {
		Yard yard = new Yard(test, 1);
		yard.place(yard.target, 30, 16, 90);
		for (int x = 0; x < 2; x++) {
			for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(10 + x * 30, 1, 0), yard.o.offset(10 + x * 30, 5, 34))) {
				yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
		}
		yard.place(yard.friend, 4, 16, 90);
		yard.third = yard.person(47, 16, 90);
		yard.target.setKnownMovement(new Vec3(-.2, 0, 0));      // уходит на запад: впереди друг, позади третий
		yard.later(20, () -> {
			ServerPlayer worn = DoubleAct.friend(Stage.of(yard.level, yard.target, null, true));
			yard.check(worn == yard.third, "взял не замыкающего: " + (worn == null ? "никого" : worn == yard.friend ? "того, кто впереди" : "чужого"));
			yard.end();
			test.succeed();
		});
	}

	/** Высоко над морем и под породой: зовёт к тридцатой секунде, место берёт в той же шахте, а выдаёт себя шагом раньше, чем позвал */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1000, batch = "slaviki_double9")
	public void leadsInAMountainMine(GameTestHelper test) {
		Yard yard = new Yard(test, 2);
		for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(0, 9, 0), yard.o.offset(SIZE, 9, SIZE))) {
			yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
		}
		scene(yard, act -> {
			yard.check(act.leadsAt >= 300 && act.leadsAt <= 600, "позовёт не на 15-30-й секунде: " + act.leadsAt);
			int[] first = {0};
			yard.each(() -> {
				yard.sounds(yard.target);       // топчется на месте: слышно, где он
				if (act.calls() && first[0] == 0) {
					first[0] = act.told() > 0 ? 1 : 2;
				}
			});
			yard.later(760, () -> {
				yard.check(first[0] == 1, first[0] == 0 ? "не позвал" : "позвал раньше, чем дал улику");
				yard.check(yard.body() == null || yard.body().getY() < yard.o.getY() + 4, "ищет место на поверхности");
				yard.end();
				for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(0, 9, 0), yard.o.offset(SIZE, 9, SIZE))) {
					yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
				test.succeed();
			});
		});
	}

	/** Попятились от него, не сводя глаз: понял, что раскусили, и сорвался. Без улики тот же шаг назад ничего не значит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 900, batch = "slaviki_double_doubt")
	public void backingAwayFoils(GameTestHelper test) {
		Yard yard = new Yard(test, 3);
		scene(yard, act -> {
			act.leadsAt = 100000;
			boolean[] back = {false};
			yard.each(() -> {
				Intruder me = yard.body();
				if (!back[0] || me == null || act.leaves()) {
					return;
				}
				Vec3 way = yard.target.position().subtract(me.position()).multiply(1, 0, 1).normalize().scale(.12);
				yard.target.move(net.minecraft.world.entity.MoverType.SELF, way);
				yard.target.setKnownMovement(way);
				yard.target.setYRot((float) Math.toDegrees(Math.atan2(way.x, -way.z)));
				yard.target.setYHeadRot(yard.target.getYRot());
			});
			yard.later(420, () -> {
				yard.check(act.told() > 0, "не выдал себя шагом за двадцать секунд рядом");
				back[0] = true;
			});
			yard.later(520, () -> {
				yard.check(act.ending().equals("попятились") && act.leaves(), "не понял, что раскусили: " + act.ending());
				yard.end();
				test.succeed();
			});
		});
	}

	/** Вход для сюжета: идёт за этим человеком в чужом лице и без следов, а пока занят или изображать некого, честно отказывает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300, batch = "slaviki_double_dry")
	public void dryLeavesNoTrail(GameTestHelper test) {
		Yard yard = new Yard(test, 4);
		Director director = Director.of(yard.level.getServer());
		int[] tries = {0};
		Runnable[] begin = {null};
		begin[0] = () -> {
			Memory.of(yard.level).person(yard.friend).manner.watched = Habits.KNOWN;
			if (!DoubleAct.dry(yard.target)) {
				yard.check(++tries[0] < 6, "не вышел, хотя есть кого изображать");
				yard.later(20, begin[0]);
				return;
			}
			yard.later(40, () -> {
				Intruder me = yard.body();
				yard.check(me != null && me.act() instanceof DoubleAct && me.traceless && yard.friend.getUUID().equals(me.mimic()), "не тот облик или оставляет следы");
				yard.check(((DoubleAct) me.act()).target() == yard.target, "пошёл не за тем");
				yard.check(!DoubleAct.dry(yard.target), "вышел вторым телом");
				director.dismiss();
				yard.level.getServer().getPlayerList().remove(yard.friend);
				yard.later(5, () -> {
					// рядом могут стоять манекены соседних тестов: их лица брать можно, а вышедшего нельзя
					DoubleAct.dry(yard.target);
					yard.check(yard.body() == null || !yard.friend.getUUID().equals(yard.body().mimic()), "изображает вышедшего");
					yard.end();
					test.succeed();
				});
			});
		};
		yard.later(20, begin[0]);
	}

	private static void led(GameTestHelper test, Yard yard, boolean caught) {
		scene(yard, act -> {
			act.leadsAt = 200;
			boolean[] bare = {false};
			yard.each(() -> {
				Intruder me = yard.body();
				if (me == null || act.leaves()) {
					return;
				}
				bare[0] |= me.mimic() == null;
				if (!act.calls()) {
					return;
				}
				// цель послушно идёт следом
				Vec3 way = me.position().subtract(yard.target.position()).multiply(1, 0, 1);
				if (way.length() > 3.5) {
					// ногами, а не сквозь стену: упёрся - идёт вдоль неё
					Vec3 was = yard.target.position(), step = way.normalize().scale(.2);
					yard.target.move(net.minecraft.world.entity.MoverType.SELF, step);
					if (yard.target.position().distanceTo(was) < .15) {
						yard.target.move(net.minecraft.world.entity.MoverType.SELF, new Vec3(0, 0, .2));
					}
					Vec3 to = yard.target.position();
					yard.target.moveTo(to.x, to.y, to.z, (float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90, 0);
					yard.sounds(yard.target);
					if (yard.third != null) {
						yard.third.moveTo(to.x + 1.5, to.y, to.z, yard.target.getYRot(), 0);
					}
				}
			});
			yard.later(1500, () -> {
				yard.check(bare[0] == caught, caught ? "увёл одного и ничего не сделал" : "сбросил лицо при свидетеле");
				yard.end();
				test.succeed();
			});
		});
	}

	/** Пошёл за ним один - увидел, кто это */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_double5")
	public void followedAlone(GameTestHelper test) {
		led(test, new Yard(test, 4), true);
	}

	/** Втроём: пока рядом кто-то ещё, лица он не сбросит */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1700, batch = "slaviki_double6")
	public void followedTogether(GameTestHelper test) {
		Yard yard = new Yard(test, 5);
		yard.third = yard.person(12, 16, 90);
		led(test, yard, false);
	}

	/** Видение у одного из троих, после входа и смерти чисто, дольше минуты не живёт */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100, batch = "slaviki_veils")
	public void veilsArePrivate(GameTestHelper test) {
		Yard yard = new Yard(test, 6);
		yard.third = yard.person(12, 16, 90);
		Veils.show(yard.target, Veils.Kind.NAMELESS, yard.friend, 40);
		Veils.show(yard.target, Veils.Kind.SNOW, null, 9999);
		yard.check(Veils.count(yard.target) == 2 && Veils.count(yard.friend) == 0 && Veils.count(yard.third) == 0, "видение увидел не один");
		yard.later(45, () -> {
			yard.check(!Veils.has(yard.target, Veils.Kind.NAMELESS, yard.friend), "видение не погасло по сроку");
			yard.check(Veils.has(yard.target, Veils.Kind.SNOW, null), "погасло чужое видение");
			// у манекена нет настоящего соединения, поэтому выход из игры сообщаем сами
			net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(yard.target.connection, yard.level.getServer());
			yard.check(Veils.count(yard.target) == 0, "видение осталось после выхода");
			yard.end();
			test.succeed();
		});
	}

	/** Человек молча ушёл за стену: тело не знает куда, хотя сервер знает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120, batch = "slaviki_honest")
	public void bodyIsNotOmniscient(GameTestHelper test) {
		Yard yard = new Yard(test, 7);
		scene(yard, act -> {
			Intruder me = yard.body();
			yard.later(5, () -> {
				Vec3 before = me.senses().of(yard.target).where;
				yard.place(yard.target, 40, 44, 90);
				me.setYHeadRot(90);
				me.moveTo(yard.at(4, 4));
				yard.later(30, () -> {
					Vec3 after = me.senses().of(yard.target).where;
					yard.check(after != null && after.distanceTo(yard.target.position()) > 12 && after.distanceTo(before) < 4, "знает, где человек, хотя не видел и не слышал: " + after);
					yard.end();
					test.succeed();
				});
			});
		});
	}

	/** Днём двойник не выбирает точки выхода и подхода под открытым небом */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "slaviki_double_day")
	public void daytimeGuiseHidesFromSky(GameTestHelper test) {
		Yard yard = new Yard(test, 9);
		yard.level.setDayTime(6000);
		yard.later(40, () -> {
			Stage day = Stage.of(yard.level, yard.target, null, true);
			yard.check(day.light() > .5f, "ожидался день: " + day.light());
			yard.check(Guise.way(day, yard.friend.position()) == null, "днём нашёл выход под открытым небом");
			for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(6, 4, 12), yard.o.offset(44, 4, 44))) {
				yard.level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			// дать свету обновиться под крышей перед проверкой canSeeSky
			yard.later(10, () -> {
				Guise.Way way = Guise.way(day, yard.friend.position());
				boolean roofed = way != null && !yard.level.canSeeSky(BlockPos.containing(way.near()))
						&& way.doors().stream().allMatch(d -> !yard.level.canSeeSky(BlockPos.containing(d)));
				for (BlockPos pos : BlockPos.betweenClosed(yard.o.offset(6, 4, 12), yard.o.offset(44, 4, 44))) {
					yard.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
				}
				yard.check(roofed, "днём вернул открытую небу точку: " + way);
				yard.end();
				test.succeed();
			});
		});
	}

	/** Числа масштаба идут в одну сторону, повадки и память переживают запись в мир */
	@GameTest(template = EMPTY_STRUCTURE)
	public void scalesAndRemembers(GameTestHelper test) {
		for (int n = 2; n <= 5; n++) {
			test.assertTrue(Party.pause(n) < Party.pause(n - 1), "пауза не короче на " + n);
			test.assertTrue(Party.company(n, 4) >= Party.company(n, 3) && Party.waves(n) > Party.waves(n - 1), "масштаб на " + n);
		}
		test.assertTrue(Party.pause(0) == Party.pause(1) && Party.pause(9) == Party.pause(5), "края таблицы");
		test.assertTrue(Party.votes(1) == 1 && Party.votes(2) == 1 && Party.votes(3) == 2 && Party.votes(4) == 2, "голоса");
		@SuppressWarnings("removal")
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		Memory memory = new Memory(1);
		memory.person(player).manner.ducks = 7.5f;
		memory.person(player).manner.watched = 4321;
		var registries = test.getLevel().registryAccess();
		Memory back = Memory.load(memory.save(new net.minecraft.nbt.CompoundTag(), registries), registries);
		boolean same = back.person(player).manner.ducks == 7.5f && back.person(player).manner.watched == 4321;
		test.getLevel().getServer().getPlayerList().remove(player);
		test.assertTrue(same, "повадки не сохранились");
		test.succeed();
	}
}
