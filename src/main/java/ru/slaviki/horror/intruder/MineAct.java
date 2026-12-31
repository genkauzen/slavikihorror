package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.torch.Torches;

/**
 * Т74: под землёй у него другой облик - в угольной пыли, без плаща, на четвереньках, глаза ловят свет факела.
 * Копает в соседнем ходе в такт тебе, гасит факелы за спиной, перебегает штрек.
 * Или идёт боковой веткой, пока идут люди, и отстаёт на один шаг: встаньте все разом, и слышно, откуда он.
 */
public final class MineAct extends Act {
	public static final String ID = "mine";
	private final Vec3 first;
	private Vec3 goal;
	private int mode;
	private boolean there;
	private int echo;
	private int snuffed;
	private boolean mining;
	private long lastHit;

	private final java.util.List<Vec3> doors;
	/** Режим «шаги сбоку» и через сколько тиков после общей остановки звучит лишний шаг */
	private static final int BESIDE = 3, LATE = 14;
	/** Другой конец отрезка в боковой ветке, по которому он ходит */
	private Vec3 other;
	private int walked, quiet, extra, closeSeen;

	private MineAct(Stage s, Vec3 at, Vec3 other, java.util.List<Vec3> doors) {
		super(ID, s.level(), s.target());
		first = at;
		goal = at;
		this.other = other;
		this.doors = doors;
		// пока только знакомится - одни звуки
		mode = other != null ? BESIDE : s.phase() < 1 ? 0 : random.nextInt(3);
	}

	/** Дорога, которой пришли, свободна: ближе этого к ней он в ветке не встаёт */
	private static final double ASIDE = 5;
	/** Дальше чужих шагов сквозь камень не слышит, и ступать в такт ему не с чем */
	private static final double HEARS = 8.2;

	/** Отрезок боковой ветки: дойти до него можно, отсюда его не видно, и он не на обратном пути. null - ветки нет */
	private static Vec3[] branch(Stage s, java.util.List<ru.slaviki.horror.intruder.path.Reach.Spot> all) {
		java.util.List<Vec3> way = Habits.way(s.target());
		if (way.size() < 3) {
			return null;       // не знает, откуда пришли: значит, не знает и куда не вставать
		}
		Vec3 eye = s.target().getEyePosition();
		java.util.List<Vec3> dark = all.stream().filter(p -> p.steps() >= 6 && p.steps() <= 24 && p.at().distanceTo(s.target().position()) < HEARS).map(ru.slaviki.horror.intruder.path.Reach.Spot::at)
				.filter(p -> way.stream().noneMatch(w -> w.distanceTo(p) < ASIDE)).filter(p -> !s.level().canSeeSky(BlockPos.containing(p)))
				.filter(p -> !Sight.clear(s.level(), eye, p.add(0, 1, 0)) && !Sight.anyoneSees(s.level(), p)).collect(java.util.stream.Collectors.toList());
		net.minecraft.Util.shuffle(dark, s.random());
		for (Vec3 at : dark.subList(0, Math.min(40, dark.size()))) {
			for (Vec3 end : dark) {
				double far = end.distanceTo(at);
				if (far > 2.5 && far < 7 && Sight.clear(s.level(), at.add(0, 1, 0), end.add(0, 1, 0))) {
					return new Vec3[]{at, end};
				}
			}
		}
		return null;
	}

	/** Для тестов: сразу шаги из ветки */
	static MineAct beside(Stage s) {
		return plan(s, true);
	}

	/** Соседний ход, из которого до человека правда можно дойти: за глухой стеной его никто не услышит и не увидит */
	static MineAct plan(Stage s) {
		return plan(s, s.random().nextInt(s.friends(20).isEmpty() ? 4 : 2) == 0);
	}

