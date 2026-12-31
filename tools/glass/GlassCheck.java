import java.util.Random;

import ru.slaviki.horror.night.Glass;

/** Запуск: tools/glass.sh */
public class GlassCheck {
	static int bad;

	static void check(boolean ok, String what, Object... with) {
		System.out.println((ok ? "ок    " : "БРАК  ") + String.format(what, with));
		bad += ok ? 0 : 1;
	}

	public static void main(String[] args) {
		check(Glass.black(13, 0, 0, 3) > .93, "светлая комната ночью: стекло чёрное на %.2f", Glass.black(13, 0, 0, 3));
		check(Glass.black(2, 0, 0, 3) == 0, "погасил лампу: видно двор");
		check(Glass.black(13, 0, 0, .6) == 0, "прижался к стеклу: видно двор");
		check(Glass.black(13, 0, 1, 3) == 0, "днём стекло прозрачное");
		check(Glass.black(13, 14, 0, 3) < .1, "у двора своя лампа: видно двор, чернота %.2f", Glass.black(13, 14, 0, 3));
		check(Glass.amber(13, 0, 30) > 3 * Glass.amber(13, 0, 4), "с улицы: издалека янтарное %.2f, вблизи видно комнату %.2f", Glass.amber(13, 0, 30), Glass.amber(13, 0, 4));
		check(Glass.amber(0, 0, 30) == 0 && Glass.spill(0, 0, 1) == 0, "тёмный дом не светится");
		check(Glass.spill(13, 0, 1) > Glass.spill(13, 0, 3) && Glass.spill(13, 0, 5) == 0, "свет на снегу слабеет и кончается через пять блоков");

		// поджатое отражение: та же точка экрана, но не дальше чёрной стенки и не ближе стекла
		Random random = new Random(3);
		double worst = 0, deep = 0, close = 9;
		for (int i = 0; i < 100000; i++) {
			double eye = .8 + random.nextDouble() * 7, feet = .5 + random.nextDouble() * 7.4, near = feet - .55, s = Glass.squeeze(eye, near);
			double x = random.nextGaussian() * 2, y = random.nextGaussian(), z = eye + feet + (random.nextDouble() - .5) * .8;
			worst = Math.max(worst, Math.hypot(x * s / (z * s) - x / z, y * s / (z * s) - y / z));
			deep = Math.max(deep, z * s - eye);
			close = Math.min(close, z * s - eye);
		}
		check(worst < 1e-9, "отражение на экране не сдвинулось: %.1e", worst);
		check(deep < Glass.HOOD && close > -.45, "отражение лежит между рамой и чернотой: от %.2f до %.2f, чернота в %.2f", close, deep, Glass.HOOD);

		// ладонь
		int n = 64;
		int[] melted = new int[11];
		double top = -9, low = 9;
		for (int step = 0; step <= 10; step++) {
			for (int i = 0; i < n * n; i++) {
				double x = (i % n + .5) / n - .5, y = (i / n + .5) / n - .4;
				if (Glass.palm(x, y, step / 10.) < .5) {
					melted[step]++;
					if (step == 10) {
						top = Math.max(top, y);
						low = Math.min(low, y);
					}
				}
			}
		}
		boolean grows = melted[0] == 0;
		for (int i = 1; i < 11; i++) grows &= melted[i] >= melted[i - 1];
		check(grows && melted[10] > 200, "ладонь тает от середины к пальцам: %s клеток", java.util.Arrays.toString(melted));
		check(top - low > .42 && top - low < .62, "ладонь длиной %.2f блока: больше человеческой", top - low);
		check(Glass.thaw(0, 70, 100) == 0 && Glass.thaw(70, 70, 100) == 1 && Glass.thaw(170, 70, 100) == 1 && Glass.thaw(370, 70, 100) < 1e-6, "греет, держится, затягивает обратно");

		// узор растёт от своего края: у края рисунок берётся снизу, где корни перьев
		boolean roots = Glass.edge(0, .3f, 0)[1] == 1 && Glass.edge(1, .3f, 1)[1] == 1 && Glass.edge(2, 0, .3f)[1] == 1 && Glass.edge(3, 1, .3f)[1] == 1;
		check(roots, "перья инея растут от всех четырёх краёв внутрь");
		System.out.println(bad == 0 ? "окна: всё в пределах" : "окна: брак " + bad);
		System.exit(bad == 0 ? 0 : 1);
	}
}
