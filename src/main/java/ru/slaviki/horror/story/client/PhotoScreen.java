package ru.slaviki.horror.story.client;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.trail.TrapBlock;

/** Экранчик фотоловушки: кадр в серой подсветке и строка с датой, как на настоящих. Листать - щелчок или стрелки. */
class PhotoScreen extends Screen {
	private static final int W = 288, H = 162, BAR = 13;

	private final List<TrapBlock.Frame> frames;
	private int index;
	/** Кадр появляется не сразу: старая матрица */
	private long shown = System.nanoTime();

	PhotoScreen(List<TrapBlock.Frame> frames) {
		super(Component.translatable("block.slaviki_story.photo_trap"));
		this.frames = frames;
	}

	private void turn(int by) {
		int next = Math.clamp(index + by, 0, Math.max(0, frames.size() - 1));
		if (next != index) {
			index = next;
			shown = System.nanoTime();
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(StoryInit.LIGHT_SWITCH_CLICK, 1.8f));
		}
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		turn(button == 1 || x < width / 2d ? -1 : 1);
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double sideways, double by) {
		turn(by > 0 ? -1 : 1);
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key == 263 || key == 262) {
			turn(key == 263 ? -1 : 1);
			return true;
		}
		if (minecraft.options.keyInventory.matches(key, scan)) {
			onClose();
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
		super.render(graphics, mouseX, mouseY, partial);
		int x = (width - W) / 2, y = (height - H - BAR) / 2;
		// корпус: крашеный металл с царапинами
		graphics.fill(x - 12, y - 12, x + W + 12, y + H + BAR + 12, 0xFF23281F);
		graphics.fill(x - 10, y - 10, x + W + 10, y + H + BAR + 10, 0xFF3A4133);
		graphics.fill(x - 3, y - 3, x + W + 3, y + H + BAR + 3, 0xFF0B0D0A);
		if (frames.isEmpty()) {
			graphics.fill(x, y, x + W, y + H + BAR, 0xFF141814);
			graphics.drawCenteredString(font, Component.translatable("photo.slaviki_story.none"), width / 2, y + H / 2, 0xFF8FA08C);
			return;
		}
		TrapBlock.Frame frame = frames.get(index);
		float age = (System.nanoTime() - shown) / 1e9f;
		ResourceLocation picture = StoryInit.id("textures/gui/photo/" + frame.what().name().toLowerCase(Locale.ROOT) + ".png");
		// одна и та же заготовка в разные ночи зеркалится: поляна та же, а кадр другой
		boolean flip = (frame.night() * 7 + frame.shot()) % 2 == 1;
		graphics.blit(picture, x, y, W, H, flip ? 256 : 0, 0, flip ? -256 : 256, 144, 256, 144);
		noise(graphics, x, y, age);
		graphics.fill(x, y + H, x + W, y + H + BAR, 0xFF050605);
		int clock = (frame.time() + 6000) % 24000, day = frame.night() + 1 + (frame.time() >= 18000 ? 1 : 0);
		Component line = Component.translatable("photo.slaviki_story.line", String.format(Locale.ROOT, "%02d.12", Math.floorMod(day - 1, 31) + 1),
				String.format(Locale.ROOT, "%02d:%02d", clock / 1000, clock % 1000 * 60 / 1000), -9 - Math.floorMod(frame.night() * 37, 17));
		graphics.drawString(font, line, x + 5, y + H + 3, 0xFFD6E0D0, false);
		String count = index + 1 + "/" + frames.size();
		graphics.drawString(font, count, x + W - 5 - font.width(count), y + H + 3, 0xFFD6E0D0, false);
	}

	private void noise(GuiGraphics graphics, int x, int y, float age) {
		RandomSource random = RandomSource.create(System.nanoTime() / 70_000_000L);
		int black = (int) (255 * Math.clamp(1 - age * 2.2f, 0, 1));
		if (black > 4) {
			graphics.fill(x, y, x + W, y + H, black << 24);
		}
		for (int i = 0; i < 90; i++) {
			int px = x + random.nextInt(W), py = y + random.nextInt(H);
			graphics.fill(px, py, px + 1 + random.nextInt(2), py + 1, 0x18FFFFFF);
		}
		int band = y + (int) (age * 38 % H);
		graphics.fill(x, band, x + W, Math.min(y + H, band + 2), 0x10FFFFFF);
	}
}
