package ru.slaviki.horror.dev;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;

/** tools/oldworld.sh: открыть готовый мир как игрок, постоять, снять и выйти. Ничего в нём не меняет, только сверяет рецепты (Recipes). У игроков выключено. */
final class OldWorld {
	private static final int STAY = Integer.getInteger("slaviki.stay", 20) * 20;
	private static int age, waited;
	private static boolean asked;
	private static String shown = "";

	private OldWorld() {
	}

	static void start(String world) {
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (screen instanceof TitleScreen && !asked) {
				asked = true;
				mc.execute(() -> mc.createWorldOpenFlows().openWorld(world, () -> say("ПЛОХО: мир не открылся")));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			String screen = mc.screen == null ? "" : mc.screen.getClass().getSimpleName();
			if (!screen.equals(shown)) {
				shown = screen;
				say("экран: " + (screen.isEmpty() ? "игра" : screen + " «" + mc.screen.getTitle().getString() + "»"));
			}
			// «Экспериментальные настройки»: так игра встречает любой мир с чужими биомами. Вторая кнопка - открыть без ванильной копии
			if (mc.screen instanceof BackupConfirmScreen && ++waited == 20) {
				waited = 0;
				var buttons = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
				say("нажимаю «" + buttons.get(1).getMessage().getString() + "»");
				buttons.get(1).onPress();
			}
			if (mc.level == null || mc.player == null) {
				return;
			}
			age++;
			if (age == STAY / 2 || age == STAY - 10) {
				Screenshot.grab(mc.gameDirectory, "old_" + age + ".png", mc.getMainRenderTarget(), text -> say("снято"));
			}
			if (age == 1) {
				Recipes.check(mc.getSingleplayerServer());
				say("вошёл: " + mc.player.blockPosition().toShortString() + " в " + mc.level.dimension().location());
			}
			if (age == STAY) {
				mc.execute(() -> {
					mc.level.disconnect();
					mc.disconnect(new TitleScreen());
					say("вышел");
					mc.stop();
				});
			}
		});
	}

	private static void say(String text) {
		System.out.println("[Old] " + text);
	}
}
