package ru.slaviki.horror.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import ru.slaviki.horror.night.Night;

/** «День 5»: крупно на рассвете, потом маленькая метка в углу */
final class DayCounter {
	private static final int BONE = 0xCCB896;
	private static final int SHOW = 100;

	private static ClientLevel level;
	private static long day;
	private static int left;

	private DayCounter() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DayCounter::tick);
		HudRenderCallback.EVENT.register(DayCounter::render);
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null) {
			level = null;
			return;
		}
		long now = Night.day(mc.level.getDayTime());
		if (mc.level != level) {
			// при переходе между измерениями день тот же, заново не объявляем
			left = level == null || now != day ? SHOW : 0;
			level = mc.level;
		} else if (now > day) {
			left = SHOW;
		} else if (left > 0 && !mc.isPaused()) {
			left--;
		}
		day = now;
	}

	private static void render(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (level == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()) {
			return;
		}
		Component text = Component.translatable("hud.slavikihorror.day", day);
		int width = mc.font.width(text);
		// метка: костяная черта слева, как у кнопок меню
		gui.fill(6, 6, 8, 17, 0xFF000000 | BONE);
		gui.fill(8, 6, 14 + width, 17, 0x90100D0D);
		gui.drawString(mc.font, text, 11, 8, 0xFF000000 | BONE, false);
		if (left <= 0) {
			return;
		}
		float time = left - delta.getGameTimeDeltaPartialTick(false);
		float alpha = Mth.clamp(Math.min((SHOW - time) / 20, time / 30), 0, 1);
		int a = (int) (alpha * 255);
		if (a < 8) {     // почти прозрачный текст игра рисует сплошным
			return;
		}
		gui.pose().pushPose();
		gui.pose().translate(gui.guiWidth() / 2f, gui.guiHeight() * .24f, 0);
		gui.pose().scale(3, 3, 1);
		gui.drawString(mc.font, text, -width / 2, 0, a << 24 | BONE, true);
		gui.pose().popPose();
		int half = (int) (width * 1.5f * alpha) + 12;
		int y = (int) (gui.guiHeight() * .24f) + 32;
		gui.fill(gui.guiWidth() / 2 - half, y, gui.guiWidth() / 2 + half, y + 1, (int) (alpha * 150) << 24 | BONE);
	}
}
