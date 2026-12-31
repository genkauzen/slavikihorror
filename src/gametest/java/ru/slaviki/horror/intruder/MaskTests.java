package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Threats;

/** Прибор не узнаёт его в чужом облике, а помехи от него слабые */
public class MaskTests implements FabricGameTest {
	@GameTest(template = EMPTY_STRUCTURE)
	public void deviceTakesHimForFriend(GameTestHelper test) {
		var level = test.getLevel();
		Intruder me = IntruderInit.TYPE.create(level);
		Vec3 at = test.absoluteVec(new Vec3(2.5, 2.0, 2.5));
		me.moveTo(at.x, at.y, at.z, 0, 0);
		level.addFreshEntity(me);
		test.assertTrue(!Threats.masked(me), "без облика считается своим");
		test.assertTrue(Threats.interference(level, at) > .5f, "без маски нет помех");
		me.mimic(java.util.UUID.randomUUID());
		test.assertTrue(Threats.masked(me), "в чужом облике датчик его узнал");
		test.assertTrue(Threats.interference(level, at) == 0f, "на мимика всё ещё идут помехи");
		me.discard();
		test.succeed();
	}

	/** Мерцание одинаковое у всех, гаснет и вспыхивает, но не слепит и не пропадает совсем */
	@GameTest(template = EMPTY_STRUCTURE)
	public void flickerIsShared(GameTestHelper test) {
		int dark = 0, bright = 0;
		for (long t = 0; t < 2000; t++) {
			float power = Flicker.power(t);
			test.assertTrue(power >= 0 && power <= 1 && power == Flicker.power(t), "яркость " + power);
			dark += power < .2f ? 1 : 0;
			bright += power > .5f ? 1 : 0;
		}
		test.assertTrue(dark > 500 && bright > 500, "мерцает не так: темно " + dark + ", светло " + bright);
		test.succeed();
	}

	/** На два мигания двойник отвечает тремя: по этому его и узнают */
	@GameTest(template = EMPTY_STRUCTURE, batch = "maskBlinks", timeoutTicks = 400)
	public void blinksOnceTooMany(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 16);
		var lamp = new net.minecraft.world.item.ItemStack(ru.slaviki.horror.gear.Flashlight.ITEM);
		yard.friend.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, lamp.copy());
		int[] flashes = {0};
		boolean[] lit = {false};
		yard.each(() -> {
			Intruder me = yard.body();
			boolean on = me != null && ru.slaviki.horror.gear.Flashlight.on(me.getMainHandItem());
			flashes[0] += on && !lit[0] ? 1 : 0;
			lit[0] = on;
			if (me != null) {
				// держим его на виду: здесь проверяется ответ, а не дорога
				Vec3 at = yard.at(17, 16);
				me.moveTo(at.x, at.y, at.z);
			}
		});
		yard.later(20, () -> yard.check(yard.begin() != null, "двойник не вышел"));
		for (int i = 0; i < 4; i++) {
			boolean on = i % 2 == 0;
			yard.later(40 + i * 8, () -> {
				var mine = lamp.copy();
				mine.set(ru.slaviki.horror.gear.Flashlight.ON, on);
				yard.target.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, mine);
			});
		}
		yard.later(240, () -> {
			yard.check(flashes[0] == 3, "мигнул раз: " + flashes[0]);
			yard.end();
			test.succeed();
		});
	}

	/** Самописец считает того, кого в списке людей нет, и не путает его шаги со своими */
	@GameTest(template = EMPTY_STRUCTURE, batch = "maskRecorder", timeoutTicks = 100)
	public void recorderCountsHim(GameTestHelper test) {
		var yard = new DoubleTests.Yard(test, 17);
		var tower = new ru.slaviki.horror.story.Towers.Tower();
		tower.terminals.add(yard.o.offset(12, 1, 16));
		Intruder me = IntruderInit.TYPE.create(yard.level);
		yard.later(2, () -> {
			yard.place(yard.friend, 60, 60, 0);
			Vec3 in = yard.at(13, 16), out = yard.at(12, 2);
			me.setPos(in);
			yard.check("cabin_2".equals(Recorder.word(yard.level, tower, me)), "в кабине: " + Recorder.word(yard.level, tower, me));
			me.setPos(out);
			yard.check("steps_n".equals(Recorder.word(yard.level, tower, me)), "снаружи: " + Recorder.word(yard.level, tower, me));
			yard.place(yard.friend, 12, 30, 0);
			yard.check(Recorder.word(yard.level, tower, me) == null, "свой ходит рядом, а шаги записаны");
			yard.check("02:30".equals(Recorder.clock(20500)), "часы: " + Recorder.clock(20500));
			yard.end();
			test.succeed();
		});
	}
}