	private static MineAct plan(Stage s, boolean beside) {
		Vec3 eye = s.target().getEyePosition();
		var all = ru.slaviki.horror.intruder.path.Reach.around(s.level(), s.target().blockPosition(), 44);
		var near = all.stream().filter(p -> p.steps() >= 7 && p.steps() <= 22 && !s.level().canSeeSky(BlockPos.containing(p.at()))).collect(java.util.stream.Collectors.toList());
		net.minecraft.Util.shuffle(near, s.random());
		Vec3[] branch = beside ? branch(s, all) : null;
		Vec3 at = branch != null ? branch[0] : near.stream().limit(80).map(p -> p.at()).filter(p -> !Sight.clear(s.level(), eye, p.add(0, 1, 0)) && !Sight.anyoneSees(s.level(), p)).findFirst().orElse(null);
		if (at == null) {
			return null;
		}
		var far = all.stream().filter(p -> p.steps() >= 14 && p.at().distanceTo(s.target().position()) >= 9 && Sight.nearest(s.level(), p.at()) >= 9
				&& s.level().isPositionEntityTicking(BlockPos.containing(p.at()))).collect(java.util.stream.Collectors.toList());
		net.minecraft.Util.shuffle(far, s.random());
		var doors = far.stream().limit(80).map(p -> p.at()).filter(p -> !Sight.anyoneSees(s.level(), p)).limit(4).toList();
		return doors.isEmpty() ? null : new MineAct(s, at, branch == null ? null : branch[1], doors);
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	/** Под землёй выходит из темноты ближе, чем наверху: дальше просто нет дороги */
	@Override
	public Vec3 entry() {
		return doors.getFirst();
	}

	@Override
	public java.util.List<Vec3> entries() {
		return doors;
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		me.pit(true);
	}

	@Override
	protected void run() {
		me.bend(1);
		Vec3 where = me.senses().of(target).where;
		me.look(where.add(0, 1, 0), 12);
		// В соседнем штреке ошибка слуха может поместить человека по эту сторону стены.
		if (cornered(4.5) && (mode != BESIDE || watcher(180) != null || me.senses().sees(target))) {
			scared(.55f);
			if (Memory.of(level).phase(level) > 2 && random.nextInt(3) == 0) {
				follow(HuntAct.ID);
			} else {
				leave(Intruder.RUN);
			}
			return;
		}
		if (me.distanceTo(target) < 8.5 && watcher(42) != null) {
			if (++closeSeen > 12 && mode != 2) {
				foiled("нашли");
				scared(.45f);
				leave(Intruder.RUN);
				return;
			}
		} else {
			closeSeen = 0;
		}
		if (watcher(16) != null && mode != 2) {
			// в темноте видно только два огонька. Мигнули и пропали.
			if (at > 14 || mode == BESIDE) {
				foiled("нашли");
				scared(.45f);
				leave(Intruder.RUN);
			}
			return;
		}
		if (me.distanceTo(target) > 40) {
			leave(Intruder.WALK);      // ушли далеко: стоять одному в темноте незачем
			return;
		}
		if (!there) {
			if (arrive(goal, Intruder.WALK, 1.3)) {
				there = true;
				next();
			}
			return;
		}
		switch (mode) {
			case BESIDE -> beside(where);
			case 0 -> {
				// эхо: ты копаешь - слышно ещё одну кирку. Остановился - она бьёт ещё раз.
				if (target.swinging && target.swingTime == 1) {
					mining = true;
					lastHit = level.getGameTime();
					later(7 + random.nextInt(3), this::hit);
				} else if (mining && level.getGameTime() - lastHit > 26) {
					mining = false;
					later(12, this::hit);
					later(19, this::hit);
					echo++;
					scared(.12f);
				}
				if (echo > 3 || at > 20 * 45) {
					leave(Intruder.CREEP);
				} else if (echo == 0 && !mining && at > 20 * 14) {
					// не копают: ждать нечего. Стукнет сам, один раз, и перебежит
					later(4, this::hit);
					later(13, this::hit);
					scared(.1f);
					if (Memory.of(level).phase(level) < 1) {
						leave(Intruder.CREEP);
					} else {
						mode = 2;
						next();
					}
				}
			}
			case 1 -> {
				// гасит факелы за спиной, по одному, всё ближе
				if (at % 50 == 30) {
					BlockPos torch = Torches.near(level, target.blockPosition(), 16 - snuffed * 3);
					if (torch != null && !Sight.looks(target, Vec3.atCenterOf(torch), 70) && Torches.snuff(level, torch)) {
						snuffed++;
						scared(.16f);
					}
				}
				if (snuffed > 3 || at > 20 * 40) {
					leave(Intruder.CREEP);
				}
			}
			default -> {
				// перебегает проход впереди
				if (at == 20) {
					Vec3 across = Stage.cave(level, target.position(), 7, 16, p -> p.distanceTo(me.position()) > 5
							&& !Sight.clear(level, target.getEyePosition(), p.add(0, 1, 0)) ? 1 + random.nextDouble() : 0);
					me.steps(Intruder.Steps.PLAYER);
					if (across == null || !me.go(across, Intruder.RUN)) {
						mode = random.nextInt(2);
						next();
					}
				} else if (at > 20 && at < 60 && watcher(45) != null) {
					scared(.1f);
				} else if (at > 60 || at > 24 && me.getNavigation().isDone()) {
					leave(Intruder.CREEP);
				}
			}
		}
	}

	/** Идёт, пока слышит чужие шаги, встаёт вместе со всеми - и делает ещё один. По звуку его и находят */
	private void beside(Vec3 where) {
		long now = level.getGameTime();
		boolean walks = level.players().stream().anyMatch(p -> !p.isSpectator() && p.distanceTo(me) < 24 && now - me.senses().of(p).heard < 9);
		me.steps(Intruder.Steps.PLAYER);
		if (walks) {
			walked++;
			quiet = 0;
			if (me.position().distanceTo(goal) < 1.2) {
				Vec3 back = goal;
				goal = other;
				other = back;
			}
			if (me.getNavigation().isDone() || walked % 20 == 0) {
				me.go(goal, DoubleAct.PACE);
			}
		} else {
			me.getNavigation().stop();
			me.turnTo(where, 9);
			double far = level.players().stream().map(p -> me.senses().of(p).where).filter(java.util.Objects::nonNull).mapToDouble(p -> p.distanceTo(me.position())).min().orElse(99);
			if (far > HEARS + 2) {       // на слух место знает с ошибкой в пару блоков
				// не встали, а ушли из слышимости: шагнуть теперь значило бы шагнуть невпопад
				if (++quiet > 20 * 8) {
					ends("ушли");
					leave(Intruder.CREEP);
				}
				return;
			}
			if (++quiet == LATE && walked > 30) {
				Tells.step(me);
				walked = 0;
				extra++;
				scared(.18f);
			} else if (quiet > 20 * 12) {
				ends(extra > 0 ? "отстал на шаг" : "затихли");
				leave(Intruder.CREEP);
				return;
			}
		}
		if (extra > 2 || at > 20 * 50) {
			ends(extra > 0 ? "отстал на шаг" : "не останавливались");
			leave(Intruder.CREEP);
		}
	}

	/** Для тестов: чем занят */
	String state() {
		return "режим " + mode + ", пришёл " + there + ", шёл " + walked + ", стоит " + quiet;
	}

	/** Сколько раз отстал на шаг */
	int extra() {
		return extra;
	}

	private void hit() {
		if (random.nextInt(5) == 0) {
			sound(SoundEvents.DEEPSLATE_BREAK, me.position(), 1.2f, .75f);
		} else {
			sound(SoundEvents.DEEPSLATE_HIT, me.position(), .9f, .5f);
		}
	}
}
