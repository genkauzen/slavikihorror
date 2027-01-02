package ru.slaviki.horror.home.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import ru.slaviki.horror.home.mixin.client.GameRendererHomeAccessor;

/** Всё, что рисуется поверх мира: шкала шума и веки */
public final class Overlays {
	private static final int SEGMENTS = 22, SEG_W = 4, SEG_GAP = 1, BAR_H = 5;
	private static final int BAR_W = SEGMENTS * SEG_W + (SEGMENTS - 1) * SEG_GAP;
	private static final int BONE = 0xFFCCB896, AMBER = 0xFFD89038, CRIMSON = 0xFFC0392B;

	private Overlays() {
	}

	/** Шкала шума укрытия (0..40) над хотбаром, пока спрятан */
	public static void meter(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (HomeClient.loud < 0 || mc.options.hideGui) {
			return;
		}
		int cx = g.guiWidth() / 2;
		int x0 = cx - BAR_W / 2;
		int y = g.guiHeight() - 62;

		g.drawCenteredString(mc.font, HomeClient.friend.isEmpty() ? Component.translatable("hud.slaviki_home.noise") : Component.translatable("hud.slaviki_home.noise.friend", HomeClient.friend), cx, y - 11, HomeClient.friend.isEmpty() ? 0xC8CCB896 : 0xFFD89038);
		g.fill(x0 - 3, y - 2, x0 + BAR_W + 3, y + BAR_H + 2, 0x90100D0D);
		g.fill(x0 - 3, y - 2, x0 + BAR_W + 3, y - 1, 0x38CCB896);
		g.fill(x0 - 3, y + BAR_H + 1, x0 + BAR_W + 3, y + BAR_H + 2, 0x38CCB896);
		g.fill(x0 - 3, y - 1, x0 - 2, y + BAR_H + 1, 0x38CCB896);
		g.fill(x0 + BAR_W + 2, y - 1, x0 + BAR_W + 3, y + BAR_H + 1, 0x38CCB896);

		float level = Mth.clamp(HomeClient.displayLoud / 40f, 0f, 1f);
		int lit = Math.round(level * SEGMENTS);
		if (HomeClient.displayLoud > 0.4f && lit == 0) {
			lit = 1;
		}
		// тусклые деления: насколько громким это место может стать
		int maybe = Math.round(Mth.clamp(HomeClient.risk / 40f, 0f, 1f) * SEGMENTS);
		if (HomeClient.why > 0 && maybe > lit) {
			g.drawCenteredString(mc.font, Component.translatable("hud.slaviki_home.noise.risk" + HomeClient.why), cx, y - 21, 0x90CCB896);
		}
		for (int i = 0; i < SEGMENTS; i++) {
			int sx = x0 + i * (SEG_W + SEG_GAP);
			int color = i < lit ? tone((i + 0.5f) / SEGMENTS) : i < maybe ? tone((i + 0.5f) / SEGMENTS) & 0xFFFFFF | 0x58000000 : 0x2ECCB896;
			g.fill(sx, y, sx + SEG_W, y + BAR_H, color);
		}
		if (HomeClient.peakLoud > 0.6f) {
			float peakFrac = Mth.clamp(HomeClient.peakLoud / 40f, 0f, 1f);
			int px = x0 + Math.min(BAR_W - 2, Math.round(peakFrac * (BAR_W - 2)));
			g.fill(px, y - 1, px + 2, y + BAR_H + 1, tone(peakFrac));
		}
		// в проде сервер всегда шлёт danger = 0, отметка видна только в dev-окружении
		float danger = Math.min(40f, HomeClient.danger);
		if (danger > 0) {
			int dx = x0 + Math.round(danger / 40f * (BAR_W - 1));
			g.fill(dx, y - 3, dx + 1, y + BAR_H + 3, CRIMSON);
		}
	}

	/** Короткая подсказка при наведении на тело */
	public static void corpseHint(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || mc.options.hideGui || !(mc.crosshairPickEntity instanceof ru.slaviki.horror.home.Corpse corpse)) {
			return;
		}
		int cx = g.guiWidth() / 2;
		int y = g.guiHeight() / 2 + 22;
		Component title = Component.translatable("container.slaviki_home.corpse", corpse.getCustomName() == null ? Component.translatable("entity.slaviki_home.corpse") : corpse.getCustomName());
		Component hint = Component.translatable("hud.slaviki_home.corpse_hint");
		int w = Math.max(mc.font.width(title), mc.font.width(hint)) + 10;
		g.fill(cx - w / 2, y - 3, cx + w / 2, y + 20, 0x99100D0D);
		g.drawCenteredString(mc.font, title, cx, y, 0xFFE6D8AE);
		g.drawCenteredString(mc.font, hint, cx, y + 10, 0xFFC0C0B0);
	}

	private static int tone(float frac) {
		return frac >= 0.72f ? CRIMSON : frac >= 0.45f ? AMBER : BONE;
	}

	/** Сцена возвращения: темнота, веки, муть */
	public static void scene(GuiGraphics g, float partialTick) {
		float eyes = HomeClient.eyes(partialTick);
		int w = g.guiWidth();
		int h = g.guiHeight();
		if (eyes > 0) {
			blur(HomeClient.blur(partialTick), partialTick);
			int lid = Math.round(h / 2f * (1 - eyes));
			int soft = h / 8;
			g.fill(0, 0, w, lid, 0xFF000000);
			g.fillGradient(0, lid, w, lid + soft, 0xFF000000, 0);
			g.fill(0, h - lid, w, h, 0xFF000000);
			g.fillGradient(0, h - lid - soft, w, h - lid, 0, 0xFF000000);
		} else {
			g.fill(0, 0, w, h, 0xFF000000);
		}
		if (HomeClient.canSkip()) {
			g.drawCenteredString(Minecraft.getInstance().font, Component.translatable("hud.slaviki_home.skip"), w / 2, h - 16, 0x70CCB896);
		}
	}

	private static void blur(float radius, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		var blur = ((GameRendererHomeAccessor) mc.gameRenderer).slavikiHome$blur();
		if (blur != null && radius >= 1) {
			blur.setUniform("Radius", radius);
			blur.process(partialTick);
			mc.getMainRenderTarget().bindWrite(false);
		}
	}
}
