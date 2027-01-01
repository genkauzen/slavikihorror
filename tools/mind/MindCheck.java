import java.nio.file.*;
import java.util.*;
import java.util.regex.*;

import ru.slaviki.horror.intruder.Intent;
import ru.slaviki.horror.intruder.Reasons;
import ru.slaviki.horror.intruder.Ruse;

/** Тысячи вечеров без игры: складывается ли история, не повторяется ли, та ли цель. Запуск: tools/mind.sh */
public class MindCheck {
	static int bad;

	static void check(boolean ok, String what, Object... with) {
		System.out.println((ok ? "ок    " : "БРАК  ") + String.format(what, with));
		bad += ok ? 0 : 1;
	}

	public static void main(String[] args) throws Exception {
		// трюки и фазы - из настоящего списка, а не из головы
		Map<String, Integer> phases = new TreeMap<>();
		Path dir = Path.of("src/main/java/ru/slaviki/horror/intruder");
		Map<String, String> ids = new HashMap<>();
		try (var files = Files.list(dir)) {
			for (Path f : files.filter(Files::isRegularFile).toList()) {
				Matcher m = Pattern.compile("String ID = \"(\\w+)\"").matcher(Files.readString(f));
				if (m.find()) ids.put(f.getFileName().toString().replace(".java", ""), m.group(1));
			}
		}
		Matcher m = Pattern.compile("new Trick\\((\\w+)\\.ID, (\\d)").matcher(Files.readString(dir.resolve("Trick.java")));
		while (m.find()) phases.put(ids.get(m.group(1)), Integer.parseInt(m.group(2)));
		Set<String> named = new TreeSet<>();
		Matcher q = Pattern.compile("\"([a-z]+)\"").matcher(Files.readString(dir.resolve("Intent.java")));
		while (q.find()) named.add(q.group(1));
		named.removeAll(phases.keySet());
		check(named.isEmpty(), "все трюки замыслов существуют, лишние: %s", named);

		Random random = new Random(7);
		Map<Intent, Integer> ever = new EnumMap<>(Intent.class);
		int nights = 0, same = 0, told = 0, peeks = 0, silent = 0, cruel = 0, count = 0, lonely = 0, begun = 0;
		double scenes = 0, order = 0, orderN = 0;
		for (int world = 0; world < 400; world++) {
			Intent.Story story = new Intent.Story();
			Intent was = null;
			int people = 1 + world % 5;
			for (int day = 3; day < 31; day++) {
				int phase = day < 6 ? 1 : day < 10 ? 2 : day < 16 ? 3 : 4;
				boolean gentle = random.nextInt(4) == 0;
				Set<String> known = new HashSet<>();
				phases.forEach((id, p) -> { if (p <= phase) known.add(id); });
				boolean wasTold = story.done();
				if (day > 3 && wasTold) told++;
				boolean fresh = story.begin(day, new Intent.View(people, world % 6 != 0, random.nextInt(3) > 0, people > 1, random.nextBoolean(), gentle, random.nextDouble(), known), random::nextDouble);
				if (story.intent == null) { silent++; continue; }
				nights++;
				if (fresh) {
					ever.merge(story.intent, 1, Integer::sum);
					begun++;
					same += story.intent == was ? 1 : 0;
					was = story.intent;
				}
				lonely += people == 1 && (story.intent == Intent.SPLIT || story.intent == Intent.SEAT) ? 1 : 0;
				// ночь короткая: две-четыре сцены, половина трюков не к месту
				int nightly = 2 + random.nextInt(3);
				for (int i = 0; i < nightly; i++) {
					double sum = 0;
					Map<String, Double> w = new LinkedHashMap<>();
					for (String id : known) {
						if (random.nextBoolean() || id.equals("decoy")) continue;
						double v = story.pull(id);
						w.put(id, v);
						sum += v;
					}
					if (random.nextDouble() * 1.6 >= sum) continue;
					double roll = random.nextDouble() * sum;
					for (var e : w.entrySet()) {
						roll -= e.getValue();
						if (roll < 0) {
							boolean wasDone = story.done();
							story.played(e.getKey(), random.nextInt(10) < 7);
							scenes++;
							if (!wasDone) { orderN++; order += story.pull(e.getKey()) >= 0 ? 1 : 0; }
							cruel += gentle && story.intent == Intent.COUNT && Set.of("hunt", "burst", "drop").contains(e.getKey()) ? 1 : 0;
							break;
						}
					}
				}
				peeks = Math.max(peeks, story.times("peek"));
				count++;
				String saved = story.save();
				Intent.Story again = new Intent.Story();
				again.load(saved);
				if (!again.save().equals(saved)) check(false, "запись вечера не читается: %s", saved);
			}
		}
		check(ever.size() == Intent.values().length, "встречаются все замыслы: %s", ever);
		check(same * 100 / begun <= 12, "один и тот же замысел два раза подряд: %d%%", same * 100 / begun);
		check(told * 100 / begun >= 60, "история дошла до конца: %d%% замыслов", told * 100 / begun);
		check(scenes / count > 1.5 && scenes / count < 4, "сцен за вечер: %.1f", scenes / count);
		check(peeks <= 1, "из-за дерева выглядывает за вечер не больше: %d", peeks);
		check(cruel == 0, "в тихую ночь нападений: %d", cruel);
		check(lonely == 0, "одиночку не разводят с друзьями: %d", lonely);
		check(silent * 100 / (nights + silent) < 5, "вечеров без замысла: %d%%", silent * 100 / (nights + silent));

		// выбор цели
		var near = new Reasons.Look(4, false, false, 20, 0, .4, .5, false, false, false);
		var lost = new Reasons.Look(45, false, false, 20, 0, .4, .5, false, false, false);
		var mine = new Reasons.Look(60, true, true, 20, 0, .4, .5, false, false, false);
		var bold = new Reasons.Look(4, false, false, 5, 0, .9, .3, false, false, false);
		var rested = new Reasons.Look(4, false, false, 40, 0, .3, .3, false, false, false);
		var just = new Reasons.Look(45, false, true, .5, .5, .4, .5, false, false, false);
		var told2 = new Reasons.Look(4, false, false, 20, 0, .4, .5, false, true, false);
		check(v(lost) > v(near) * 1.4, "отставший важнее того, кто с друзьями: %.2f и %.2f, причина «%s»", v(lost), v(near), Reasons.weigh(lost, 2).why());
		check(v(mine) > v(lost), "один в шахте важнее отставшего: %.2f, «%s»", v(mine), Reasons.weigh(mine, 2).why());
		check(Reasons.weigh(bold, 3).why().contains("смелый"), "смелого проверяет: «%s»", Reasons.weigh(bold, 3).why());
		check(Reasons.weigh(rested, 1).why().contains("давно"), "давно не трогал: «%s»", Reasons.weigh(rested, 1).why());
		check(v(just) < v(near) * .5, "только что напуганного не трогает: %.2f", v(just));
		check(v(told2) > v(mine), "выдавший себя важнее всех: %.2f", v(told2));
		check(Intent.suits(.9, "stare") > 1.3 && Intent.suits(.1, "stare") < .8 && Math.abs(Intent.suits(.45, "stare") - 1) < .01, "к смелому подходит, вокруг пугливого ходит");
		SearchCheck.run();
		ruse();
		System.out.println(bad == 0 ? "ум: всё в пределах" : "ум: плохо " + bad);
		System.exit(bad == 0 ? 0 : 1);
	}

