package ru.slaviki.horror.update.client;

import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** Строка-кнопка в цветах нашего меню: без рамки, под курсором светлеет и подчёркивается */
final class Row extends AbstractButton {
	static final int TEXT = 0xFFB9AB9C, BRIGHT = 0xFFFFF3DC, AMBER = 0xFFE9B25C, DIM = 0xFF8A7E72;

	/** MAIN - главное действие экрана, с подложкой */
	enum Kind { MAIN, PLAIN, QUIET }

	record Line(Component text, boolean bright) {
	}

	private final Kind kind;
	private final Supplier<Line> line;
	private final Runnable press;

	Row(int x, int y, int width, Kind kind, Supplier<Line> line, Runnable press) {
		super(x, y, width, kind == Kind.QUIET ? 14 : 20, line.get().text());
		this.kind = kind;
		this.line = line;
		this.press = press;
	}

	static Row of(int x, int y, int width, Kind kind, Component text, Runnable press) {
		Line line = new Line(text, false);
		return new Row(x, y, width, kind, () -> line, press);
	}

	@Override
	public void onPress() {
		press.run();
	}

	@Override
	protected void renderWidget(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		Line now = line.get();
		setMessage(now.text());
		var font = Minecraft.getInstance().font;
		boolean lit = isHoveredOrFocused();
		int text = font.width(now.text()), x = kind == Kind.QUIET ? getX() : getX() + (width - text) / 2, y = getY() + (height - 8) / 2;
		if (kind != Kind.QUIET) {
			boolean main = kind == Kind.MAIN;
			gui.fill(getX(), getY(), getX() + width, getY() + height, lit ? 0xB03A2A1C : main ? 0xA02A1E15 : 0x70100C0A);
			gui.fill(getX(), getY() + height - 1, getX() + width, getY() + height, main ? lit ? BRIGHT : AMBER : lit ? TEXT : 0xFF40362F);
		}
		int color = lit ? BRIGHT : now.bright() || kind == Kind.MAIN ? AMBER : kind == Kind.QUIET ? DIM : TEXT;
		gui.drawString(font, now.text(), x, y, color, true);
		if (kind == Kind.QUIET && lit) {
			gui.fill(x, y + 10, x + text, y + 11, BRIGHT);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput out) {
		defaultButtonNarrationText(out);
	}
}
