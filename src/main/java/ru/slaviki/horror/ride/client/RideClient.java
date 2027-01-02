package ru.slaviki.horror.ride.client;

import java.util.HashMap;
import java.util.Map;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;
import ru.slaviki.horror.ride.Pumps;
import ru.slaviki.horror.ride.RideInit;
import ru.slaviki.horror.ride.RideInit.Control;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles.Kind;

public final class RideClient implements ClientModInitializer {
	static final KeyMapping KEY = binding("start", GLFW.GLFW_KEY_V);
	private static final KeyMapping BLADE = binding("blade", GLFW.GLFW_KEY_G);
	private static final KeyMapping HORN = binding("horn", GLFW.GLFW_KEY_R);
	private static final KeyMapping SAND = binding("sand", GLFW.GLFW_KEY_N);
	private static final KeyMapping LOCK = binding("lock", GLFW.GLFW_KEY_K);
	private static final Map<Vehicle, Motor> MOTORS = new HashMap<>();
	private static final boolean[] seats = new boolean[4];
	private static boolean held, light, blade, horn, sand;
	static Vehicle driver, filling;

	private static KeyMapping binding(String name, int key) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.slaviki_ride." + name, key, KeyMapping.CATEGORY_GAMEPLAY));
	}

	@Override
	public void onInitializeClient() {
		for (Kind kind : Kind.values()) {
			var layer = new ModelLayerLocation(RideInit.id(kind.id), "main");
			EntityModelLayerRegistry.registerModelLayer(layer, () -> RideModel.layer(kind));
			EntityRendererRegistry.register(kind.type, ctx -> new RideRenderer(ctx, layer, kind));
		}
		BlockEntityRenderers.register(Pumps.TYPE, PumpRenderer::new);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> MOTORS.clear());
		ClientPlayNetworking.registerGlobalReceiver(RideInit.Blueprint.TYPE, (msg, ctx) ->
				ctx.client().getToasts().addToast(new BlueprintToast(msg.name())));
		ClientEntityEvents.ENTITY_LOAD.register((e, world) -> {
			if (e instanceof Vehicle v) MOTORS.put(v, null);
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((e, world) -> MOTORS.remove(e));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (driver != null && mc.player != null && driver.getControllingPassenger() == mc.player) {
				float lost = driver.takeImpact();
				if (lost >= 15) ClientPlayNetworking.send(new RideInit.Impact(driver.getId(), lost));
			}
		});
		ClientTickEvents.START_CLIENT_TICK.register(RideClient::tick);
		HudRenderCallback.EVENT.register((g, dt) -> Dashboard.draw(g));
	}

	public static Iterable<Vehicle> tracked() { return MOTORS.keySet(); }

	/** Клавиши, которые держит съёмочная студия: настоящей клавиатуры у неё нет */
	public static final java.util.Set<String> STUDIO = new java.util.HashSet<>();

	private static boolean pressed(Minecraft mc, KeyMapping mapping) {
		return STUDIO.contains(mapping.getName()) || down(mc, KeyBindingHelper.getBoundKeyOf(mapping), mapping);
	}

	/**
	 * Читает клавишу напрямую: на V, G, N и L висят голосовой чат и достижения, а ваниль отдаёт клавишу
	 * только одной привязке. За рулём чужие нажатия на той же клавише гасим, чтобы не открывали окна.
	 */
	private static boolean down(Minecraft mc, InputConstants.Key key, KeyMapping own) {
		if (key.getValue() < 0) return false;
		for (KeyMapping other : mc.options.keyMappings) {
			if (other != own && other.saveString().equals(key.getName())) {
				while (other.consumeClick()) {}
			}
		}
		long window = mc.getWindow().getWindow();
		return key.getType() == InputConstants.Type.MOUSE ? GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS
				: InputConstants.isKeyDown(window, key.getValue());
	}

	private static void send(Vehicle vehicle, int action) {
		ClientPlayNetworking.send(new Control(vehicle.getId(), action));
	}

	private static void tick(Minecraft mc) {
		var p = mc.player;
		filling = null;
		boolean active = p != null && mc.screen == null && !p.isSpectator();
		if (active && !p.isPassenger() && Pumps.hasSupply(p) && mc.hitResult instanceof EntityHitResult hit
				&& hit.getEntity() instanceof Vehicle v && v.kind != Kind.SLED && v.atCap(hit.getLocation().subtract(v.position()))) {
			filling = v;
			if (mc.options.keyUse.isDown()) send(v, Control.POUR);
		}
		if (active && !p.isPassenger() && mc.options.keyUse.isDown() && mc.hitResult instanceof EntityHitResult hit
				&& hit.getEntity() instanceof Vehicle v
				&& (v.flipped() && p.getMainHandItem().isEmpty() || !v.flipped() && v.broken() && p.getMainHandItem().is(RideInit.ITEMS.get("wire"))))
			send(v, Control.HOLD);
		boolean lock = LOCK.consumeClick();
		if (active && p.getVehicle() instanceof Vehicle v && v.kind != Kind.SLED) {
			if (lock && v.kind.cab()) send(v, Control.LOCK);
			for (int i = 0; i < v.kind.seats; i++) {
				boolean now = down(mc, InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_1 + i), null);
				if (now && !seats[i]) send(v, Control.SEAT + i);
				seats[i] = now;
			}
		} else java.util.Arrays.fill(seats, false);
		Vehicle next = p != null && p.getControlledVehicle() instanceof Vehicle v ? v : null;
		if (next != driver) {
			held = false;
			driver = next;
			Dashboard.reset();
		}
		boolean click = KEY.consumeClick();
		if (driver == null) {
			BLADE.consumeClick();
			HORN.consumeClick();
			SAND.consumeClick();
		} else {
			var input = p.input;
			driver.input(active ? input.forwardImpulse : 0, active ? -input.leftImpulse : 0, active && input.jumping);
			boolean down = active && (pressed(mc, KEY) || click);
			if (down && !held) send(driver, Control.PRESS);
			if (!down && held) send(driver, Control.RELEASE);
			held = down;
			// L оставляем достижениям вне машины.
			boolean now = active && down(mc, InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_L), null);
			if (now && !light) send(driver, Control.LIGHT);
			light = now;
			now = active && (pressed(mc, BLADE) | BLADE.consumeClick());
			if (now && !blade) send(driver, Control.BLADE);
			blade = now;
			now = active && (pressed(mc, HORN) | HORN.consumeClick());
			if (now && !horn) send(driver, Control.HORN);
			horn = now;
			now = active && (pressed(mc, SAND) | SAND.consumeClick());
			if (now && !sand) send(driver, Control.SAND);
			sand = now;
		}
		if (p == null || mc.isPaused()) return;
		for (var entry : MOTORS.entrySet()) {
			var v = entry.getKey();
			if (!v.engine() || v.level() != mc.level) continue;
			var motor = entry.getValue();
			if (motor == null || motor.isStopped() || motor.moving != (v.kmh > 2)) {
				if (motor != null) motor.finish();
				motor = new Motor(v);
				entry.setValue(motor);
				mc.getSoundManager().play(motor);
			}
			if (v.kind == Kind.PLOW && v.tickCount % 32 == 0) {
				mc.level.playLocalSound(v.getX(), v.getY(), v.getZ(), RideInit.sound("beacon"), SoundSource.NEUTRAL, .3f, .9f, false);
			}
		}
	}

	private static final class Motor extends AbstractTickableSoundInstance {
		private final Vehicle vehicle;
		private final boolean moving;

		Motor(Vehicle v) {
			super(RideInit.sound(v.kmh > 2 ? "drive" : "idle"), SoundSource.NEUTRAL, RandomSource.create());
			vehicle = v;
			moving = v.kmh > 2;
			looping = true;
			tick();
		}

		void finish() { stop(); }

		@Override
		public void tick() {
			var mc = Minecraft.getInstance();
			if (vehicle.isRemoved() || !vehicle.engine() || vehicle.level() != mc.level || !MOTORS.containsKey(vehicle)) {
				stop();
				return;
			}
			float rpm = Mth.clamp(vehicle.kmh / (vehicle.kind.speed * 4.32f), 0, 1);
			x = vehicle.getX();
			y = vehicle.getY();
			z = vehicle.getZ();
			pitch = (vehicle.kind.cab() ? .64f : .84f) + rpm * .86f;
			volume = (.43f + rpm * .48f) * (mc.player != null && vehicle.hasPassenger(mc.player) ? 1.65f : 1);
		}
	}
}
