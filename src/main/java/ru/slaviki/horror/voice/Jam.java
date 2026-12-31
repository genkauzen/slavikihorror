package ru.slaviki.horror.voice;

/**
 * Что портит связь между двумя рациями. haze - погода, камень над головой, другое измерение: шипит, но никого не выдаёт.
 * him - он рядом с одной из раций, 0..1: портится сам голос. Врозь, чтобы друзья на слух отличали грозу от него.
 */
public record Jam(float haze, float him) {
	public static final Jam CLEAR = new Jam(0, 0);
	/** Обычные помехи слабее прежних на четверть, а порядок прежний: глубже и в грозу хуже */
	private static final float CALM = .75f;
	/** Разные измерения */
	public static final Jam FAR = new Jam(.35f * CALM, 0);

	/** depth - сколько блоков над головой до неба. Гроза и камень мешают, но сами связь не убивают. */
	public static float haze(boolean thunder, boolean rain, int depth, boolean sky) {
		float weather = !sky ? .25f : thunder ? .3f : rain ? .08f : 0;
		float stone = sky ? Math.max(0, Math.min(.5f, (depth - 8) / 130f)) : 0;
		return RadioFilter.mix(weather, stone) * CALM;
	}

	/** Помехи складываются, а он один: слышно тот конец, к которому он ближе */
	public Jam with(Jam other) {
		return new Jam(RadioFilter.mix(haze, other.haze), Math.max(him, other.him));
	}

	/** Одно число для стрелки станции */
	public float level() {
		return RadioFilter.mix(haze, him * CALM);
	}
}
