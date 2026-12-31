package ru.slaviki.horror.dev;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Только для ./dev.sh menu: игра остаётся в главном меню и сама один раз пролистывает основные экраны,
 * снимая их в run/screenshots/menu_*.png, чтобы проверять оформление.
 */
public class MenuCheck implements ClientModInitializer {
	static final boolean ON = Boolean.getBoolean("slaviki.menu") && FabricLoader.getInstance().isDevelopmentEnvironment();
	private static final Map<String, UnaryOperator<Screen>> SCREENS = new LinkedHashMap<>();
	private static Iterator<Map.Entry<String, UnaryOperator<Screen>>> next;
	private static String shown = "title";
	private static Screen home;
	private static int loading;
	private static int ticks;
	private static int frames;

	@Override
	public void onInitializeClient() {
		if (!ON) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		SCREENS.put("options", parent -> new OptionsScreen(parent, client.options));
		SCREENS.put("sound", parent -> new SoundOptionsScreen(parent, client.options));
		SCREENS.put("controls", parent -> new ControlsScreen(parent, client.options));
		SCREENS.put("keys", parent -> new KeyBindsScreen(parent, client.options));
		SCREENS.put("language", parent -> new LanguageSelectScreen(parent, client.options, client.getLanguageManager()));
		SCREENS.put("worlds", SelectWorldScreen::new);
		SCREENS.put("servers", JoinMultiplayerScreen::new);
		SCREENS.put("create", parent -> {
			CreateWorldScreen.openFresh(client, parent);
			return null;
		});
		ClientTickEvents.END_CLIENT_TICK.register(MenuCheck::tick);
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) ->
				ScreenEvents.afterRender(screen).register((s, graphics, x, y, delta) -> frames++));
	}

	private static void tick(Minecraft mc) {
		if (mc.getOverlay() != null) {
			if (++loading % 4 == 0 && loading < 200) {
				shot(mc, "loading_" + loading / 4);
			}
			return;
		}
		if (home == null) {
			if (!(mc.screen instanceof TitleScreen)) {
				return;
			}
			home = mc.screen;
			next = SCREENS.entrySet().iterator();
		}
		// ждём и тики, и настоящие кадры: окно в фоне перерисовывается редко
		if (shown == null || ++ticks < 30 || frames < 8) {
			return;
		}
		ticks = 0;
		frames = 0;
		shot(mc, shown);
		if (next.hasNext()) {
			Map.Entry<String, UnaryOperator<Screen>> entry = next.next();
			shown = entry.getKey();
			Screen screen = entry.getValue().apply(home);
			if (screen != null) {
				mc.setScreen(screen);
			}
		} else {
			shown = null;
			mc.setScreen(home);
		}
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "menu_" + name + ".png", mc.getMainRenderTarget(), message -> { });
	}
}
