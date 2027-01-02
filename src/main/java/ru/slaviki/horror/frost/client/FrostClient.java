package ru.slaviki.horror.frost.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import ru.slaviki.horror.frost.FrostInit;
import ru.slaviki.horror.frost.Climate;
import ru.slaviki.horror.frost.Frosts;
import ru.slaviki.horror.frost.News;
import ru.slaviki.horror.frost.mixin.client.DeviceAccess;

public final class FrostClient implements ClientModInitializer {
	private static final ResourceLocation STRIP = FrostInit.id("textures/gui/alert.png");
	private static final ResourceLocation NOTE = FrostInit.id("textures/gui/note.png");
	private static final Frosts.Pulse EMPTY = new Frosts.Pulse(-1, 0, false, false, false, false);
	private static Frosts.Pulse pulse = EMPTY;
	private static float seconds;
	private static int alert, daily, kindFlash;
	private static long hudDay = Long.MIN_VALUE;
	private static Climate.Kind hudKind;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(Climate.Snapshot.TYPE, (snapshot, context) -> {
			Minecraft mc = context.client();
			long day = mc.level == null ? Long.MIN_VALUE : ru.slaviki.horror.night.Night.day(mc.level.getDayTime());
			Climate.clientSnapshot(snapshot, day);
			if (hudKind != null && hudKind != snapshot.kind()) kindFlash = 80;
			hudKind = snapshot.kind();
			if (day != Long.MIN_VALUE && day != hudDay) {
				hudDay = day;
				daily = 80;
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(Frosts.Pulse.TYPE, (next, context) -> {
			if (next.warning() && !pulse.warning()) alert = 120;
			if (!next.warning()) alert = 0;
			boolean refresh = next.peak() != pulse.peak();
			pulse = next;
			Frosts.clientPeak(next.peak());
			if (refresh && context.client().level != null) context.client().levelRenderer.allChanged();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			pulse = EMPTY;
			seconds = alert = daily = kindFlash = 0;
			hudDay = Long.MIN_VALUE;
			hudKind = null;
			Climate.clearClient();
			Frosts.clientPeak(false);
			Pillars.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(FrostClient::tick);
		HudRenderCallback.EVENT.register((gui, delta) -> draw(gui));
		WorldRenderEvents.AFTER_ENTITIES.register(Pillars::render);
		ClientPlayNetworking.registerGlobalReceiver(News.Edition.TYPE, (edition, context) -> context.client().setScreen(new Teletype(edition)));
		ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
			if (!(screen instanceof DeviceAccess device) || pulse.phase() < 0 || !ClientPlayNetworking.canSend(News.Ask.TYPE)) return;
			int room = (width - 250) / 2;
			Component label = Component.translatable("frost.news");
			int wide = mc.font.width(label) + 14;
			boolean compact = room < wide + 4;
			Screens.getButtons(screen).add(Button.builder(compact ? Component.literal("≡") : label,
					button -> ClientPlayNetworking.send(new News.Ask(device.frost$pos())))
					.bounds(width / 2 + 127, Math.max(3, height / 2 - 78), compact ? 20 : wide, 18)
					.tooltip(net.minecraft.client.gui.components.Tooltip.create(label)).build());
		});
	}

	/** Предупреждение о морозе стоит сверху по центру: остальные плашки ждут */
	public static boolean warns() { return alert > 0; }
	public static boolean peak() { return pulse.peak(); }
	public static boolean still() { return pulse.dusk() || pulse.peak(); }
	public static boolean coldAir() { return Climate.clientSnapshot() != null && Climate.clientSnapshot().temperature() <= -5; }
	public static float ice() { return Mth.clamp(seconds / 95, 0, 1); }
	public static float shiver() { return Mth.clamp((seconds - 30) / 50, 0, 1); }
	public static float numb() { return Mth.clamp(seconds - 119, 0, 1); }

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		seconds = Mth.lerp(.16f, seconds, pulse.seconds());
		if (alert > 0) alert--;
		if (daily > 0) daily--;
		if (kindFlash > 0) kindFlash--;
		if (Climate.clientSnapshot() != null && pulse.phase() >= 0) {
			long day = ru.slaviki.horror.night.Night.day(mc.level.getDayTime());
			if (day != hudDay) {
				hudDay = day;
				daily = 80;
			}
		}
		long time = mc.level.getGameTime();
		if (numb() > 0 && time % 26 == 0) mc.player.playSound(FrostInit.HEARTBEAT, .85f * numb(), .88f);
		if (!still() && !pulse.dawn()) {
			Pillars.clear();
			return;
		}
		if (pulse.dusk() && time % 135 == 0) mc.level.playLocalSound(mc.player.blockPosition().above(5),
				FrostInit.ICE_RING, SoundSource.AMBIENT, .6f, 1.5f, false);
		Pillars.tick(mc, pulse.dawn());
	}

	private static void draw(GuiGraphics gui) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.options.hideGui) return;
		int w = gui.guiWidth(), h = gui.guiHeight();
		int white = (int) (Mth.clamp((seconds - 60) / 60, 0, 1) * 102);
		if (white > 0) gui.fill(0, 0, w, h, white << 24 | 0xddefff);
		RenderSystem.enableBlend();
		if (pulse.unread()) gui.blit(NOTE, w - 22, mc.player == null || mc.player.getActiveEffects().isEmpty() ? 44 : 58, 0, 0, 16, 16, 16, 16);
		if (alert > 0) {
			int x = w / 2 - 110, y = 9;
			float fade = Math.min(1, Math.min(alert, 120 - alert) / 12f);
			gui.setColor(1, 1, 1, fade);
			gui.blit(STRIP, x, y, 0, 0, 220, 38, 220, 38);
			int left = 12000 - Math.floorMod(mc.level.getDayTime(), 24000);
			Component eta = left > 0 ? Component.translatable("frost.sunset", (left + 19) / 20) : Component.translatable("frost.now");
			gui.drawString(mc.font, Component.translatable("frost.alert"), x + 35, y + 9, 0xfff7f2dd, false);
			gui.drawString(mc.font, eta, x + 35, y + 21, 0xffbbd9e8, false);
			gui.setColor(1, 1, 1, 1);
		}
		Climate.Snapshot climate = Climate.clientSnapshot();
		if (climate != null && pulse.phase() >= 0 && (pulse.underdressed() || kindFlash > 0)) {
			int x = 8, y = h - 22;
			gui.fill(x + 2, y, x + 9, y + 16, 0xffd9e4e8);
			gui.fill(x + 4, y + 2, x + 7, y + 12, 0xff52626b);
			gui.fill(x + 2, y + 11, x + 9, y + 18, 0xffd9e4e8);
			gui.fill(x + 4, y + 13, x + 7, y + 17, 0xffbd3f38);
			gui.drawString(mc.font, Component.translatable("frost.hud.temperature", Math.round(climate.temperature())), x + 14, y + 5, 0xffe6f0f1, true);
			if (climate.storm()) gui.drawString(mc.font, Component.translatable("frost.hud.storm"), x + 14, y - 10, 0xffe6f0f1, true);
		}
		if (daily > 0 && climate != null && pulse.phase() >= 0) {
			int tonight = pulse.warning() || climate.kind() == Climate.Kind.DEADLY ? -25 : Math.round(Climate.nighttime(climate.kind()));
			Component note = Component.translatable(tonight < -5 ? "frost.daily" : "frost.daily.mild", tonight);
			int x = (w - mc.font.width(note)) / 2, y = alert > 0 ? 50 : 10;
			float fade = Math.min(1f, Math.min(daily, 81 - daily) / 10f);
			int bg = Math.max(8, (int) (fade * 204)), fg = Math.max(8, (int) (fade * 255));
			gui.fill(x - 8, y - 4, x + mc.font.width(note) + 8, y + 16, bg << 24 | 0x12202a);
			gui.drawString(mc.font, note, x, y, fg << 24 | 0xf0f5f5, false);
		}
		RenderSystem.disableBlend();
	}
}
