package ru.slaviki.horror.fest.client;

import java.util.List;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Одна строка совета на экране загрузки мира. Меняется каждые семь секунд. */
public final class Tips {
	public static final int COUNT = 25;
	private static final int SEED = (int) (Util.getNanos() % COUNT);

	private Tips() {
	}

	public static void render(GuiGraphics g) {
		Font font = Minecraft.getInstance().font;
		int n = Math.floorMod(SEED + (int) (Util.getMillis() / 7000) * 7, COUNT);
		List<FormattedCharSequence> lines = font.split(Component.translatable("tip.slaviki_fest." + n), Math.min(320, g.guiWidth() - 40));
		int y = g.guiHeight() - 16 - lines.size() * 11;
		for (FormattedCharSequence line : lines) {
			g.drawCenteredString(font, line, g.guiWidth() / 2, y, 0xFFE8C98C);
			y += 11;
		}
	}
}
