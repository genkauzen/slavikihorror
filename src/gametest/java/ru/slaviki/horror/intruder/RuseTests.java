package ru.slaviki.horror.intruder;

import java.util.function.Consumer;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.voice.Speech;
import ru.slaviki.horror.voice.Speech.Sense;

/** Зачем двойник пришёл и что он понимает из слов */
public class RuseTests implements FabricGameTest {
	private static void scene(DoubleTests.Yard yard, Consumer<DoubleAct> then) {
		boolean[] begun = {false};
		for (int wait = 20; wait <= 100; wait += 20) {
			boolean last = wait == 100;
			yard.later(wait, () -> {
				if (!begun[0]) {
					DoubleAct act = yard.begin();
					begun[0] = act != null;
					yard.check(act != null || !last, "сцена не началась");
					if (act != null) {
						act.leadsAt = 100000;
						then.accept(act);
					}
				}
			});
		}
	}

	/** Повернуть человека лицом к двойнику или от него */
	private static void turn(DoubleTests.Yard yard, boolean to) {
		Intruder me = yard.body();
		if (me == null) {
			return;
		}
		Vec3 way = me.position().subtract(yard.target.position()).scale(to ? 1 : -1);
		float yaw = (float) Math.toDegrees(Math.atan2(way.z, way.x)) - 90;
		yard.target.setYRot(yaw);
		yard.target.setYHeadRot(yaw);
	}

	private static Ruse trusted() {
		Ruse ruse = new Ruse(Ruse.Aim.STRIKE, 0);
		ruse.word(1);
		return ruse;
	}

	/** Ему поверили и отвернулись: улика была, шаги стихли, и руки уже на голове */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1300, batch = "slaviki_ruse1")
	public void strikesTheOneWhoTrusts(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 0);
		scene(yard, act -> {
			act.ruse = trusted();
			boolean[] hit = {false};
			int[] told = {-1};
			yard.each(() -> {
				turn(yard, false);
				if (!hit[0] && act.ending().equals("ударил в спину")) {
					hit[0] = true;
					told[0] = act.told();
				}
			});
			yard.later(1150, () -> {
				yard.check(hit[0], "поверили, отвернулись, а он не напал");
				yard.check(told[0] > 0, "напал без единой улики");
				yard.end();
				test.succeed();
			});
		});
	}

	/** Обернулся вовремя: он стоит как ни в чём не бывало и лица не теряет */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1300, batch = "slaviki_ruse2")
	public void freezesWhenSeen(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 1);
		scene(yard, act -> {
			act.ruse = trusted();
			int[] crept = {0};
			yard.each(() -> {
				boolean creeps = act.state().startsWith("CREEPS");
				crept[0] += creeps ? 1 : 0;
				turn(yard, creeps || crept[0] > 0);
			});
			yard.later(1150, () -> {
				yard.check(crept[0] > 0, "ни разу не подкрался");
				yard.check(yard.body() != null && yard.body().mimic() != null && !act.ending().equals("ударил в спину"), "напал в лицо: " + act.ending());
				yard.end();
				test.succeed();
			});
		});
	}

	/** «Стой» - стоит. «Ты не он» три раза - не спорит и уходит, а человека запоминает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1000, batch = "slaviki_ruse3")
	public void understandsWords(GameTestHelper test) {
		DoubleTests.Yard yard = new DoubleTests.Yard(test, 2);
		scene(yard, act -> {
			Memory.of(yard.level).person(yard.target).sharp = 0;
			yard.later(420, () -> Speech.hear(yard.target.getUUID(), "Стой, подожди!"));
			Vec3[] stood = new Vec3[1];
			yard.later(445, () -> stood[0] = yard.body().position());
			yard.later(485, () -> yard.check(yard.body() != null && yard.body().position().distanceTo(stood[0]) < .6, "попросили подождать, а он пошёл"));
			for (int i = 0; i < 4; i++) {
				yard.later(520 + i * 50, () -> Speech.hear(yard.target.getUUID(), "Ребята, это не он, это мимик"));
			}
			yard.later(820, () -> {
				yard.check(act.ending().equals("не поверили словам") && act.foiled(), "итог: " + act.ending());
				yard.check(Memory.of(yard.level).person(yard.target).sharp == 1, "не запомнил, что раскусили");
				Memory.of(yard.level).person(yard.target).sharp = 0;
				yard.end();
				test.succeed();
			});
		});
	}

	/** Смысл сказанного: отказ важнее просьбы, «стой» важнее «сзади» */
	@GameTest(template = EMPTY_STRUCTURE)
	public void sensesWords(GameTestHelper test) {
		Object[][] all = {{"Беги, он сзади!", Sense.DANGER}, {"это не он", Sense.ACCUSES}, {"это ты?", Sense.DOUBTS}, {"скажи пароль", Sense.DOUBTS}, {"я не пойду за тобой", Sense.REFUSES},
				{"отойди от меня", Sense.REFUSES}, {"Стой!", Sense.STOP}, {"ты где?", Sense.SEEKS}, {"помоги мне", Sense.HELP}, {"пошли домой", Sense.HOME}, {"иди сюда", Sense.COME}, {"смотри", Sense.LOOK},
				{"привет", Sense.GREETS}, {"ладно, веди", Sense.AGREES}, {"сегодня холодно", null}, {"", null}, {null, null}};
		for (Object[] one : all) {
			test.assertTrue(Speech.sense((String) one[0]) == one[1], one[0] + ": " + Speech.sense((String) one[0]));
		}
		test.succeed();
	}
}
