package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.ride.RideInit;
import ru.slaviki.horror.ride.Still;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles;

/** Что он на самом деле делает с машиной и самогонным аппаратом, а не показывает декорацией */
@SuppressWarnings("removal")
public class GarageTests implements FabricGameTest {
	private static final int FOUND = 16 * 24000;

	private static void floor(GameTestHelper test) {
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) for (int y = 1; y < 6; y++) {
			test.setBlock(x, y, z, y == 1 ? Blocks.STONE : Blocks.AIR);
		}
	}

	private static ServerPlayer player(GameTestHelper test, double x, double z) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		Vec3 at = test.absoluteVec(new Vec3(x, 2, z));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		return player;
	}

	private static void play(GameTestHelper test, LocalAct.Scene scene, ServerPlayer who) {
		ServerLevel level = test.getLevel();
		Act act = Trick.of(scene.id()).plan().apply(Stage.of(level, who, null, true));
		test.assertTrue(act != null, "нет плана " + scene);
		Intruder body = IntruderInit.TYPE.create(level);
		body.setPos(act.entry());
		level.addFreshEntity(body);
		act.begin(body);
		for (int i = 0; i < 900 && !body.isRemoved(); i++) act.step();
		act.undo();
		body.discard();
	}

	private static int missing(Vehicle car) {
		int n = 0;
		for (int i = 0; i < RideInit.PARTS.length; i++) if (car.missing(i)) n++;
		return n;
	}

	/** Поздняя ночь главы; возвращает, как всё вернуть */
	private static Runnable late(ServerLevel level, long day) {
		Memory memory = Memory.of(level);
		long time = level.getDayTime(), pluck = memory.pluckAt;
		long seen = memory.observed;
		level.setDayTime(day * 24000 + 18000);
		memory.pluckAt = 0;
		memory.observed = FOUND * 2;
		return () -> {
			level.setDayTime(time);
			memory.pluckAt = pluck;
			memory.observed = seen;
		};
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, batch = "slaviki_garage1")
	public void garageOpensHoodPullsPartAndShutsTap(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		floor(test);
		BlockPos still = test.absolutePos(new BlockPos(1, 2, 6));
		var state = Still.BLOCK.defaultBlockState();
		level.setBlockAndUpdate(still, state);
		Still.BLOCK.setPlacedBy(level, still, state, null, ItemStack.EMPTY);
		Vehicle car = Vehicles.spawn(level, "rover", test.absolutePos(new BlockPos(4, 2, 3)), 0, false, 5, false);
		ServerPlayer who = player(test, 1.5, 1.5);
		Runnable back = late(level, 4);
		AABB around = new AABB(car.blockPosition()).inflate(8);
		try {
			play(test, LocalAct.Scene.GARAGE, who);
			test.assertTrue(car.hooded(), "капот закрыт");
			test.assertTrue(missing(car) == 1, "вынуто деталей: " + missing(car));
			var lies = level.getEntitiesOfClass(ItemEntity.class, around);
			test.assertTrue(lies.size() == 1, "рядом лежит предметов: " + lies.size());
			int part = 0;
			for (int i = 0; i < RideInit.PARTS.length; i++) if (car.missing(i)) part = i;
			test.assertTrue(part != 0 && lies.getFirst().getItem().is(RideInit.ITEMS.get(RideInit.PARTS[part])), "свечу не трогает, а лежать должно то, чего нет в машине");
			test.assertTrue(Still.shut(level, still), "кран аппарата открыт");

			lies.forEach(ItemEntity::discard);
			play(test, LocalAct.Scene.GARAGE, who);
			test.assertTrue(missing(car) == 1, "раненую машину разбирает дальше");

			// целая машина, но трёх дней ещё не прошло
			Vehicle other = Vehicles.spawn(level, "rover", test.absolutePos(new BlockPos(4, 2, 3)), 0, false, 5, false);
			car.discard();
			play(test, LocalAct.Scene.GARAGE, who);
			test.assertTrue(missing(other) == 0, "вынул вторую деталь раньше, чем через три дня");
			other.discard();

			BlockPos tap = still.relative(state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING).getCounterClockWise());
			level.getBlockState(tap).useWithoutItem(level, who, new BlockHitResult(tap.getCenter(), Direction.UP, tap, false));
			test.assertTrue(!Still.shut(level, still), "кран не открывается рукой");
		} finally {
			back.run();
			level.getEntitiesOfClass(ItemEntity.class, around).forEach(ItemEntity::discard);
			level.getEntitiesOfClass(Vehicle.class, around).forEach(Vehicle::discard);
			level.getServer().getPlayerList().remove(who);
		}
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, batch = "slaviki_garage2")
	public void firstNightCarStaysWhole(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		floor(test);
		Vehicle car = Vehicles.spawn(level, "rover", test.absolutePos(new BlockPos(4, 2, 3)), 0, false, 5, false);
		ServerPlayer who = player(test, 1.5, 1.5);
		Runnable back = late(level, 0);
		try {
			play(test, LocalAct.Scene.GARAGE, who);
			test.assertTrue(car.hooded() && missing(car) == 0, "в первую ночь вынул деталь: " + missing(car));
			who.setShiftKeyDown(false);
			car.interactAt(who, car.forward().scale(1.2).add(0, 1, 0), InteractionHand.MAIN_HAND);
			test.assertTrue(!car.hooded(), "капот не закрывается рукой");
		} finally {
			back.run();
			car.discard();
			level.getServer().getPlayerList().remove(who);
		}
		test.succeed();
	}

	/** Обходит ручки настоящими шагами, поэтому сцена идёт своим ходом, тик за тиком */
	private static void handles(GameTestHelper test, boolean late) {
		ServerLevel level = test.getLevel();
		floor(test);
		Vehicle car = Vehicles.spawn(level, "rover", test.absolutePos(new BlockPos(4, 2, 4)), 0, false, 5, false);
		ServerPlayer who = player(test, 1.5, 1.5);
		test.assertTrue(who.startRiding(car, true), "не сел");
		Runnable back = late(level, late ? 4 : 0);
		if (!late) Memory.of(level).observed = 0;
		Act act = Trick.of(LocalAct.Scene.HANDLES.id()).plan().apply(Stage.of(level, who, null, true));
		test.assertTrue(act != null, "нет плана");
		Intruder body = IntruderInit.TYPE.create(level);
		body.setPos(act.entry());
		level.addFreshEntity(body);
		act.begin(body);
		test.onEachTick(() -> {
			if (!body.isRemoved()) {
				act.step();
				return;
			}
			try {
				test.assertTrue(car.missing(4) == late, late ? "поздней ночью стекло цело" : "стекло выбито в первую же ночь");
			} finally {
				back.run();
				who.stopRiding();
				car.discard();
				level.getServer().getPlayerList().remove(who);
			}
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, timeoutTicks = 900, batch = "slaviki_garage3")
	public void handlesSpareGlassEarly(GameTestHelper test) {
		handles(test, false);
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true, timeoutTicks = 900, batch = "slaviki_garage4")
	public void handlesBreakGlassLate(GameTestHelper test) {
		handles(test, true);
	}
}
