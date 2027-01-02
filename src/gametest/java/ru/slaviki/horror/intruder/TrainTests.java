package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.hide.HideInit;
import ru.slaviki.horror.intruder.path.Guide;
import ru.slaviki.horror.intruder.path.Search;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.Rail;

/** Вагон как укрытие и как место, по которому ходит Intruder. Каждая проверка в своей пачке: вагон длиннее площадки теста */
@SuppressWarnings("removal")
public class TrainTests implements FabricGameTest {
	/** Рельс под серединой вагона; вагон стоит вдоль x, проход на z этой клетки. Рядом с бортом перрон вровень с полом */
	private static BlockPos car(GameTestHelper test, CarKind kind) {
		ServerLevel level = test.getLevel();
		Strangers.leave(test);
		BlockPos rail = test.absolutePos(new BlockPos(4, 2, 4));
		for (BlockPos pos : BlockPos.betweenClosed(rail.offset(-14, -1, -4), rail.offset(14, 7, 6))) {
			level.setBlock(pos, (pos.getY() < rail.getY() || pos.getY() == rail.getY() + 1 && pos.getZ() > rail.getZ() + 1 || pos.getY() == rail.getY() && pos.getZ() > rail.getZ() + 1
					? Blocks.STONE : Blocks.AIR).defaultBlockState(), 2);
		}
		forced(level, rail, true);
		Rail.place(level, rail, kind, Direction.WEST);
		return rail;
	}

	/** Вагон выходит за площадку теста, а тела живут только в удерживаемых кусках мира */
	private static void forced(ServerLevel level, BlockPos rail, boolean on) {
		for (int x = rail.getX() - 14 >> 4; x <= rail.getX() + 14 >> 4; x++) {
			for (int z = rail.getZ() - 6 >> 4; z <= rail.getZ() + 6 >> 4; z++) {
				level.setChunkForced(x, z, on);
			}
		}
	}

	private static BlockPos at(BlockPos rail, int along, int up, int across) {
		return CarKind.world(rail, Direction.WEST, along, up, across);
	}

