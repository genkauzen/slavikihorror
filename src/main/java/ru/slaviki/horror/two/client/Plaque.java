package ru.slaviki.horror.two.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import ru.slaviki.horror.frost.client.FrostClient;
import ru.slaviki.horror.two.TwoInit;
import ru.slaviki.horror.two.TwoNet;

/** Плашка по центру сверху: новое дело, новое место, дело закрыто. Выезжает, стоит пять секунд и уходит вверх, к строке цели. */
final class Plaque {
	private static final int IN = 14, STAYS = 100, OUT = 16, LIFE = IN + STAYS + OUT, MOST = 230;
	private static final ResourceLocation FRAME = TwoInit.id("textures/gui/plaque.png"), DONE = TwoInit.id("textures/gui/done.png");
	private static final Deque<TwoNet.Banner> QUEUE = new ArrayDeque<>();
	private static int age;

	private Plaque() {
	}

	static void add(TwoNet.Banner banner) {
		if (QUEUE.size() < 4) {
			QUEUE.add(banner);
		}
	}

	static boolean up() {
		return !QUEUE.isEmpty();
	}

	static void clear() {
		QUEUE.clear();
		age = 0;
	}

	static void tick(Minecraft mc) {
		if (QUEUE.isEmpty() || mc.screen != null || mc.isPaused() || FrostClient.warns()) {
			return;
		}
		if (age == 0) {
			mc.getSoundManager().play(SimpleSoundInstance.forUI(TwoInit.PLAQUE, "done".equals(QUEUE.peek().kind()) ? 1.15f : 1, .5f));
		}
		if (++age >= LIFE) {
			QUEUE.poll();
			age = 0;
		}
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	/** Углы целые, стороны тянутся */
	private static void frame(GuiGraphics gui, int x, int y, int w, int h) {
		int b = 12, tw = 64, th = 48;
		int[] xs = {x, x + b, x + w - b}, ws = {b, w - 2 * b, b}, us = {0, b, tw - b}, uw = {b, tw - 2 * b, b};
		int[] ys = {y, y + b, y + h - b}, hs = {b, h - 2 * b, b}, vs = {0, b, th - b}, vh = {b, th - 2 * b, b};
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				if (i != 1 || j != 1) {
					gui.blit(FRAME, xs[i], ys[j], ws[i], hs[j], us[i], vs[j], uw[i], vh[j], tw, th);
				}
			}
		}
	}

	static void render(GuiGraphics gui, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (QUEUE.isEmpty() || age == 0 || mc.options.hideGui || mc.screen != null || FrostClient.warns()) {
			return;
		}
		TwoNet.Banner banner = QUEUE.peek();
		Font font = mc.font;
		float t = age + partial, shown = t < IN ? ease(t / IN) : 1 - ease((t - IN - STAYS) / OUT);
		int most = Math.min(MOST, gui.guiWidth() - 40);
		List<FormattedCharSequence> lines = font.split(banner.line(), most - 24);
		float big = Math.min(1.5f, (most - 20f) / Math.max(1, font.width(banner.title())));
		int wide = (int) Math.max(font.width(banner.title()) * big, lines.stream().mapToInt(font::width).max().orElse(0)) + 34;
		int high = 30 + lines.size() * 10, x = (gui.guiWidth() - wide) / 2, y = 14;
		int alpha = (int) (shown * 255);
		if (alpha < 8) {
			return;
		}
		gui.pose().pushPose();
		gui.pose().translate(0, (1 - shown) * -18, 50);
		gui.fill(x + 2, y + 2, x + wide - 2, y + high - 2, (int) (shown * 0xC4) << 24 | 0x0F1318);
		RenderSystem.enableBlend();
		gui.setColor(1, 1, 1, shown);
		frame(gui, x, y, wide, high);
		if ("done".equals(banner.kind())) {
			gui.blit(DONE, x + wide / 2 - 8, y - 8, 0, 0, 16, 16, 16, 16);
		}
		gui.setColor(1, 1, 1, 1);
		gui.pose().pushPose();
		gui.pose().translate(x + wide / 2f - font.width(banner.title()) * big / 2, y + 9, 0);
		gui.pose().scale(big, big, 1);
		gui.drawString(font, banner.title(), 0, 0, alpha << 24 | (banner.kind().equals("place") ? 0xDCE6EE : 0xE8D3A6), false);
		gui.pose().popPose();
		int row = y + 25;
		for (FormattedCharSequence line : lines) {
			gui.drawString(font, line, x + (wide - font.width(line)) / 2, row, alpha << 24 | 0xA9B4BD, false);
			row += 10;
		}
		gui.pose().popPose();
	}
}
