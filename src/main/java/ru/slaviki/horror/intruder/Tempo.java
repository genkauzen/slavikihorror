package ru.slaviki.horror.intruder;

import java.util.Set;

import net.minecraft.util.RandomSource;

/**
 * Рисунок отдыха между сценами. Сам отдых длится столько же, сколько и раньше, но проходит по-разному:
 * мёртвая тишина, один намёк, нарастание или ложная тревога, после которой ничего нет. Одинаковых подряд не бывает.
 */
final class Tempo {
	enum Shape {
		/** Ничего. Чем дольше тихо, тем громче удар */
		SILENCE(new double[]{}, 1.7, 1),
		/** Один знак посреди отдыха */
		HINT(new double[]{ .5 }, 1, 1),
		/** Знаки всё чаще и ближе, и он правда приходит */
		RISING(new double[]{ .45, .72, .88 }, 1.35, 1),
		/** То же нарастание, а потом пусто: приходит, когда уже отпустило */
		FALSE(new double[]{ .5, .66, .78 }, 1.5, 1.3);

		/** Доли отдыха, на которых бывают знаки */
		final double[] signs;
		/** Во сколько раз охотнее следующая сцена - сильная */
		final double strike, longer;

		Shape(double[] signs, double strike, double longer) {
			this.signs = signs;
			this.strike = strike;
			this.longer = longer;
		}
	}

	/** Сцены-удары: после них нужен отдых, перед ними - ожидание */
	private static final Set<String> STRONG = Set.of(HuntAct.ID, BurstAct.ID, DropAct.ID, BehindAct.ID, StareAct.ID, DoubleAct.ID, Trial.ID, CampAct.ID, GalleryAct.ID, LurkAct.ID, FlashAct.ID, DoorAct.ID, MineAct.ID, PassengerAct.ID, CarolAct.ID);

	/** Дольше этого уже не тишина, а пустой вечер */
	private static final long LONGEST = 20 * 60 * 11;

	private Shape shape = Shape.HINT;
	private long from, until;
	private int given;
	private String last = "", second = "";

	static boolean strong(String trick) {
		return STRONG.contains(trick);
	}

	/** Начался отдых. Возвращает, до какого тика он теперь длится */
	long rest(long now, long next, RandomSource random) {
		Shape before = shape;
		for (int i = 0; i < 8 && shape == before; i++) {
			shape = Shape.values()[random.nextInt(Shape.values().length)];
		}
		from = now;
		until = Math.min(now + (long) ((next - now) * shape.longer), now + LONGEST);
		given = 0;
		return until;
	}

	/** После кульминации - ни сцен, ни знаков: длинная тишина тоже пугает */
	long hush(long now, long next) {
		this.shape = Tempo.Shape.SILENCE;
		this.from = now;
		this.until = next;
		this.given = 0;
		return next;
	}

	/** Пора ли сейчас быть знаку; отдых короче двух минут проходит без них */
	boolean sign(long now) {
		if (until - from < 20 * 120 || given >= shape.signs.length || now < from + (until - from) * shape.signs[given] || now >= until) {
			return false;
		}
		given++;
		return true;
	}

	/** Насколько близко к концу нарастания: 0..1, по нему знак выбирают ближе */
	double near() {
		return shape.signs.length < 2 ? .4 : given / (double) shape.signs.length;
	}

	/** Во сколько раз охотнее этот трюк после такого отдыха. Один и тот же дважды подряд почти не бывает. */
	double pull(String trick) {
		return (strong(trick) ? shape.strike : 1) * (trick.equals(last) ? .12 : trick.equals(second) ? .35 : strong(trick) && strong(last) ? .7 : 1);
	}

	void played(String trick) {
		second = last;
		last = trick;
	}

	Shape shape() {
		return shape;
	}
}
