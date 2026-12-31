package ru.slaviki.horror.dev;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Только для разработки: при запуске сразу заходит в плоский мир "test", если его нет - создаёт (./dev.sh wild - обычный мир "wild", ./dev.sh atmo - "atmo", ./dev.sh intruder и play - "intruder_wild") */
public class DevWorld implements ClientModInitializer {
	/** ./dev.sh studio nature - обычный мир для съёмки */
	private static final String OTHER = System.getProperty("slaviki.world");
	private static final String NAME = OTHER != null ? OTHER : IntruderCheck.ON || IntruderCheck.PLAY ? "intruder_wild" : AtmoCheck.ON ? "atmo" : PackCheck.ON ? "wild" : "test";
	private static final boolean NORMAL = OTHER != null || IntruderCheck.ON || IntruderCheck.PLAY || PackCheck.ON || AtmoCheck.ON;
	private static boolean requested, confirmed;

	@Override
	public void onInitializeClient() {
		if (AtmoCheck.ON || FabricLoader.getInstance().isDevelopmentEnvironment() && !MenuCheck.ON) {
			ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
				if (screen instanceof BackupConfirmScreen && !confirmed) {
					confirmed = true;      // второе нажатие открыло бы мир дважды, и игра упала бы
					// тестовый мир сделан с другим набором модов: копия не нужна, первая кнопка после «сделать копию»
					mc.execute(() -> Screens.getButtons(screen).stream().filter(w -> w instanceof Button).skip(1).findFirst()
							.ifPresent(w -> ((Button) w).onPress()));
				}
				if (screen instanceof TitleScreen && !requested) {
					requested = true;
					org.lwjgl.glfw.GLFW.glfwMaximizeWindow(mc.getWindow().getWindow());      // почти на весь экран, но с рамкой
					mc.execute(() -> open(mc));
				}
			});
		}
	}

	private static void open(Minecraft mc) {
		if (mc.getLevelSource().levelExists(NAME)) {
			mc.createWorldOpenFlows().openWorld(NAME, () -> mc.setScreen(new TitleScreen()));
			return;
		}
		LevelSettings settings = new LevelSettings(NAME, GameType.CREATIVE, false, Difficulty.NORMAL,
				true, new GameRules(), WorldDataConfiguration.DEFAULT);
		mc.createWorldOpenFlows().createFreshLevel(NAME, settings, new WorldOptions(OTHER != null ? 1922 : 0, NORMAL, false),
				registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
						.getHolderOrThrow(NORMAL ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(),
				mc.screen);
	}
}
