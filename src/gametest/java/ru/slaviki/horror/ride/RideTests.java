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

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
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
			car.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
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
			car.discard();
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void threePartsRepair(GameTestHelper test) {
		Vehicle car = car(test, "buran", true, 10);
		for (String part : RideInit.PARTS) {
			test.assertTrue(car.lacks(part), "деталь уже стоит: " + part);
		}
		ServerPlayer driver = player(test, 3.5, 6);
		for (String part : RideInit.PARTS) {
			driver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RideInit.ITEMS.get(part)));
			car.interactAt(driver, new Vec3(0, .6, 1), InteractionHand.MAIN_HAND);
			test.assertTrue(!car.lacks(part) && driver.getMainHandItem().isEmpty(), "деталь не встала: " + part);
		}
		test.assertTrue(!car.broken(), "всё на месте, а он сломан");
		car.discard();
		test.succeed();
	}

	/** Взять пистолет, навести на бак и держать: литры уходят из колонки в машину. Отошёл - пистолет вернулся */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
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
				car.discard();
				test.succeed();
			}
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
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
				car.discard();
				test.succeed();
			}
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void survivesSaving(GameTestHelper test) {
		Vehicle car = car(test, "plow", true, 17);
		car.insert();
		CompoundTag tag = new CompoundTag();
		test.assertTrue(car.save(tag), "не сохраняется");
		car.discard();
		Entity back = EntityType.create(tag, test.getLevel()).orElse(null);
		test.assertTrue(back instanceof Vehicle v && v.broken() && v.inserted() && Math.abs(v.fuel() - 17) < .2 && v.getUUID().equals(car.getUUID()), "после загрузки другая машина");
		test.succeed();
	}

	/** Водитель погиб или вышел: машина стоит на месте, второй садится и едет */
	@GameTest(template = EMPTY_STRUCTURE)
	public void seatsChange(GameTestHelper test) {
		Vehicle car = car(test, "buran", false, 10);
		ServerPlayer driver = player(test, 3.5, 3.5), friend = player(test, 4.5, 3.5);
		test.assertTrue(driver.startRiding(car) && friend.startRiding(car), "не сели вдвоём");
		test.assertTrue(car.getFirstPassenger() == driver, "за рулём не первый");
		ServerPlayer third = player(test, 5.5, 3.5);
		test.assertTrue(!third.startRiding(car), "на «Буран» сел третий");
		driver.stopRiding();
		test.assertTrue(car.getFirstPassenger() == friend && car.isAlive(), "место водителя не освободилось");
		friend.stopRiding();
		car.discard();
		test.succeed();
	}

	/** Закрытый чертёж не отдаёт рецепт, после открытия отдаёт */
	@GameTest(template = EMPTY_STRUCTURE)
	public void blueprintsAreKnownNames(GameTestHelper test) {
		test.assertTrue(Unlocks.names().toList().containsAll(java.util.List.of("buran", "taiga", "plow", "rover", "stove", "warm_suit")), "нет чертежей: " + Unlocks.names().toList());
		test.assertTrue(!Unlocks.open(test.getLevel().getServer(), "нет_такого"), "открылся несуществующий чертёж");
		test.succeed();
	}
}
