package ru.slaviki.horror.fest.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import ru.slaviki.horror.fest.FestInit;

/**
 * Главное меню: ночная деревня под Новый год. Все координаты - в пикселях наброска 1664x936, картинки в половину.
 * Слои расходятся вслед за мышью, по дороге проезжает машина, а раз в пару минут в одном окне кто-то стоит.
 */
public final class MenuScene {
	private static final int W = 1664, H = 936;
	private static final ResourceLocation SKY = texture("sky"), FAR = texture("far"), VILLAGE = texture("village"), FRONT = texture("front"), CAR = texture("car");
	private static final ResourceLocation[] DARK = {texture("dark0"), texture("dark1"), texture("dark2")};
	/** Тёмные окна: те же прямоугольники, что в blender/fest_menu.py */
	private static final int[][] DARK_AT = {{752, 563, 44, 56}, {968, 690, 80, 52}, {1213, 580, 44, 40}};
	private static final int[][] PIPES = {{817, 444}, {508, 548}, {1060, 548}, {1352, 456}, {1550, 561}};
	/** Гирлянды под крышами: от, до, высота */
	private static final int[][] GARLANDS = {{335, 515, 664}, {620, 850, 668}, {935, 1105, 668}, {1390, 1590, 668}};
	private static final int[][] TREE = {{1412, 462}, {1422, 546}, {1440, 661}, {1457, 749}, {1463, 362}, {1508, 590}, {1511, 208}, {1561, 196}, {1567, 433},
			{1567, 721}, {1609, 809}, {1613, 590}, {1615, 155}, {1479, 855}, {1530, 345}};
	private static final int[] BULBS = {0xFF5A4D, 0xFFD24A, 0x6BE58A, 0x6AA8FF};
	private static float mx, my;

	private MenuScene() {
	}

	private static ResourceLocation texture(String name) {
		return FestInit.id("textures/menu/" + name + ".png");
	}

	public static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		int width = g.guiWidth(), height = g.guiHeight();
		double time = Util.getMillis() / 1000.0;
		float tx = (float) (mc.mouseHandler.xpos() / Math.max(1, mc.getWindow().getScreenWidth()) - .5);
		float ty = (float) (mc.mouseHandler.ypos() / Math.max(1, mc.getWindow().getScreenHeight()) - .5);
		mx = Mth.lerp(.08f, mx, Mth.clamp(tx, -.5f, .5f));
		my = Mth.lerp(.08f, my, Mth.clamp(ty, -.5f, .5f));
		float scale = Math.max(width / (float) W, height / (float) H) * 1.05f;

		g.fill(0, 0, width, height, 0xFF10163A);
		g.pose().pushPose();
		// по центру по ширине, низом к низу экрана
		g.pose().translate((width - W * scale) / 2, height - H * scale + H * (scale - Math.max(width / (float) W, height / (float) H)) / 2, 0);
		g.pose().scale(scale, scale, 1);
		RenderSystem.enableBlend();

		layer(g, SKY, 6, 3);
		layer(g, FAR, 16, 7);
		snow(g, time, 90, 2, 18, 5, 0x80C8D8FF);

		g.pose().pushPose();
		g.pose().translate(-mx * 28, -my * 10, 0);
		image(g, VILLAGE, 0, 0, W, H, 832, 468);
		darkWindow(g, time);
		for (int[] pipe : PIPES) {
			smoke(g, time, pipe[0], pipe[1]);
		}
		for (int i = 0; i < GARLANDS.length; i++) {
			int[] line = GARLANDS[i];
			for (int x = line[0], n = 0; x <= line[1]; x += 22, n++) {
				bulb(g, x, line[2] + (int) (6 * Math.sin((x - line[0]) / 30.0)), BULBS[(n + i) % BULBS.length], time * 2.2 + n * 1.7 + i, 4);
			}
		}
		car(g, time);
		g.pose().popPose();

		snow(g, time, 70, 3, 34, 11, 0xB0E4EEFF);
		g.pose().pushPose();
		g.pose().translate(-mx * 52, -my * 18, 0);
		image(g, FRONT, 0, 0, W, H, 832, 468);
		for (int i = 0; i < TREE.length; i++) {
			bulb(g, TREE[i][0], TREE[i][1], 0xFFC24A, time * 1.6 + i * 2.3, 6);
		}
		g.pose().popPose();
		snow(g, time, 34, 6, 64, 23, 0xD8FFFFFF);

