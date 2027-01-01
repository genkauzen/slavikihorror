package ru.slaviki.horror.update.client;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.update.Updates;

/** Строка под кнопками главного меню: какая сборка стоит и вышла ли новая. За запуск спрашивает GitHub один раз */
public final class UpdateMenu {
	private static boolean asked;
	/** Чем кончилось прошлое обновление; null - его не было */
	private static String result;
	private static boolean guarded;

	private UpdateMenu() {
	}

	static void run(Runnable work) {
		Thread thread = new Thread(work, "slaviki-update");
		thread.setDaemon(true);
		thread.start();
	}

	public static void init() {
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (!(screen instanceof TitleScreen)) {
				return;
			}
			if (!asked) {
				asked = true;
				result = UpdateGuard.updates().result();
				guarded = result != null && UpdateGuard.updates().guarded();
				if (UpdateGuard.BENCH != null || !FabricLoader.getInstance().isDevelopmentEnvironment()) {
					run(UpdateGuard.updates()::check);
				}
			}
			// под «Выход», а на низком окне у самого края
			Screens.getButtons(screen).add(new Row(28, Math.max(height / 2 + 101, height - 26), 250, Row.Kind.QUIET, UpdateMenu::line, () -> mc.setScreen(new UpdateScreen(screen))));
		});
	}

	/** Яркая, только когда есть что сказать */
	private static Row.Line line() {
		Updates now = UpdateGuard.updates();
		if (now.state() == Updates.State.FOUND || now.state() == Updates.State.LOADING || now.state() == Updates.State.READY) {
			return new Row.Line(Component.translatable("menu.slavikihorror.update.found", now.next().version()), true);
		}
		if (failed() != null) {
			return new Row.Line(Component.translatable("menu.slavikihorror.update.broke"), true);
		}
		if (guarded) {
			return new Row.Line(Component.translatable("menu.slavikihorror.update.guarded"), true);
		}
		return new Row.Line(Component.translatable(result != null ? "menu.slavikihorror.update.done" : "menu.slavikihorror.update.version", UpdateGuard.version(SlavikiHorror.MOD_ID)), false);
	}

	/** Почему прошлая замена не вышла; null - вышла */
	static String failed() {
		return result != null && result.startsWith("fail") ? result.substring(4).strip() : null;
	}

	static void forget() {
		result = null;
		guarded = false;
	}
}
