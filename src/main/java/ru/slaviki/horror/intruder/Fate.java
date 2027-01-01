package ru.slaviki.horror.intruder;

/** Что будет с пойманным. Один раз за всю игру он ранит и отпускает, дальше - смерть. Тихими ночами не трогает никого. */
public enum Fate {
	/** Сбивает с ног, рвёт и отходит: есть фора, чтобы спрятаться. Дальше он идёт по крови */
	WOUND,
	/** Убивает, способов несколько: {@link End} */
	KILL;

	static Fate pick(boolean pardoned) {
		return pardoned ? KILL : WOUND;
	}
}