	private static ServerPlayer player(GameTestHelper test, BlockPos feet) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(feet.getX() + .5, feet.getY() - .125, feet.getZ() + .5, 0, 0);
		for (int i = 0; i < 70; i++) {
			player.tick();      // проходит неуязвимость после входа
		}
		player.moveTo(feet.getX() + .5, feet.getY() - .125, feet.getZ() + .5, 0, 0);
		return player;
	}

	private static InteractionResult use(ServerPlayer player, BlockPos pos, Direction side, double high) {
		Vec3 hit = Vec3.atBottomCenterOf(pos).add(side.getStepX() * .5, high, side.getStepZ() * .5);
		return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(hit, side, pos, false));
	}

	private static void end(GameTestHelper test, BlockPos rail, Intruder body, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			player.stopRiding();
			test.getLevel().getServer().getPlayerList().remove(player);
		}
		if (body != null) {
			body.discard();
		}
		Rail.remove(test.getLevel(), rail.above(4));
		forced(test.getLevel(), rail, false);
		for (BlockPos pos : BlockPos.betweenClosed(rail.offset(-14, -1, -4), rail.offset(14, 7, 6))) {
			test.getLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
		}
	}

	/** Полка с Shift прячет: зажатый Shift не сгоняет, вещь в руке не выдаёт, второй на занятую не ляжет, отпустил и нажал - встал в проходе */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_bunk", timeoutTicks = 60)
	public void bunkHides(GameTestHelper test) {
		BlockPos rail = car(test, CarKind.COMPARTMENT), bunk = at(rail, 3, 2, -1);
		ServerPlayer player = player(test, at(rail, 4, 2, 0)), friend = player(test, at(rail, 4, 2, 0));
		player.setShiftKeyDown(true);
		use(player, bunk, Direction.UP, .375);
		test.assertTrue(HideInit.pose(player) == HideInit.BUNK && Hiding.of(player) != null && player.isPassenger(), "не спрятался на полке");
		friend.setShiftKeyDown(true);
		use(friend, bunk, Direction.UP, .375);
		test.assertTrue(Hiding.of(friend) == null && !friend.isPassenger(), "вдвоём на одной полке");
		test.runAfterDelay(10, () -> {
			test.assertTrue(HideInit.pose(player) == HideInit.BUNK && player.isPassenger(), "зажатый Shift согнал с полки");
			player.setShiftKeyDown(false);
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			use(player, bunk, Direction.UP, .375);
			test.assertTrue(HideInit.pose(player) == HideInit.BUNK, "вещь в руке подняла с полки");
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		});
		test.runAfterDelay(15, () -> player.setShiftKeyDown(true));
		test.runAfterDelay(20, () -> {
			test.assertTrue(HideInit.pose(player) == 0 && Hiding.of(player) == null && !player.isPassenger(), "не встал по Shift");
			test.assertTrue(player.level().noCollision(player, EntityType.PLAYER.getDimensions().makeBoundingBox(player.position())), "встал в стену");
			test.assertTrue(at(rail, 4, 2, 0).distToCenterSqr(player.position()) < 1, "встал не в своём купе: " + player.position());
			player.getInventory().clearContent();      // вдвоём им раздают жетоны, а ложатся только с пустыми руками
			player.setShiftKeyDown(true);
			use(player, bunk, Direction.UP, .375);
			test.assertTrue(HideInit.pose(player) == HideInit.BUNK, "второй раз не лёг");
			player.setShiftKeyDown(false);
			use(player, bunk, Direction.UP, .375);
			test.assertTrue(HideInit.pose(player) == 0 && !player.isPassenger(), "пустая рука не подняла");
			end(test, rail, null, player, friend);
			test.succeed();
		});
	}

	/** Под нижней полкой и в стеллаже багажного: лежит в вагоне, а не снаружи, вылезает в проход, без вагона укрытия нет */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_bag", timeoutTicks = 60)
	public void bagHides(GameTestHelper test) {
		BlockPos rail = car(test, CarKind.COACH), bunk = at(rail, 2, 2, -1);
		ServerPlayer player = player(test, at(rail, 2, 2, 0));
		player.setShiftKeyDown(true);
		test.assertTrue(use(player, bunk, Direction.SOUTH, .2) == InteractionResult.SUCCESS, "под полку не лезет");
		test.assertTrue(HideInit.pose(player) == HideInit.BAG && !player.isPassenger(), "не под полкой: " + HideInit.pose(player));
		Vec3 lies = Vec3.atBottomCenterOf(bunk).add(0, -.125, 0);
		test.runAfterDelay(8, () -> {
			test.assertTrue(HideInit.pose(player) == HideInit.BAG && player.position().distanceTo(lies) < .1, "вынесло из-под полки: " + player.position());
			player.setShiftKeyDown(false);
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			use(player, bunk, Direction.SOUTH, .2);
			test.assertTrue(HideInit.pose(player) == 0, "пустая рука не вылезла");
			test.assertTrue(at(rail, 2, 2, 0).distToCenterSqr(player.position()) < 1, "вылез не в проход: " + player.position().subtract(Vec3.atLowerCornerOf(rail)));
			Rail.remove(test.getLevel(), rail.above(4));
			Rail.place(test.getLevel(), rail, CarKind.LUGGAGE, Direction.WEST);
			player.moveTo(Vec3.atBottomCenterOf(at(rail, 3, 2, 0)));
			player.setShiftKeyDown(true);
			use(player, at(rail, 3, 2, 1), Direction.NORTH, .5);
			test.assertTrue(HideInit.pose(player) == HideInit.BAG, "в стеллаж не лезет");
		});
		test.runAfterDelay(14, () -> {
			test.assertTrue(HideInit.pose(player) == HideInit.BAG, "вынесло из стеллажа");
			Rail.remove(test.getLevel(), rail.above(4));
		});
		test.runAfterDelay(18, () -> {
			test.assertTrue(HideInit.pose(player) == 0 && Hiding.of(player) == null, "вагона нет, а он всё прячется");
			// железный ящик и бочка в поезде больше ничего не значат
			test.assertTrue(HideInit.kind(Blocks.BARREL.defaultBlockState()) == 0 && HideInit.kind(Blocks.RED_NETHER_BRICK_SLAB.defaultBlockState()) == 0, "старое условие живо");
			end(test, rail, null, player);
			test.succeed();
		});
	}

	/** Прятался на полке и шумел: приходит по вагону, открывая двери, встаёт в проходе и стаскивает */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_pull", timeoutTicks = 900)
	public void pullsFromBunk(GameTestHelper test) {
		pulls(test, CarKind.COMPARTMENT, 3, Direction.UP, .375, HideInit.BUNK);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_pull_bag", timeoutTicks = 900)
	public void pullsFromUnderBunk(GameTestHelper test) {
		pulls(test, CarKind.COACH, 2, Direction.SOUTH, .2, HideInit.BAG);
	}

	private static void pulls(GameTestHelper test, CarKind kind, int along, Direction side, double high, int pose) {
		ServerLevel level = test.getLevel();
		BlockPos rail = car(test, kind), bunk = at(rail, along, 2, -1);
		ServerPlayer player = player(test, at(rail, kind == CarKind.COMPARTMENT ? along + 1 : along, 2, 0));
		player.setShiftKeyDown(true);
		use(player, bunk, side, high);
		player.setShiftKeyDown(false);
		test.assertTrue(HideInit.pose(player) == pose, "не спрятался");
		IntruderTestAccess.struck(level, player);
		Memory.Person person = Memory.of(level).person(player);
		person.resetNight(level);
		person.pulled = false;
		Intruder body = IntruderInit.TYPE.create(level);
		Vec3 from = Vec3.atBottomCenterOf(at(rail, along - 6, 2, kind == CarKind.COMPARTMENT ? 1 : 0));
		body.moveTo(from.x, from.y, from.z, 0, 0);
		level.addFreshEntity(body);
		new HuntAct(Stage.of(level, player, null, true), body.position()).begin(body);
		test.onEachTick(() -> {
			if (!person.pulled && body.isAlive() && body.act() != null && body.act().leaves()) {
				// бывает, что он честно не нашёл или передумал: это не про полку, пробует снова
				body.moveTo(from.x, from.y, from.z, 0, 0);
				new HuntAct(Stage.of(level, player, null, true), body.position()).begin(body);
			}
			if (test.getTick() % 10 == 0 && Hiding.of(player) != null && body.isAlive()) {
				body.senses().heard(player.position(), player, 24, Noise.Kind.VOICE);
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(person.pulled, "не вытащил: " + (body.act() instanceof HuntAct act ? act.state() : "нет") + " " + body.position().subtract(Vec3.atLowerCornerOf(rail)));
			test.assertTrue(Hiding.of(player) == null && !player.isPassenger(), "вытащил, а он всё прячется");
			end(test, rail, body, player);
		});
	}

	/** Ночная сцена поезда: двери настоящего вагона отъезжают по одной, с дальней к человеку, он идёт следом, а после сцены всё закрыто */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_local", timeoutTicks = 700)
	public void localTrain(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		BlockPos rail = car(test, CarKind.COMPARTMENT);
		ServerPlayer player = player(test, at(rail, 5, 2, 1));
		Act act = Trick.of("train").plan().apply(Stage.of(level, player, null, true));
		test.assertTrue(act != null, "нет плана в настоящем вагоне");
		Intruder body = IntruderInit.TYPE.create(level);
		body.setPos(act.entry());
		level.addFreshEntity(body);
		act.begin(body);
		java.util.List<String> order = new java.util.ArrayList<>();
		double[] near = {99, body.distanceTo(player)};
		test.onEachTick(() -> {
			if (!body.isAlive()) {
				return;
			}
			Rail.doors(level, rail).stream().filter(Rail.Door::open).map(Rail.Door::name).filter(name -> !order.contains(name)).forEach(order::add);
			near[0] = Math.min(near[0], body.distanceTo(player));
		});
		test.succeedWhen(() -> {
			test.assertTrue(body.isRemoved(), "сцена не кончилась, двери " + order);
			test.assertTrue(order.size() >= 4 && order.indexOf("door_c0") > order.indexOf("door_c1") && order.indexOf("door_c1") > order.indexOf("door_c2"), "двери не по очереди: " + order);
			test.assertTrue(order.stream().noneMatch(name -> name.matches("door_[fb][lr]")), "распахнул наружу: " + order);
			test.assertTrue(near[0] < near[1] - 5, "не подошёл: " + near[0] + " было " + near[1]);
			test.assertTrue(Rail.doors(level, rail).stream().noneMatch(Rail.Door::open), "двери не закрылись за ним");
			end(test, rail, body, player);
		});
	}

	private static final class Walk extends Act {
		private final Vec3 to;
		private final boolean guided;
		Guide.State state = Guide.State.THINKS;

		Walk(ServerLevel level, ServerPlayer target, Vec3 to, boolean guided) {
			super("walk", level, target);
			this.to = to;
			this.guided = guided;
		}

		@Override
		public Vec3 stage() {
			return to;
		}

		@Override
		protected boolean posing() {
			return true;
		}

		@Override
		protected void run() {
			if (state == Guide.State.THERE) {
				return;
			}
			if (guided) {
				state = me.guide().toward(to, Intruder.WALK, .6, Search.Style.RUSH);
			} else {
				if (at % 10 == 1) {
					me.go(to, Intruder.WALK);
				}
				state = me.position().distanceTo(to) < .8 ? Guide.State.THERE : Guide.State.GOES;
			}
		}
	}

	/** С перрона через тамбур и коридор в дальнее купе: сам открывает двери и не проходит сквозь борт */
	private static void walks(GameTestHelper test, boolean guided) {
		ServerLevel level = test.getLevel();
		BlockPos rail = car(test, CarKind.COMPARTMENT);
		ServerPlayer far = test.makeMockServerPlayerInLevel();
		far.setGameMode(GameType.CREATIVE);
		far.getAbilities().flying = true;
		far.moveTo(rail.getX(), rail.getY() + 30, rail.getZ());
		Intruder body = IntruderInit.TYPE.create(level);
		Vec3 from = Vec3.atBottomCenterOf(at(rail, -6, 2, 4));
		body.moveTo(from.x, from.y, from.z, 0, 0);
		Walk walk = new Walk(level, far, Vec3.atBottomCenterOf(at(rail, 4, 2, 0)), guided);
		walk.begin(body);
		level.addFreshEntity(body);
		int[] through = {0};

		test.onEachTick(() -> {
			// середина тела ни разу не оказалась в стенке или полке
			if (body.isAlive() && !level.noCollision(body, body.getBoundingBox().deflate(.12, .1, .12))) {
				through[0]++;
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(walk.state == Guide.State.THERE, "не дошёл: " + walk.state + " " + body.position().subtract(Vec3.atLowerCornerOf(rail)) + " " + body.guide().report()
					+ " " + (body.getNavigation().getPath() == null ? "без пути" : body.getNavigation().getPath().getEndNode().asBlockPos().subtract(rail)));
			test.assertTrue(through[0] == 0, "шёл сквозь стенку: " + through[0]);
			test.assertTrue(Rail.doors(level, rail).stream().filter(Rail.Door::open).count() == 2, "открыл не те двери: "
					+ Rail.doors(level, rail).stream().filter(Rail.Door::open).map(Rail.Door::name).toList());
			end(test, rail, body, far);
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_guide", timeoutTicks = 500)
	public void guideWalksThroughCar(GameTestHelper test) {
		walks(test, true);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_train_walk", timeoutTicks = 500)
	public void walksThroughCar(GameTestHelper test) {
		walks(test, false);
	}
}
