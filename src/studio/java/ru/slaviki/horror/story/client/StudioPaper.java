package ru.slaviki.horror.story.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/** Для съёмки: открыть бумагу. use - предмет в руке, shift - эфир из журнала, click x y - щёлкнуть по листу, key код, wheel ±1 и at доля доля - клавиша, колесо и щелчок по окну. */
public final class StudioPaper {
	private StudioPaper() {
	}

	public static void step(Minecraft mc, String[] p) {
		switch (p[1]) {
			case "use" -> mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
			case "terminal" -> {
				var server = mc.getSingleplayerServer();
				server.execute(() -> ru.slaviki.horror.story.StudioTerminal.open(server.getPlayerList().getPlayer(mc.player.getUUID())));
			}
			case "shift" -> ShiftScreen.ask(0);
			case "click" -> {
				if (mc.screen instanceof PaperScreen paper) {
					paper.mouseClicked(paper.left + Integer.parseInt(p[2]), paper.top + Integer.parseInt(p[3]), 0);
				}
			}
			case "key" -> mc.screen.keyPressed(Integer.parseInt(p[2]), 0, 0);
			case "wheel" -> mc.screen.mouseScrolled(mc.screen.width / 2.0, mc.screen.height / 2.0, 0, Integer.parseInt(p[2]));
			case "at" -> mc.screen.mouseClicked(mc.screen.width * Double.parseDouble(p[2]), mc.screen.height * Double.parseDouble(p[3]), 0);
			default -> mc.setScreen(null);
		}
	}
}
