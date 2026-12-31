package ru.slaviki.horror.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.crawl.Crawl;

/** C - ползти, пока держишь. Отпустил под низким потолком - лежит дальше и встаёт сам, как только есть место: это делает ванильный подбор позы */
final class CrawlKey {
	private static final KeyMapping KEY = new KeyMapping("key.slavikihorror.crawl", GLFW.GLFW_KEY_C, KeyMapping.CATEGORY_MOVEMENT);
	private static LocalPlayer known;
	private static boolean sent;

	private CrawlKey() {
	}

	static void init() {
		KeyBindingHelper.registerKeyBinding(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(CrawlKey::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			known = null;
			return;
		}
		if (player != known) {      // вход в мир или возрождение: на сервере тоже новый игрок
			known = player;
			sent = false;
		}
		boolean crawl = mc.screen == null && isDown(mc.getWindow().getWindow()) && Crawl.allowed(player);
		Crawl.set(player, crawl);
		if (crawl != sent && ClientPlayNetworking.canSend(Crawl.Payload.TYPE)) {
			ClientPlayNetworking.send(new Crawl.Payload(crawl));
			sent = crawl;
		}
	}

	/** Читаем клавишу напрямую: C в ваниле занята панелями творческого режима, а при совпадении игра отдаёт нажатие только одной */
	private static boolean isDown(long window) {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(KEY);
		if (key.getValue() < 0) {
			return false;
		}
		return key.getType() == InputConstants.Type.MOUSE
				? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
				: key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(window, key.getValue());
	}
}