		g.pose().popPose();
		RenderSystem.disableBlend();
	}

	private static void layer(GuiGraphics g, ResourceLocation texture, int px, int py) {
		g.pose().pushPose();
		g.pose().translate(-mx * px, -my * py, 0);
		image(g, texture, 0, 0, W, H, 832, 468);
		g.pose().popPose();
	}

	private static void image(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h, int tw, int th) {
		g.blit(texture, x, y, w, h, 0, 0, tw, th, tw, th);
	}

	/** Гирлянда дышит: поверх нарисованной лампочки ореол и яркая точка */
	private static void bulb(GuiGraphics g, int x, int y, int color, double phase, int size) {
		double glow = Math.max(0, Math.sin(phase));
		int halo = (int) (glow * 70), core = 90 + (int) (glow * 165);
		g.fill(x - size * 2, y - size, x + size * 2, y + size, halo / 2 << 24 | color);
		g.fill(x - size, y - size * 2, x + size, y + size * 2, halo / 2 << 24 | color);
		g.fill(x - size / 2, y - size / 2, x + size / 2, y + size / 2, core << 24 | color);
	}

	private static void smoke(GuiGraphics g, double time, int x, int y) {
		for (int i = 0; i < 7; i++) {
			double age = (time * .16 + i / 7.0 + x * .013) % 1;
			int size = 10 + (int) (age * 30) / 2 * 2;
			int cx = x + (int) (age * 60 + Math.sin(age * 9 + x) * 10) / 4 * 4, cy = y - 8 - (int) (age * 170) / 4 * 4;
			int color = (int) ((1 - age) * Math.min(1, age * 6) * 105) << 24 | 0xB8C2E0;
			g.fill(cx - size / 2, cy - size / 2 + 4, cx + size / 2, cy + size / 2 - 4, color);
			g.fill(cx - size / 2 + 4, cy - size / 2, cx + size / 2 - 4, cy - size / 2 + 4, color);
		}
	}

	/** Снежинки без состояния: место каждой считается из номера и времени */
	private static void snow(GuiGraphics g, double time, int count, int size, double speed, int seed, int color) {
		for (int i = 0; i < count; i++) {
			int h = (i + seed * 131) * 0x9E3779B1;
			double a = (h >>> 16) / 65536.0, b = (h & 0xFFFF) / 65536.0;
			double y = (b * H + time * speed * (.8 + a * .5)) % (H + 20) - 10;
			double x = Math.floorMod((int) (a * (W + 200) + time * speed * .25 + Math.sin(time * .7 + i) * (size * 5) - mx * size * 14), W + 200) - 100;
			g.fill((int) x / 2 * 2, (int) y / 2 * 2, (int) x / 2 * 2 + size, (int) y / 2 * 2 + size, color);
		}
	}

	private static void car(GuiGraphics g, double time) {
		double cycle = 38, drive = 24, t = (time + 31) % cycle;
		if (t > drive) {
			return;
		}
		int x = (int) (-180 + (W + 360) * t / drive), y = 752 + (int) (time * 6 % 2);
		// свет фар стелется по дороге
		for (int i = 0; i < 9; i++) {
			g.fill(x + 124 + i * 14, y + 44 - i, x + 138 + i * 14, y + 62 + i, (52 - i * 5) << 24 | 0xFFE2A0);
		}
		image(g, CAR, x, y, 128, 64, 128, 64);
		boolean blink = (time * 2 % 2) < 1;
		g.fill(x + 88, y + 10, x + 100, y + 16, blink ? 0xE0FFB040 : 0x60FFB040);
		g.fill(x + 2, y + 42, x + 8, y + 48, 0xC0FF3A30);
	}

	/** Раз в пару минут свет в одном окне гаснет на несколько секунд, и там кто-то есть */
	private static void darkWindow(GuiGraphics g, double time) {
		double period = 131, from = 47, lasts = 7;
		long turn = (long) (time / period);
		double t = time % period - from;
		if (t < 0 || t > lasts) {
			return;
		}
		int which = (int) Math.floorMod(turn * 5 + 1, (long) DARK.length);
		int[] at = DARK_AT[which];
		// гаснет с одним морганием, загорается сразу
		if (t < .12 || t > .22) {
			image(g, DARK[which], at[0], at[1], at[2], at[3], at[2], at[3]);
		}
	}
}