	/** Доверие и сомнение: сколько нужно, чтобы поверить, и чем это рушится */
	static void ruse() {
		var back = new Ruse.View(4, true, false, true, false, false);
		var stare = new Ruse.View(4, true, true, false, false, true);
		check(turned(new Ruse(Ruse.Aim.STRIKE, 0), back) >= 5 && turned(new Ruse(Ruse.Aim.STRIKE, 0), back) <= 25, "доверившемуся бьёт в спину не раньше %d с", turned(new Ruse(Ruse.Aim.STRIKE, 0), back));
		check(turned(new Ruse(Ruse.Aim.STRIKE, 4), back) > turned(new Ruse(Ruse.Aim.STRIKE, 0), back), "с тем, кто его ловил, ждёт дольше: %d с", turned(new Ruse(Ruse.Aim.STRIKE, 4), back));
		Ruse looked = new Ruse(Ruse.Aim.STRIKE, 0);
		for (int i = 0; i < 4 * 240; i++) looked.see(stare);
		check(looked.wary() && !looked.blown(), "от одного взгляда не сдаётся, но осторожничает: %s", looked);
		Ruse told = new Ruse(Ruse.Aim.LURE, 0);
		for (int i = 0; i < 40; i++) told.see(back);
		for (int i = 0; i < 3; i++) told.word(-.34f);
		check(told.blown() && !told.sure(), "трижды сказали «ты не он» - уходит: %s", told);
		check(Ruse.choose(false, 0, 0, false) == Ruse.Aim.STUDY && Ruse.choose(true, 2, 0, false) == Ruse.Aim.SPLIT && Ruse.choose(true, 0, 12, false) == Ruse.Aim.LURE
				&& Ruse.choose(true, 0, 2, false) == Ruse.Aim.STRIKE, "цель по обстановке");
		check(!new Ruse(Ruse.Aim.STUDY, 0).strikes(true, 0) && !new Ruse(Ruse.Aim.LURE, 0).strikes(true, 14) && new Ruse(Ruse.Aim.SPLIT, 0).strikes(true, 14) && !new Ruse(Ruse.Aim.SPLIT, 0).strikes(false, 0), "при свидетеле не нападает");
	}

	/** Через сколько секунд решится */
	static int turned(Ruse ruse, Ruse.View view) {
		for (int i = 0; i < 4 * 120; i++) {
			ruse.see(view);
			if (ruse.sure()) return i / 4;
		}
		return 999;
	}

	static double v(Reasons.Look look) { return Reasons.weigh(look, 2).value(); }
}
