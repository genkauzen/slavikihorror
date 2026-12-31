package ru.slaviki.horror.client.badge;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.badge.Look;
import ru.slaviki.horror.badge.Sign;

/** Жетон крупно, на нитке: качнулся перед глазами и ушёл вниз. Не окно: ходить и смотреть он не мешает. */
public final class BadgeView {
	private static final ResourceLocation TOKEN = texture("badge"), FROST = texture("badge_frost"), SIGNS = texture("badge_signs");
	private static final int SIZE = 32, SCALE = 2, SIGN = 18;
	private static final int LASTS = 20 * 5;
	private static Look look;
	private static int age;

	private BadgeView() {
	}

	private static ResourceLocation texture(String name) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/gui/" + name + ".png");
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Look.TYPE, (seen, context) -> show(seen));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> look = null);
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (look == null || client.isPaused()) {
				return;
			}
			// свой жетон убран из руки - и картинки нет
			if (client.player == null || look.own() && !client.player.isHolding(Badges.BADGE)) {
				age = Math.max(age, LASTS - 8);
			}
			if (++age > LASTS) {
				look = null;
			}
		});
		HudRenderCallback.EVENT.register((graphics, delta) -> render(graphics, delta.getGameTimeDeltaPartialTick(false)));
	}

	public static void show(Look seen) {
		look = seen;
		age = 0;
	}

	public static void render(GuiGraphics graphics, float partial) {
		Minecraft client = Minecraft.getInstance();
		if (look == null || client.options.hideGui || client.screen != null) {
			return;
		}
		float at = age + partial, in = Mth.clamp(Math.min(at / 6, (LASTS - at) / 7), 0, 1);
		in = in * in * (3 - 2 * in);
		float swing = Mth.sin(at * .24f) * 9 * (float) Math.exp(-at * .045f);
		int middle = graphics.guiWidth() / 2, wide = SIZE * SCALE;
		float top = graphics.guiHeight() - 52 - 34 - (wide + 10) * in + (1 - in) * 60;
		boolean known = look.sign() != Look.NONE;
		if (look.own()) {
			hang(graphics, middle - (known ? wide * .62f : 0), top, swing, FROST, null, in);
			if (known) {
				hang(graphics, middle + wide * .62f, top, -swing * .8f, TOKEN, Sign.of(look.sign()), in);
			}
		} else if (known) {
			hang(graphics, middle, top, swing, TOKEN, Sign.of(look.sign()), in);
		}
		int alpha = (int) (255 * in);
		if (alpha < 12) {
			return;
		}
		Font font = client.font;
		int y = graphics.guiHeight() - 52 - 26;
		Component first = look.own() ? known ? Component.translatable("badge.slavikihorror.ward", look.name()) : Component.translatable("badge.slavikihorror.alone")
				: Component.translatable("badge.slavikihorror." + (known ? "shown" : "none"), look.name());
		graphics.drawCenteredString(font, first, middle, y, alpha << 24 | 0xE6DCCB);
		if (known) {
			graphics.drawCenteredString(font, Sign.of(look.sign()).text(), middle, y + 11, alpha << 24 | 0xD9A27A);
		}
	}

	/** Кружок качается вокруг ушка, за которое держат нитку */
	private static void hang(GuiGraphics graphics, float x, float y, float swing, ResourceLocation face, Sign sign, float in) {
		var pose = graphics.pose();
		pose.pushPose();
		pose.translate(x, y, 0);
		pose.mulPose(Axis.ZP.rotationDegrees(swing));
		pose.scale(SCALE, SCALE, 1);
		RenderSystem.enableBlend();
		graphics.setColor(1, 1, 1, in);
		// нитка в два стежка
		graphics.fill(-1, -10, 0, 3, 0xFF8C8372);
		graphics.fill(0, -10, 1, 3, 0xFF5E574B);
		graphics.blit(face, -SIZE / 2, -4, 0, 0, SIZE, SIZE, SIZE, SIZE);
		if (sign != null) {
			graphics.blit(SIGNS, -SIGN / 2, 2, sign.picture() * SIGN, 0, SIGN, SIGN, SIGN * Sign.PICTURES, SIGN);
			int left = -(sign.notches() * 3 - 1) / 2;
			for (int i = 0; i < sign.notches(); i++) {
				graphics.fill(left + i * 3, 20, left + i * 3 + 1, 24, 0xFF3A1E18);
				graphics.fill(left + i * 3 + 1, 21, left + i * 3 + 2, 25, 0x96E4AC82);
			}
		}
		graphics.setColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		pose.popPose();
	}
}
