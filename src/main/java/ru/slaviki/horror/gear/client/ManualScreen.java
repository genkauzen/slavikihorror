package ru.slaviki.horror.gear.client;

import java.util.List;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** Инструкция к оборудованию. Помнит страницу до выхода из игры. */
final class ManualScreen extends Screen {
	private static int page;
	private List<Paper.Spot> spots = List.of();

	ManualScreen() {
		super(Component.translatable("item.slaviki_gear.manual"));
	}

	private static String key(String name) {
		return KeyMapping.createNameSupplier(name).get().getString();
	}

	private Fit fit() {
		return Fit.of(minecraft.getWindow(), Paper.W, Paper.H);
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
		renderTransparentBackground(gui);
		Fit fit = fit();
		var state = new ManualArt.State(page, GearClient.SAVE.getTranslatedKeyMessage().getString(), key("key.slaviki_radio.talk"), key("key.slavikihorror.crawl"), fit.x(mouseX), fit.y(mouseY));
		fit.draw(gui, () -> spots = ManualArt.draw(new GuiCanvas(gui, font), state).spots());
	}

	private void open(int next) {
		next = Math.clamp(next, 0, ManualArt.PAGES - 1);
		if (next != page) {
			page = next;
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1));
		}
	}

	private void turn(int by) {
		open(page + by);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		Fit fit = fit();
		Paper.Spot spot = Paper.at(spots, fit.x(x), fit.y(y));
		if (spot != null) {
			open(spot.arg());
		}
		return spot != null;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		turn((int) -Math.signum(vertical));
		return true;
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN) {
			turn(1);
			return true;
		}
		if (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP) {
			turn(-1);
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
}
