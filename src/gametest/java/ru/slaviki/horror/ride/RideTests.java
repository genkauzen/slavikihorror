package ru.slaviki.horror.ride;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import io.netty.buffer.Unpooled;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.ride.RideInit.Control;

/** Техника на сервере: ремонт, ключ, стартер, колонка, канистра, сохранение, двое водителей */
@SuppressWarnings("removal")
public class RideTests implements FabricGameTest {
	private static ServerPlayer player(GameTestHelper test, double x, double z) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		Vec3 at = test.absoluteVec(new Vec3(x, 2, z));
		player.moveTo(at.x, at.y, at.z, 0, 0);
		return player;
	}

	private static Vehicle car(GameTestHelper test, String kind, boolean broken, double fuel) {
		for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
		return Vehicles.spawn(test.getLevel(), kind, test.absolutePos(new BlockPos(3, 2, 3)), 0, broken, fuel, false);
	}

	/** Держать стартер, пока не схватит, и отпустить */
	private static void crank(GameTestHelper test, ServerPlayer driver, Vehicle car, Runnable then) {
		car.control(driver, Control.PRESS);      // ключ
		test.assertTrue(car.inserted(), "ключ не вошёл");
		car.control(driver, Control.PRESS);      // зажигание
		car.control(driver, Control.PRESS);      // стартер
		boolean[] done = {false};
		test.onEachTick(() -> {
			if (!done[0] && car.caught()) {
				done[0] = true;
				car.control(driver, Control.RELEASE);
				then.run();
			}
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "ride_startsWithItsKey")
	public void startsWithItsKey(GameTestHelper test) {
		Vehicle car = car(test, "buran", false, 10);
		ServerPlayer driver = player(test, 3.5, 3.5), friend = player(test, 5.5, 3.5);
		friend.getInventory().add(new ItemStack(RideInit.ITEMS.get("key")));
		car.control(friend, Control.PRESS);
		test.assertTrue(!car.inserted(), "завёлся чужим ключом");
		driver.getInventory().add(car.key());
		driver.startRiding(car, true);
		crank(test, driver, car, () -> {
			test.assertTrue(car.engine(), "схватил, но не завёлся");
			test.assertTrue(driver.getInventory().items.stream().noneMatch(stack -> stack.is(RideInit.ITEMS.get("key"))), "ключ остался в кармане");
			ItemStack key = car.takeKey();
			test.assertTrue(!key.isEmpty() && !car.engine() && !car.inserted(), "ключ вынули, а мотор работает");
			car.kill();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_earlyReleaseStalls")
	public void earlyReleaseStalls(GameTestHelper test) {
		Vehicle car = car(test, "taiga", false, 10);
		ServerPlayer driver = player(test, 3.5, 3.5);
		driver.getInventory().add(car.key());
		for (int i = 0; i < 3; i++) {
			car.control(driver, Control.PRESS);
		}
		test.runAfterDelay(3, () -> {
			car.control(driver, Control.RELEASE);
			test.assertTrue(!car.engine() && !car.cranking() && car.ignition(), "отпустили рано, а он завёлся");
			car.kill();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_threePartsRepair")
	public void threePartsRepair(GameTestHelper test) {
		Vehicle car = car(test, "buran", true, 10);
		for (String part : java.util.List.of("plug", "hose", "belt")) {
			test.assertTrue(car.lacks(part), "деталь уже стоит: " + part);
		}
		ServerPlayer driver = player(test, 3.5, 6);
		for (String part : java.util.List.of("plug", "hose", "belt")) {
			driver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RideInit.ITEMS.get(part)));
			car.interactAt(driver, new Vec3(0, .6, 1), InteractionHand.MAIN_HAND);
			test.assertTrue(!car.lacks(part) && driver.getMainHandItem().isEmpty(), "деталь не встала: " + part);
		}
		test.assertTrue(!car.broken(), "всё на месте, а он сломан");
		car.kill();
		test.succeed();
	}

	/** Взять пистолет, навести на бак и держать: литры уходят из колонки в машину. Отошёл - пистолет вернулся */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120, batch = "ride_pumpPours")
	public void pumpPours(GameTestHelper test) {
		BlockPos at = new BlockPos(1, 2, 1);
		test.setBlock(at, Pumps.BLOCK);
		BlockPos pump = test.absolutePos(at);
		Vehicle car = car(test, "buran", false, 1);
		ServerPlayer who = player(test, 3.5, .6);
		test.getBlockState(at).useWithoutItem(test.getLevel(), who, new BlockHitResult(pump.getCenter(), Direction.UP, pump, false));
		test.assertTrue(Pumps.hasSupply(who), "пистолет не взялся");
		float before = Pumps.fill(test.getLevel(), pump, 0);
		int[] tick = {0};
		test.onEachTick(() -> {
			if (tick[0]++ < 30) {
				who.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, car.position().add(0, .6, -.7));
				Pumps.pour(who, car.getId());
			} else if (tick[0] == 32) {
				float poured = car.fuel() - 1, left = before - Pumps.fill(test.getLevel(), pump, 0);
				test.assertTrue(poured > 2 && Math.abs(poured - left) < .2, "в баке прибавилось " + poured + ", из колонки ушло " + left);
				who.moveTo(pump.getX() + 20, pump.getY(), pump.getZ());
			} else if (tick[0] == 36) {
				test.assertTrue(!Pumps.hasSupply(who), "ушёл за двадцать блоков с пистолетом в руке");
				car.kill();
				test.succeed();
			}
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_canisterPours")
	public void canisterPours(GameTestHelper test) {
		Vehicle car = car(test, "rover", false, 0);
		ServerPlayer who = player(test, 3.5, .9);
		who.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RideInit.ITEMS.get("canister")));
		int[] tick = {0};
		test.onEachTick(() -> {
			if (tick[0]++ < 20) {
				who.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, car.position().add(0, .9, -1));
				Pumps.pour(who, car.getId());
			} else if (tick[0] == 22) {
				test.assertTrue(car.fuel() > 2, "из канистры не льётся: " + car.fuel());
				car.kill();
				test.succeed();
			}
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_survivesSaving")
	public void survivesSaving(GameTestHelper test) {
		Vehicle car = car(test, "plow", true, 17);
		car.insert();
		CompoundTag tag = new CompoundTag();
		test.assertTrue(car.save(tag), "не сохраняется");
		car.kill();
		Entity back = EntityType.create(tag, test.getLevel()).orElse(null);
		test.assertTrue(back instanceof Vehicle v && v.broken() && v.inserted() && Math.abs(v.fuel() - 17) < .2 && v.getUUID().equals(car.getUUID()), "после загрузки другая машина");
		test.succeed();
	}

	/** Водитель погиб или вышел: машина стоит на месте, второй садится и едет */
	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_seatsChange")
	public void seatsChange(GameTestHelper test) {
		Vehicle car = car(test, "buran", false, 10);
		ServerPlayer driver = player(test, 3.5, 3.5), friend = player(test, 4.5, 3.5);
		test.assertTrue(driver.startRiding(car) && friend.startRiding(car), "не сели вдвоём");
		test.assertTrue(car.seatOf(driver) == 0 && car.seatOf(friend) == 1 && car.getControllingPassenger() == driver, "места или водитель перепутаны");
		ServerPlayer third = player(test, 5.5, 3.5);
		test.assertTrue(!third.startRiding(car), "на «Буран» сел третий");
		driver.stopRiding();
		test.assertTrue(car.getFirstPassenger() == friend && car.isAlive(), "место водителя не освободилось");
		friend.stopRiding();
		car.kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_seatsUseAimPoint")
	public void seatsUseAimPoint(GameTestHelper test) {
		Vehicle car = car(test, "rover", false, 10);
		ServerPlayer passenger = player(test, 4, 4);
		car.setYRot(90);
		car.interactAt(passenger, new Vec3(-.65, .7, .51), InteractionHand.MAIN_HAND);
		test.assertTrue(car.seatOf(passenger) == 1, "занялось место не у выбранного борта");
		car.kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_impactThresholdsAndFuelRates")
	public void impactThresholdsAndFuelRates(GameTestHelper test) {
		Vehicle car = car(test, "buran", false, 20);
		test.setBlock(new BlockPos(3, 3, 5), Blocks.STONE);
		car.impact(14, car.forward());
		test.assertTrue(!car.broken(), "лёгкий толчок выбил деталь");
		car.impact(35, car.forward());
		test.assertTrue(car.broken(), "удар на 35 км/ч не повредил машину");
		test.assertTrue(Vehicle.fuelInterval(Vehicles.Kind.BURAN) == 84
				&& Vehicle.fuelInterval(Vehicles.Kind.PLOW) == 108 && Vehicle.fuelInterval(Vehicles.Kind.ROVER) == 72,
				"неверный расход по типу машины");
		car.kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_pumpStockIsSixtyLitres")
	public void pumpStockIsSixtyLitres(GameTestHelper test) {
		BlockPos at = new BlockPos(1, 2, 1);
		test.setBlock(at, Pumps.BLOCK);
		test.assertTrue(Pumps.fill(test.getLevel(), test.absolutePos(at), 100) == 60, "колонка запасла больше 60 л");
		test.succeed();
	}

	/** Закрытый чертёж не отдаёт рецепт, после открытия отдаёт */
	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_blueprintsAreKnownNames")
	public void blueprintsAreKnownNames(GameTestHelper test) {
		test.assertTrue(Unlocks.names().toList().containsAll(java.util.List.of("buran", "taiga", "plow", "rover", "still", "wire", "stove", "warm_suit")), "нет чертежей: " + Unlocks.names().toList());
		test.assertTrue(!Unlocks.open(test.getLevel().getServer(), "нет_такого"), "открылся несуществующий чертёж");
		test.succeed();
	}

	private static void sendImpact(ServerPlayer driver, Vehicle car, float lost) {
		var buf = new FriendlyByteBuf(Unpooled.buffer());
		try {
			RideInit.Impact.CODEC.encode(buf, new RideInit.Impact(car.getId(), lost));
			RideInit.Impact.CODEC.decode(buf).receive(driver);
		} finally {
			buf.release();
		}
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_driverImpactPacket")
	public void driverImpactPacket(GameTestHelper test) {
		Vehicle car = car(test, "taiga", false, 40);
		ServerPlayer driver = player(test, 3, 3);
		driver.startRiding(car, true);
		// У нового игрока 60 тиков защиты от урона.
		test.runAfterDelay(65, () -> {
			car.tick();
			car.setPos(car.position().add(0, 0, .72));
			car.tick();
			sendImpact(driver, car, 50);
			test.assertTrue(!car.dented(), "удар без стены");
			test.setBlock(new BlockPos(3, 2, 5), Blocks.STONE);
			sendImpact(driver, car, 50);
			test.assertTrue(!car.dented(), "ступенька вызвала удар");
			test.setBlock(new BlockPos(3, 3, 5), Blocks.STONE);
			sendImpact(driver, car, Float.NaN);
			sendImpact(driver, car, 59);
			sendImpact(player(test, 5, 5), car, 50);
			test.assertTrue(!car.dented(), "сервер принял ложный удар");
			float hp = driver.getHealth();
			sendImpact(driver, car, 50);
			sendImpact(driver, car, 50);
			int missing = 0;
			for (int i = 0; i < 6; i++) if (car.missing(i)) missing++;
			test.assertTrue(car.dented() && missing == 2 && driver.getHealth() < hp, "удар, урон или защита не сработали");
			car.kill();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_passengerBeforeDriverAndReconnect")
	public void passengerBeforeDriverAndReconnect(GameTestHelper test) {
		Vehicle car = car(test, "rover", false, 10);
		var driver = player(test, 3, 3);
		var friend = player(test, 4, 4);
		test.assertTrue(car.board(friend, 3) && car.board(driver, 0), "не сели");
		car.disconnect(friend);
		car.disconnect(driver);
		test.assertTrue(car.getControllingPassenger() == null, "водитель остался");
		RideInit.resume(friend);
		test.assertTrue(car.seatOf(friend) == 3 && car.getControllingPassenger() == null, "пассажир стал водителем");
		RideInit.resume(driver);
		test.assertTrue(car.seatOf(driver) == 0 && car.getControllingPassenger() == driver, "потеряно место водителя");
		car.changeSeat(friend, 1);
		car.changeSeat(driver, 1);
		test.assertTrue(car.seatOf(friend) == 1 && car.seatOf(driver) == 0, "занятое место отдали другому");
		car.kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_storyRider")
	public void storyRider(GameTestHelper test) {
		Vehicle car = car(test, "buran", false, 10);
		var dummy = EntityType.ARMOR_STAND.create(test.getLevel());
		dummy.startRiding(car, true);
		test.assertTrue(car.seatOf(dummy) == 1 && car.getControllingPassenger() == null, "попутчик занял руль");
		car.kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_oldFlags")
	public void oldFlags(GameTestHelper test) {
		var car = Vehicles.Kind.PLOW.type.create(test.getLevel());
		var tag = new CompoundTag();
		tag.putInt("State", 1 | 2 | 8 | 2048 | 4096 | 8192);
		tag.putInt("Fuel", 174);
		car.readAdditionalSaveData(tag);
		test.assertTrue(car.inserted() && car.ignition() && car.lights() && car.missing(0) && car.missing(1) && car.missing(2)
				&& !car.locked() && !car.missing(3) && !car.missing(4) && !car.missing(5) && car.fuel() == 17.4f, "старые флаги сдвинулись");
		tag.putInt("State", 8 | 16384);
		car.readAdditionalSaveData(tag);
		test.assertTrue(!car.lights(), "горит разбитая фара");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_returnFromVoid")
	public void returnFromVoid(GameTestHelper test) {
		var level = test.getLevel();
		Vehicle car = car(test, "buran", false, 40);
		var id = car.getUUID();
		long now = level.getGameTime();
		car.setPos(car.getX(), level.getMinBuildHeight() - 100, car.getZ());
		car.checkBelowWorld();
		test.assertTrue(car.isRemoved(), "машина осталась в пустоте");
		var saved = Fleet.of(level).save(new CompoundTag(), level.registryAccess());
		var data = Fleet.load(saved, level.registryAccess());
		var base = test.absolutePos(new BlockPos(3, 2, 3)).east(8);
		data.recover(level, now + 23999, base);
		test.assertTrue(level.getEntity(id) == null, "слишком ранний возврат");
		data.recover(level, now + 24000, base);
		test.assertTrue(level.getEntity(id) instanceof Vehicle v && v.broken() && v.fuel() == 0
				&& v.blockPosition().equals(base.west(8)), "машина с прежним UUID не вернулась");
		level.getEntity(id).kill();
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_stillToCanister")
	public void stillToCanister(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos at = new BlockPos(2, 2, 2);
		for (int i = 0; i < 4; i++) test.setBlock(at.offset(i % 2, i / 2, 0), Still.part(Direction.SOUTH, i));
		var boiler = (Still.Boiler)level.getBlockEntity(test.absolutePos(at));
		var p = player(test, 3, 4);
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL, 8));
		boiler.use(p, false);
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
		boiler.use(p, false);
		test.assertTrue(p.getMainHandItem().is(Items.BUCKET), "не вернул ведро");
		var can = new ItemStack(RideInit.ITEMS.get("canister"));
		CustomData.update(DataComponents.CUSTOM_DATA, can, tag -> tag.putInt("Gas", 0));
		p.setItemInHand(InteractionHand.MAIN_HAND, can);
		boiler.use(p, true);
		test.assertTrue(p.getMainHandItem().isEmpty(), "канистра не поставилась");
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
		boiler.use(p, false);
		test.assertTrue(boiler.getBlockState().getLightEmission() == 9, "аппарат не зажёгся");
		boiler.advance(1800);
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		boiler.use(p, true);
		test.assertTrue(p.getInventory().items.stream().anyMatch(item -> item.is(RideInit.ITEMS.get("canister"))
				&& Pumps.Canister.amount(item) == 100), "из восьми углей не вышло 10 л");
		// Древесный уголь вдвое слабее: 8 штук = 5 л в собственный бак.
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHARCOAL, 8));
		boiler.use(p, false);
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FLINT_AND_STEEL));
		boiler.use(p, false);
		boiler.advance(1800);
		var can2 = new ItemStack(RideInit.ITEMS.get("canister"));
		CustomData.update(DataComponents.CUSTOM_DATA, can2, tag -> tag.putInt("Gas", 0));
		p.setItemInHand(InteractionHand.MAIN_HAND, can2);
		boiler.use(p, false);
		test.assertTrue(Pumps.Canister.amount(can2) == 50, "древесный уголь дал не 5 л: " + Pumps.Canister.amount(can2));
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "ride_wireAndLockDisconnect")
	public void wireAndLockDisconnect(GameTestHelper test) {
		Vehicle car = car(test, "rover", false, 20);
		var driver = player(test, 3, 3);
		test.assertTrue(car.board(driver, 0), "не сел");
		car.control(driver, Control.LOCK);
		test.assertTrue(car.locked(), "двери не заперлись");
		car.disconnect(driver);
		test.assertTrue(!car.locked(), "пустая машина осталась запертой после выхода");
		car.setBroken(true);
		// Проволока на капоте снимает поломку временно; следующий удар от 15 км/ч возвращает её.
		driver.moveTo(car.getX(), car.getY(), car.getZ() + 2.2, 180, 15);
		driver.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, car.position().add(0, .9, 1.1));
		driver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RideInit.ITEMS.get("wire"), 3));
		for (int i = 0; i < 60; i++) {
			car.tickCount++;     // вне мира счётчик сам не идёт
			car.tick();
			car.hold(driver);
		}
		test.assertTrue(!car.missing(0) && driver.getMainHandItem().getCount() == 2, "проволока не починила деталь");
		driver.moveTo(car.getX() + 3, car.getY(), car.getZ(), 0, 0);
		test.setBlock(new BlockPos(3, 3, 5), Blocks.STONE);      // стена вплотную к бамперу, а не через блок от него
		car.impact(20, car.forward());
		test.assertTrue(car.missing(0), "временный ремонт не слетел при ударе");
		car.kill();
		test.succeed();
	}
}
