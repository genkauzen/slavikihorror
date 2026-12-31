package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.gui.GuiGraphics;

/** Книга на весь экран при любом масштабе интерфейса: целое число точек монитора на единицу, иначе буквы рвутся. */
public record Fit(float x, float y, float scale) {
	public static Fit of(Window window, int width, int height) {
		return of(window.getWidth(), window.getHeight(), window.getGuiScale(), width, height);
	}

	/** Мельче выбранного масштаба не рисуем, пока книга влезает; крупнее - если остаются поля */
	static Fit of(int across, int down, double gui, int width, int height) {
		double most = Math.min((double) across / width, (double) down / height);
		double dots = most < 1 ? most : Math.max(Math.max(1, Math.floor(most * .92)), Math.min(gui, Math.floor(most)));
		return new Fit((float) (Math.floor((across - width * dots) / 2) / gui), (float) (Math.floor((down - height * dots) / 2) / gui), (float) (dots / gui));
	}

	public int x(double mouse) {
		return (int) Math.floor((mouse - x) / scale);
	}

	public int y(double mouse) {
		return (int) Math.floor((mouse - y) / scale);
	}

	public void draw(GuiGraphics gui, Runnable book) {
		gui.pose().pushPose();
		gui.pose().translate(x, y, 0);
		gui.pose().scale(scale, scale, 1);
		book.run();
		gui.pose().popPose();
	}
}
