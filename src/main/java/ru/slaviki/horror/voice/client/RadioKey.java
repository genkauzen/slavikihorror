package ru.slaviki.horror.voice.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.voice.RadioNet;
import ru.slaviki.horror.voice.Radios;

/** Держишь B - говоришь в рацию. Без своей рации у станции B включает и выключает её эфир. G в голосовом чате открывает группы, V - настройки, поэтому B. */
public final class RadioKey {
	private static final KeyMapping KEY = new KeyMapping("key.slaviki_radio.talk", GLFW.GLFW_KEY_B, KeyMapping.CATEGORY_MULTIPLAYER);
	private static volatile boolean held;
	private static LocalPlayer known;
	private static boolean sent, pressed;
	/** Сколько тиков ещё в эфире станция, которую я включил. Считает сервер, здесь - между его пакетами. */
	private static volatile int air;

	private RadioKey() {
	}

	/** Спрашивает и поток микрофона */
	public static boolean held() {
		return held;
	}

	/** Станция вышки передаёт мой голос: микрофон открыт без клавиши */
	public static boolean onAir() {
		return air > 0;
	}

	/** Осталось эфира, «4:32» */
	public static String clock(int ticks) {
		int seconds = (ticks + 19) / 20;
		return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
	}

	static void air(int left) {
		air = left;
	}

	/** Пока я в эфире, это видно всегда, а не только на экране станции */
	static void hud(GuiGraphics gui, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (air <= 0 || mc.options.hideGui) {
			return;
		}
		Component text = Component.translatable("hud.slaviki_radio.on_air", clock(air));
		int wide = mc.font.width(text);
		gui.fill(6, 6, 22 + wide, 20, 0xA0140C08);
		gui.fill(10, 10, 16, 16, air / 10 % 2 == 0 ? 0xFFE0402C : 0xFF6A2219);
		gui.drawString(mc.font, text, 19, 9, 0xFFF3DDA4, false);
	}

	public static boolean matches(int key, int scan) {
		return KEY.matches(key, scan);
	}

	public static Component name() {
		return KEY.getTranslatedKeyMessage();
	}

	static void init() {
		KeyBindingHelper.registerKeyBinding(KEY);
		ClientTickEvents.END_CLIENT_TICK.register(RadioKey::tick);
		HudRenderCallback.EVENT.register(RadioKey::hud);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			known = null;
			held = sent = pressed = false;
			air = 0;
			return;
		}
		if (player != known) {      // вход, возрождение, другой мир
			known = player;
			sent = false;
		}
		if (air > 0) {
			air--;
		}
		boolean down = mc.screen == null && player.isAlive() && isDown(mc.getWindow().getWindow());
		if (down && !pressed) {
			explain(player);
		}
		pressed = down;
		held = down && ready(player);
		if (held != sent && ClientPlayNetworking.canSend(RadioNet.Talk.TYPE)) {
			ClientPlayNetworking.send(new RadioNet.Talk(held));
			sent = held;
		}
	}

	/** Своя рация под рукой или большая на столе вышки */
	private static boolean ready(LocalPlayer player) {
		return Radios.working(player) != null || RadioBlock.near(player.level(), player.getEyePosition()) != null;
	}

	/** Почему рация молчит */
	private static void explain(LocalPlayer player) {
		String why = null;
		if (!ready(player)) {
			if (!Radios.belt(player).isEmpty()) {
				why = Radios.belt(player).stream().anyMatch(r -> r.getOrDefault(Radios.ON, true)) ? "dead" : "is_off";
			} else if (player.getInventory().contains(stack -> stack.is(Radios.RADIO))) {
				why = "not_on_belt";
			}
		} else if (!FabricLoader.getInstance().isModLoaded("voicechat")) {
			why = "no_chat";
		}
		if (why != null) {
			player.displayClientMessage(Component.translatable("message.slaviki_radio." + why), true);
		}
	}

	/** Напрямую, а не через KeyMapping: при совпадении клавиш игра отдаёт нажатие только одной */
	private static boolean isDown(long window) {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(KEY);
		if (key.getValue() < 0) {
			return false;
		}
		return key.getType() == InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
				: key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(window, key.getValue());
	}
}
