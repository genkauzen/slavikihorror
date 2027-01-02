package ru.slaviki.horror.ride.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.ride.RideInit;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Pumps;
import net.minecraft.world.item.ItemStack;

final class Dashboard {
	private static final ResourceLocation PANEL = RideInit.id("textures/gui/dashboard.png");
	private static float speed, fuel, turn, key, oil, cold, blade, power;
	private static long last;

	static void reset() {
		speed = fuel = turn = key = oil = cold = blade = power = 0;
	}

	static void draw(GuiGraphics g) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui) return;
		glare(mc, g);
		Vehicle v = RideClient.driver != null ? RideClient.driver : RideClient.filling;
		if (v == null && mc.player.getVehicle() instanceof Vehicle car && car.kind.cab()) v = car;
		if (v == null) return;
		long now = System.nanoTime();
		float dt = Math.min(.1f, (now - last) * 1e-9f);
		last = now;
		float f = 1 - (float)Math.exp(-dt * 12);
		boolean fill = v == RideClient.filling, on = v.ignition() || fill;
		power += ((on ? 1 : 0) - power) * f;
		float kick = power * (1 - power);
		speed += ((on ? v.kmh + 120 * kick : 0) - speed) * f;
		fuel += ((on ? v.fuel() / Vehicle.TANK + kick : 0) - fuel) * f;
		key += ((v.inserted() ? 1 : 0) - key) * f;
		turn += ((v.cranking() ? 86 : v.ignition() ? 48 : 0) - turn) * f;
		oil += ((on && !v.engine() ? 1 : 0) - oil) * f;
		cold += ((on && v.cold() ? 1 : 0) - cold) * f;
		blade += ((v.lowered() ? 1 : 0) - blade) * f;
		int x = g.guiWidth() - 122, y = g.guiHeight() - (g.guiWidth() < 444 ? 104 : 56);
		RenderSystem.enableBlend();
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		if (fill) {
			g.blit(PANEL, 50, 0, 50, 0, 40, 48, 128, 128);
		} else {
			g.blit(PANEL, 0, 0, 0, 0, 116, 48, 128, 128);
			needle(g, 26, 24, -130 + 2.6f * Math.min(100, speed), 16);
			lamp(g, 92, 6, 0, oil);
			lamp(g, 103, 6, 10, cold);
			lamp(g, 92, 17, 20, blade);
			lamp(g, 103, 17, 30, v.caught() || v.engine() ? power : 0);
			if (key > .01f) {
				g.pose().pushPose();
				g.pose().translate(101 + 10 * (1 - key), 35 + 9 * (1 - key), 0);
				g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
				g.blit(PANEL, -4, -4, 48, 52, 9, 18, 128, 128);
				g.pose().popPose();
			}
		}
		needle(g, 69, 28, -61 + 122 * Math.min(1, fuel), 11);
		g.fill(0, -16, 116, 0, 0xe0202325);
		g.drawString(mc.font, Component.translatable("ride.gauge", Pumps.litres(Math.round(v.fuel() * 10))), 3, -12, 0xfff3e4bc);
		if (v.locked()) {
			g.fill(104, -10, 113, -3, 0xffdfa14c);
			g.renderOutline(105, -14, 7, 6, 0xffdfa14c);
			g.fill(108, -8, 109, -5, 0xff202325);
		}
		for (int i = 0; i < RideInit.PARTS.length; i++) if (v.missing(i)) {
			g.pose().pushPose();
			g.pose().translate(41 + i * 10, -13, 0);
			g.pose().scale(.625f, .625f, 1);
			g.renderFakeItem(new ItemStack(RideInit.ITEMS.get(RideInit.PARTS[i])), 0, 0);
			g.fill(1, 16, 15, 18, 0xffda5136);
			g.pose().popPose();
		}
		if (!fill && !v.engine() && v == RideClient.driver) {
			String state = v.flooded() ? "flooded" : v.caught() ? "release" : v.cranking() ? "wait"
					: !v.inserted() ? "insert" : !v.ignition() ? "turn" : v.missing(0) ? "broken" : v.fuel() == 0 ? "empty" : "hold";
			Component text = Component.translatable("ride." + state, RideClient.KEY.getTranslatedKeyMessage());
			g.drawString(mc.font, text, 115 - mc.font.width(text), -27, v.caught() ? 0xffb9f3aa : 0xfff3e4bc);
		}
		g.pose().popPose();
		RenderSystem.disableBlend();
	}

	private static void needle(GuiGraphics g, int x, int y, float angle, int size) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().mulPose(Axis.ZP.rotationDegrees(angle));
		g.blit(PANEL, -1, -size, 64, 68 - size, 3, size + 3, 128, 128);
		g.pose().popPose();
	}

	private static void lamp(GuiGraphics g, int x, int y, int u, float alpha) {
		g.setColor(1, 1, 1, alpha);
		g.blit(PANEL, x, y, u, 52, 9, 9, 128, 128);
		g.setColor(1, 1, 1, 1);
	}

	private static void glare(Minecraft mc, GuiGraphics g) {
		var camera = mc.gameRenderer.getMainCamera();
		Vec3 eye = camera.getPosition();
		for (Vehicle v : RideClient.tracked()) {
			if (v.level() != mc.level || !v.lights() || v.hasPassenger(mc.player) || v.distanceToSqr(eye) > 48 * 48) continue;
			Vec3 lens = RideRenderer.lens(v, 1), d = eye.subtract(lens);
			double front = d.normalize().dot(v.forward());
			if (front < .958 || d.normalize().dot(new Vec3(camera.getLookVector())) > -.75) continue;
			if (mc.level.clip(new ClipContext(lens, eye, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, v)).getType() != HitResult.Type.MISS) continue;
			int alpha = (int)(155 * Mth.clamp((front - .958) * 25, 0, 1) * (1 - d.length() / 50));
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24 | 0xffecc0);
			break;
		}
	}
}
