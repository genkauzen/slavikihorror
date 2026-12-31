package ru.slaviki.horror.story.client;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import ru.slaviki.horror.story.StoryInit;

/** Общее для записки, журнала и терминала: лист посередине, чернила, закрывается той же клавишей, что инвентарь */
abstract class PaperScreen extends Screen {
	static final int INK = 0xFF2E2014;
	static final int FADED = 0xFF6B5334;
	static final int RED = 0xFF7A2417;

	private final ResourceLocation texture;
	private final int sheetWidth;
	private final int sheetHeight;
	/** 0 - на картинке только сам лист */
	private final int textureWidth;
	int left;
	int top;

	PaperScreen(Component title, String texture, int width, int height, int textureWidth) {
		super(title);
		this.texture = StoryInit.id("textures/gui/" + texture + ".png");
		this.sheetWidth = width;
		this.sheetHeight = height;
		this.textureWidth = textureWidth;
	}

	@Override
	protected void init() {
		left = (width - sheetWidth) / 2;
		top = Math.max(2, (height - sheetHeight) / 2);
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(graphics, mouseX, mouseY, partialTick);
		sheet(graphics);
	}

	void sheet(GuiGraphics graphics) {
		com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		if (textureWidth == 0) {
			// картинка целиком и крупнее листа (tools/papers): волокна бумаги видны при любом масштабе
			graphics.blit(texture, left, top, sheetWidth, sheetHeight, 0, 0, sheetWidth, sheetHeight, sheetWidth, sheetHeight);
		} else {
			graphics.blit(texture, left, top, 0, 0, sheetWidth, sheetHeight, textureWidth, 256);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (super.keyPressed(key, scan, modifiers)) {
			return true;
		}
		if (getFocused() == null && minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return false;
	}

	boolean over(double mouseX, double mouseY, int x, int y, int w, int h) {
		return mouseX >= left + x && mouseX < left + x + w && mouseY >= top + y && mouseY < top + y + h;
	}

	/** Строки от руки: каждая чуть сдвинута, но всегда одинаково. Возвращает y после последней. */
	int hand(GuiGraphics graphics, List<FormattedCharSequence> lines, int x, int y, int step, int color, int seed) {
		RandomSource random = RandomSource.create(seed * 31L + 7);
		for (FormattedCharSequence line : lines) {
			graphics.pose().pushPose();
			graphics.pose().translate(left + x + random.nextFloat() * 2, top + y + random.nextFloat() - .5f, 0);
			graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((random.nextFloat() - .5f) * .7f));
			graphics.drawString(font, line, 0, 0, color, false);
			graphics.pose().popPose();
			y += step;
		}
		return y;
	}

	List<FormattedCharSequence> wrap(Component text, int wide) {
		return font.split(text, wide);
	}
}
