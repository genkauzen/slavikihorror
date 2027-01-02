package ru.slaviki.horror.two;

import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Одно дело второй главы. Сам класс ничего не помнит: шаг и всё остальное лежит в {@link Scene}, то есть в сохранении мира.
 * Записал в {@link Missions#add} - дело есть: строка цели, журнал, команды и сохранение работают сами.
 * Тексты: two.slaviki_story.ДЕЛО.ШАГ и то же с .step (что делать), two.case.ДЕЛО (название), .line (фраза плашки), .text (журнал).
 */
public abstract class Mission {
	public final String id;
	/** Номер главного дела; 0 - побочное */
	public final int number;
	public final List<String> steps;

	protected Mission(String id, int number, String... steps) {
		this.id = id;
		this.number = number;
		this.steps = List.of(steps);
	}

	/** Побочное: пора ли ему появиться в журнале. Спрашивают раз в 10 секунд, пока оно не началось */
	protected boolean offered(Scene s) {
		return false;
	}

	/** Вошли в шаг (и в первый тоже). Вещи в далёкой земле ставить не здесь, а в tick через s.once */
	protected void enter(Scene s, String step) {
	}

	/** Каждый тик, пока в мире есть люди */
	protected abstract void tick(Scene s, String step);

	/** Что сейчас можно потрогать: имя и место. Над этими точками мерцает воздух */
	protected Map<String, BlockPos> spots(Scene s, String step) {
		return Map.of();
	}

	/** ПКМ по точке. Пока кнопку держат, приходит каждые 4 тика. false - пусть блок работает сам */
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		return false;
	}

	/** Ответ на вопрос, заданный через s.ask */
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
	}

	/** Кто-то написал в чат */
	protected void chat(Scene s, String step, ServerPlayer player, String text) {
	}

	/** Кто-то открыл карту в журнале */
	protected void map(Scene s, String step, ServerPlayer player) {
	}

	/** Куда ведёт стрелка; null - цель без места */
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return null;
	}

	/** {сделано, всего}; null - без счётчика */
	protected int[] count(Scene s, String step) {
		return null;
	}

	/** Дело закрыто: награда */
	protected void reward(Scene s) {
	}

	/** Убрать за собой: вызывается и после победы, и при перемотке командой */
	protected void clean(Scene s) {
	}
}
