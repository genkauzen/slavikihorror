package ru.slaviki.horror.fall;

/** Есть у каждого игрока: сколько тиков он ещё лежит сбитый с ног */
public interface Downed {
	int slaviki$down();

	void slaviki$setDown(int ticks);
}
