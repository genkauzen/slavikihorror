package ru.slaviki.horror.gear.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/** Экран игры */
public record GuiCanvas(GuiGraphics gui, Font font) implements Canvas {
	@Override
	public int width() {
		return gui.guiWidth();
	}

	@Override
	public int height() {
		return gui.guiHeight();
	}

	@Override
	public void rect(int x, int y, int w, int h, int argb) {
		if (w > 0 && h > 0) {
			gui.fill(x, y, x + w, y + h, argb);
		}
	}

	@Override
	public void text(String text, float x, float y, int argb, float scale) {
		gui.pose().pushPose();
		gui.pose().translate(Math.round(x), Math.round(y), 0);
		gui.pose().scale(scale, scale, 1);
		gui.drawString(font, text, 0, 0, argb, false);
		gui.pose().popPose();
	}

	@Override
	public int textWidth(String text) {
		return font.width(text);
	}

	@Override
	public List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		for (String line : text.split("\n", -1)) {
			if (line.isEmpty()) {
				lines.add("");
			} else {
				font.getSplitter().splitLines(line, width, Style.EMPTY).forEach(part -> lines.add(part.getString()));
			}
		}
		return lines;
	}

	@Override
	public void picture(ResourceLocation id, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th, int argb) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		gui.setColor((argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
		gui.blit(id, x, y, w, h, u, v, uw, vh, tw, th);
		gui.setColor(1, 1, 1, 1);
	}

	@Override
	public String tr(String key, Object... args) {
		return I18n.get(key, args);
	}
}
