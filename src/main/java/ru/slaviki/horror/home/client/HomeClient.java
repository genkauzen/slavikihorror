package ru.slaviki.horror.home.client;

import java.util.UUID;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.home.HomeHiding;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.HomeNet;

/** Клиент только показывает: кровать и сцена возвращения, шкала шума. Шкаф - WardrobeClient. */
public class HomeClient implements ClientModInitializer {
	/** Во сколько раз прижат к полу тот, кто под кроватью */
	public static final float FLAT = .4f;
	/** Свой шум в блоках (меньше нуля - шкалы нет) и расстояние до него (в проде всегда 0) */
	static float loud = -1;
	static float danger, risk;
	static int why;
	static String friend = "";
	static float displayLoud;
	static float peakLoud;
	private static int peakHold;

	/** Сцена возвращения: длина 0 - не идёт */
	private static int length;
	private static int age;
	private static boolean canSkip;
	private static boolean jumpWas;

	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(HomeInit.CORPSE, CorpseRenderer::new);
		net.minecraft.client.gui.screens.MenuScreens.register(HomeInit.CORPSE_MENU, CorpseScreen::new);
		BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), HomeInit.MUD, HomeInit.CLAWS);
		BlockEntityRendererRegistry.register(HomeInit.WARDROBE_ENTITY, WardrobeRenderer::new);
		WardrobeClient.init();
		Swing.init();
		ClientPlayNetworking.registerGlobalReceiver(HomeNet.Meter.TYPE, (payload, context) -> {
			loud = payload.loud();
			danger = payload.danger();
			risk = payload.risk();
			why = payload.why();
			friend = payload.friend();
			if (loud < 0) {
				displayLoud = 0;
				peakLoud = 0;
				peakHold = 0;
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HomeNet.Hide.TYPE, (payload, context) -> {
			if (payload.kind() == HomeNet.NONE) {
				HomeHiding.SEEN.remove(payload.player());
			} else {
				HomeHiding.SEEN.put(payload.player(), payload);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HomeNet.Scene.TYPE, (payload, context) -> {
			length = payload.ticks();
			canSkip = payload.canSkip();
			age = 0;
			if (length > 0) {
				AfterSound.start();
			}
			Awake.stop();
			jumpWas = true;     // пробел, зажатый в момент смерти, не в счёт
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			HomeHiding.SEEN.clear();
			WardrobeClient.clear();
			loud = -1;
			danger = 0;
			displayLoud = 0;
			peakLoud = 0;
			peakHold = 0;
			length = 0;
			Awake.stop();
		});
		ClientTickEvents.END_CLIENT_TICK.register(HomeClient::tick);
		ClientTickEvents.END_CLIENT_TICK.register(WardrobeClient::tick);
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		if (!mc.isPaused()) {
			if (loud < 0) {
				displayLoud = 0;
				peakLoud = 0;
				peakHold = 0;
			} else {
				displayLoud = Mth.lerp(loud > displayLoud ? 0.45f : 0.18f, displayLoud, loud);
				if (displayLoud >= peakLoud) {
					peakLoud = displayLoud;
					peakHold = 18;
				} else if (peakHold > 0) {
					peakHold--;
				} else {
					peakLoud = Math.max(displayLoud, peakLoud * 0.90f - 0.15f);
				}
			}
		}
		if (length > 0 && !mc.isPaused()) {
			age++;
			boolean jump = mc.screen == null && mc.options.keyJump.isDown();
			if (canSkip && jump && !jumpWas) {
				ClientPlayNetworking.send(new HomeNet.Skip());
			}
			jumpWas = jump;
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			if (eaten()) {
				Awake.tick(mc, player, age);
			}
		}
		// тело лежит вдоль кровати, куда бы ни вертел головой
		for (HomeNet.Hide hide : HomeHiding.SEEN.values()) {
			var other = mc.level.getPlayerByUUID(hide.player());
			if (other != null) {
				other.yBodyRot = other.yBodyRotO = hide.body();
			}
		}
		if (kind() != HomeNet.NONE) {
			Crawl.set(player, false);
			// из-за спины было бы видно всё сквозь стены
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			player.yBodyRot = player.yBodyRotO = HomeHiding.SEEN.get(player.getUUID()).body();
		}
	}

	/** Как спрятан свой игрок */
	public static int kind() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player == null ? HomeNet.NONE : HomeHiding.kind(player);
	}

	public static boolean hidden(UUID player) {
		return HomeHiding.SEEN.containsKey(player);
	}

	/** Где лежит тот, кто под кроватью; null - не прячется */
	public static HomeNet.Hide place(UUID player) {
		return HomeHiding.SEEN.get(player);
	}

	/**
	 * Глаза в щели между полом и матрасом. Голова ползёт к тому краю, куда смотрит: по короткой стороне почти до самого края,
	 * по длинной меньше. Обзор полный, во все стороны.
	 */
	public static Vec3 eye(HomeNet.Hide hide, float yaw) {
		Vec3 along = Vec3.directionFromRotation(0, hide.body()), side = new Vec3(-along.z, 0, along.x), look = Vec3.directionFromRotation(0, yaw);
		return hide.place().add(along.scale(look.dot(along) * .72)).add(side.scale(look.dot(side) * .41)).add(0, .09, 0);
	}

	public static boolean scene() {
		return length > 0;
	}

	/** Доля сцены 0..1 */
	public static float progress(float partialTick) {
		return length == 0 ? 1 : Mth.clamp((age + partialTick) / length, 0, 1);
	}

	public static boolean canSkip() {
		return canSkip;
	}

	/** Его съели: пробуждение длинное, со своей сценой */
	private static boolean eaten() {
		return length >= ru.slaviki.horror.home.Comeback.LONG;
	}

	/** Очнувшийся видит только своё видение, а не настоящего, который ещё не ушёл, и не своё же тело */
	public static boolean dreams(net.minecraft.world.entity.Entity entity) {
		return length > 0 && eaten() && !Awake.ghost(entity);
	}

	/** Насколько всё ещё красное */
	public static float blood(float partialTick) {
		return eaten() ? Awake.blood(age + partialTick) : 0;
	}

	/** Радиус мути перед глазами */
	static float blur(float partialTick) {
		return eaten() ? Awake.blur(age + partialTick) : 12 * (1 - Math.min(1, (progress(partialTick) - .55f) / .4f));
	}

	/** Крен головы лёжа */
	public static float roll() {
		return eaten() ? 48 : 75;
	}

	/** Сколько открыты веки: 0 - темно. Два приёма: приоткрыл, сомкнул, открыл. */
	public static float eyes(float partialTick) {
		if (eaten()) {
			return Awake.eyes(age + partialTick);
		}
		float t = progress(partialTick);
		if (t < .55f) {
			return 0;
		}
		if (t < .63f) {
			return .35f * ease((t - .55f) / .08f);
		}
		if (t < .70f) {
			return .35f * (1 - ease((t - .63f) / .07f));
		}
		return ease((t - .70f) / .14f);
	}

	/** 1 - лежит на боку, 0 - встал */
	public static float lying(float t) {
		return 1 - ease((t - .80f) / .18f);
	}

	private static float ease(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}
}
