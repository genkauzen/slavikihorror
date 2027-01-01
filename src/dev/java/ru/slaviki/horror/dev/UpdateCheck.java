package ru.slaviki.horror.dev;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.slf4j.LoggerFactory;

/** tools/update.py: проходит обновление нажатиями на настоящие кнопки и снимает каждый экран. -Dslaviki.update.act=load | undo | look */
public class UpdateCheck implements ClientModInitializer {
	private static final String ACT = System.getProperty("slaviki.update.act");
	private static final String SCREEN = "screen.slavikihorror.update.";
	private static int step, wait, age;

	@Override
	public void onInitializeClient() {
		if (ACT != null) {
			ClientTickEvents.END_CLIENT_TICK.register(UpdateCheck::tick);
		}
	}

	private static void tick(Minecraft mc) {
		if (mc.getOverlay() != null || mc.screen == null || --wait > 0) {
			return;
		}
		if (++age > 20 * 90) {
			say("застрял на шаге " + step);
			Runtime.getRuntime().halt(3);
		}
		switch (step) {
			case 0 -> {
				if (mc.screen instanceof TitleScreen) {
					next(80);
				}
			}
			case 1 -> {
				shot(mc, "menu");
				next(10);
			}
			case 2 -> {
				if (ACT.equals("look")) {
					mc.stop();
					step = 99;
				} else if (press(mc, "menu.slavikihorror.update")) {
					next(5);
				}
			}
			case 3 -> {
				if (find(mc, SCREEN + (ACT.equals("undo") ? "undo" : "load")) != null) {
					wait = 30;
					step++;
				}
			}
			case 4 -> {
				shot(mc, ACT.equals("undo") ? "latest" : "found");
				next(10);
			}
			case 5 -> {
				press(mc, SCREEN + (ACT.equals("undo") ? "undo" : "load"));
				next(ACT.equals("undo") ? 20 : 3);
			}
			case 6 -> {
				shot(mc, ACT.equals("undo") ? "ask" : "loading");
				next(5);
			}
			case 7 -> {
				if (find(mc, SCREEN + (ACT.equals("undo") ? "undo.yes" : "swap")) != null) {
					next(20);
				}
			}
			case 8 -> {
				shot(mc, ACT.equals("undo") ? "ask" : "ready");
				next(10);
			}
			case 9 -> {
				say("закрываю игру кнопкой");
				press(mc, SCREEN + (ACT.equals("undo") ? "undo.yes" : "swap"));
				step = 99;
			}
			default -> {
			}
		}
	}

	private static void next(int ticks) {
		step++;
		wait = ticks;
		age = 0;
	}

	private static AbstractWidget find(Minecraft mc, String key) {
		for (var one : mc.screen.children()) {
			if (one instanceof AbstractWidget widget && widget.getMessage().getContents() instanceof TranslatableContents text && (text.getKey().equals(key) || key.startsWith("menu.") && text.getKey().startsWith(key))) {
				return widget;
			}
		}
		return null;
	}

	/** Мышью, через сам экран: заодно видно, что кнопку никто не перекрыл */
	private static boolean press(Minecraft mc, String key) {
		AbstractWidget widget = find(mc, key);
		if (widget == null) {
			return false;
		}
		say("нажимаю " + widget.getMessage().getString() + " в " + widget.getX() + "," + widget.getY());
		return mc.screen.mouseClicked(widget.getX() + 20, widget.getY() + widget.getHeight() / 2.0, 0);
	}

	private static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "update_" + ACT + "_" + name + ".png", mc.getMainRenderTarget(), message -> { });
	}

	private static void say(String text) {
		LoggerFactory.getLogger("UpdateCheck").info(text);
	}
}
