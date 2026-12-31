package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.signal.BellLine;
import ru.slaviki.horror.signal.Decoy;
import ru.slaviki.horror.signal.Signals;

/** Ракета, колокольчик на леске и обманка */
public class SignalTests implements FabricGameTest {
	private static ArmorStand stand(DoubleTests.Yard yard, Vec3 at) {
		ArmorStand stand = new ArmorStand(yard.level, at.x, at.y, at.z);
		yard.level.addFreshEntity(stand);
		return stand;
	}

	/** Обманку собирают Лоскутом по одетой стойке, он приходит к ней, обнимает и рвёт. Людей не трогает. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1300, batch = "slaviki_signal1")
	public void tearsTheDecoy(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		ArmorStand stand = stand(yard, yard.at(10, 24));
		yard.target.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Badges.SCRAP, 2));
		float health = yard.target.getHealth() + yard.friend.getHealth();
		boolean[] hugged = {false};
		Memory.of(yard.level).decoys = 0;      // эту уловку он видит впервые
		yard.later(10, () -> {
			UseEntityCallback.EVENT.invoker().interact(yard.target, yard.level, InteractionHand.MAIN_HAND, stand, null);
			yard.check(!Decoy.is(stand) && Decoy.near(yard.level, yard.target.position()) == null, "голая стойка сошла за человека");
			stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
			UseEntityCallback.EVENT.invoker().interact(yard.target, yard.level, InteractionHand.MAIN_HAND, stand, null);
			yard.check(Decoy.near(yard.level, yard.target.position()) == stand && stand.isShowArms(), "обманка не собралась");
			DecoyAct act = DecoyAct.plan(Stage.of(yard.level, yard.target, null, true));
			yard.check(act != null, "у обманки нет места");
			String problem = Director.of(yard.level.getServer()).enter(act, yard.at(10, 42), true);
			yard.check(problem == null, "не вышел: " + problem);
			yard.each(() -> {
				hugged[0] |= act.hugs();
				if (stand.isRemoved()) {
					yard.check(hugged[0], "порвал, не обняв");
					yard.check(act.leaves(), "порвал и остался");
					yard.check(yard.target.getHealth() + yard.friend.getHealth() == health, "тронул людей");
					var left = yard.level.getEntitiesOfClass(ItemEntity.class, new AABB(stand.position(), stand.position()).inflate(4));
					yard.check(left.stream().anyMatch(i -> i.getItem().is(Items.ARMOR_STAND)) && left.stream().noneMatch(i -> i.getItem().is(Items.LEATHER_CHESTPLATE)), "осталось не то: " + left);
					left.forEach(Entity::discard);
					yard.end();
					test.succeed();
				}
			});
		});
		yard.later(1250, () -> {
			stand.discard();
			yard.check(false, "не дошёл до обманки, обнял " + hugged[0]);
		});
	}

	/** Первая ракета за ночь гонит его, вторая зовёт к тому, кто пустил */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "slaviki_signal2")
	public void secondFlareCalls(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 0);
		ArmorStand stand = stand(yard, yard.at(10, 24));
		stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		Decoy.tie(stand, new ItemStack(Badges.SCRAP));
		yard.later(10, () -> {
			Director director = Director.of(yard.level.getServer());
			director.quench();
			DecoyAct act = DecoyAct.plan(Stage.of(yard.level, yard.target, null, true));
			String problem = director.enter(act, yard.at(10, 42), true);
			yard.check(problem == null, "не вышел: " + problem);
			yard.later(20, () -> {
				director.flare(yard.target.position(), yard.friend);
				yard.check(act.leaves(), "ракета не прогнала");
				yard.check(!director.wants(yard.friend), "первая ракета уже зовёт");
				director.flare(yard.target.position(), yard.friend);
				yard.check(director.wants(yard.friend), "вторая ракета не зовёт");
				director.quench();
				stand.discard();
				yard.end();
				test.succeed();
			});
		});
	}

	/** Звенит от зверя и человека, молчит под Shift, а он после трёх раз перешагивает */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_signal3")
	public void bellLearnsHim(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos at = new BlockPos(4, 2, 4), pos = test.absolutePos(at);
		test.setBlock(at.below(), Blocks.STONE);
		test.setBlock(at, Signals.BELL);
		Vec3 middle = Vec3.atBottomCenterOf(pos);
		var rabbit = EntityType.RABBIT.create(level);
		rabbit.moveTo(middle);
		test.assertTrue(rings(level, pos, rabbit), "заяц не звенит");
		var player = test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
		player.moveTo(middle);
		test.assertTrue(rings(level, pos, player), "человек не звенит");
		player.setShiftKeyDown(true);
		test.assertTrue(!rings(level, pos, player), "на Shift не перешагнул");
		Intruder him = IntruderInit.TYPE.create(level);
		him.moveTo(middle);
		int heard = 0;
		for (int i = 0; i < 6; i++) {
			heard += rings(level, pos, him) ? 1 : 0;
		}
		test.assertTrue(heard == 3, "он задел леску раз: " + heard);
		test.assertTrue(rings(level, pos, rabbit), "после него леска молчит для всех");
		test.succeed();
	}

	private static boolean rings(net.minecraft.server.level.ServerLevel level, BlockPos pos, Entity by) {
		level.setBlock(pos, level.getBlockState(pos).setValue(BellLine.RINGS, false), 2);
		level.getBlockState(pos).entityInside(level, pos, by);
		return level.getBlockState(pos).getValue(BellLine.RINGS);
	}
}
