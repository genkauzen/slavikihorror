package ru.slaviki.horror.frost.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.slaviki.horror.frost.News;
import ru.slaviki.horror.frost.FrostInit;

final class Teletype extends Screen {
	private final News.Edition edition;
	private final List<String> rows = new ArrayList<>();
	private int printed, length, wide;

	Teletype(News.Edition edition) {
		super(Component.translatable("frost.news"));
		this.edition = edition;
	}

	@Override
	protected void init() {
		rows.clear();
		length = 0;
		wide = Math.min(340, width - 24);
		for (var line : edition.lines()) {
			String rest = line.getString();
			while (!rest.isEmpty()) {
				String piece = font.plainSubstrByWidth(rest, wide - 46);
				if (piece.length() < rest.length() && piece.lastIndexOf(' ') > 0) piece = piece.substring(0, piece.lastIndexOf(' '));
				if (piece.isEmpty()) break;
				rows.add(piece);
				length += piece.length();
				rest = rest.substring(piece.length()).stripLeading();
			}
			rows.add("");
		}
	}

	@Override
	public boolean isPauseScreen() { return false; }

	@Override
	public void tick() {
		if (printed >= length) return;
		printed += 2;
		if (printed % 6 == 0) minecraft.player.playSound(FrostInit.TELETYPE, .12f, 1.8f);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (printed < length) printed = length;
		else onClose();
		return true;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		super.render(g, mouseX, mouseY, partial);
		int high = 51 + rows.size() * 11, x = (width - wide) / 2, y = (height - high) / 2;
		g.fill(x - 6, y - 5, x + wide + 6, y + high + 5, 0xff202322);
		g.fill(x, y, x + wide, y + high, 0xffded7ba);
		for (int i = 5; i < high - 4; i += 8) {
			g.fill(x + 4, y + i, x + 7, y + i + 3, 0xff393c35);
			g.fill(x + wide - 7, y + i, x + wide - 4, y + i + 3, 0xff393c35);
		}
		g.drawString(font, title, x + 20, y + 12, 0xff903b28, false);
		Component day = Component.translatable("frost.day", edition.day());
		g.drawString(font, day, x + wide - 20 - font.width(day), y + 12, 0xff474837, false);
		g.fill(x + 17, y + 25, x + wide - 17, y + 26, 0xff82765d);
		int left = printed, lineY = y + 34;
		for (String row : rows) {
			String visible = row.substring(0, Math.min(row.length(), left));
			g.drawString(font, visible, x + 20, lineY, 0xff242b28, false);
			left -= visible.length();
			if (left == 0 && printed < length) {
				int head = x + 20 + font.width(visible);
				g.fill(head, lineY + 9, head + 7, lineY + 11, 0xffa5422e);
				g.fill(head - 2, lineY + 11, head + 9, lineY + 16, 0xff434844);
				break;
			}
			lineY += 11;
		}
	}
}
