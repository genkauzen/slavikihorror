package ru.slaviki.horror.client.intruder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Veils;
import ru.slaviki.horror.intruder.Veils.Kind;

/** Личные видения на стороне того, кому они показаны. Гаснут сами, даже если сервер промолчит. */
public final class VeilsClient {
	private record Key(Kind kind, int entity) {
	}

	private record Shown(long since, long until, UUID who) {
	}

	private static final Map<Key, Shown> ALL = new HashMap<>();
	private static long now;

	private VeilsClient() {
	}

	static void init() {
		net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap.INSTANCE.putBlocks(net.minecraft.client.renderer.RenderType.translucent(),
				ru.slaviki.horror.intruder.Props.CHALK_MARK, ru.slaviki.horror.intruder.Props.FUEL_STAIN);
		ClientPlayNetworking.registerGlobalReceiver(Veils.Payload.TYPE, (veil, context) -> {
			if (veil.kind() == Kind.CLEAR) {
				ALL.clear();
			} else if (veil.ticks() <= 0) {
				ALL.remove(new Key(veil.kind(), veil.entity()));
			} else {
				ALL.put(new Key(veil.kind(), veil.entity()), new Shown(now, now + Math.min(veil.ticks(), Veils.LONGEST), veil.who().orElse(null)));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ALL.clear());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.isPaused()) {
				return;
			}
			now++;
			if (!ALL.isEmpty()) {
				ALL.values().removeIf(shown -> shown.until <= now);
				flakes(client);
			}
		});
		HudRenderCallback.EVENT.register((graphics, delta) -> white(graphics, delta.getGameTimeDeltaPartialTick(false)));
	}

	public static boolean has(Kind kind, int entity) {
		return !ALL.isEmpty() && ALL.containsKey(new Key(kind, entity));
	}

	public static boolean has(int entity, Kind kind) {
		return has(kind, entity);
	}

	/** Кем это существо кажется именно нам, null - тем же, чем всем */
	public static UUID mask(int entity) {
		Shown shown = ALL.isEmpty() ? null : ALL.get(new Key(Kind.MASK, entity));
		return shown == null ? null : shown.who;
	}

	/** 0..1, насколько снег сейчас закрывает глаза: налетает рывком, расходится медленнее */
	public static float snow(float partial) {
		Shown shown = ALL.isEmpty() ? null : ALL.get(new Key(Kind.SNOW, -1));
		if (shown == null) {
			return 0;
		}
		float at = now + partial - shown.since, left = shown.until - now - partial;
		return Mth.clamp(Math.min(at / 5, left / 9), 0, 1);
	}

	private static void flakes(Minecraft client) {
		float force = snow(0);
		if (force <= 0 || client.player == null || client.level == null) {
			return;
		}
		Vec3 eye = client.player.getEyePosition(), ahead = client.player.getViewVector(1);
		var random = client.level.random;
		// ветер бьёт сбоку: хлопья летят поперёк взгляда, а не висят перед лицом
		Vec3 wind = new Vec3(-ahead.z, 0, ahead.x).normalize();
		for (int i = 0; i < 70 * force; i++) {
			Vec3 at = eye.add(ahead.scale(.6 + random.nextDouble() * 5)).add(wind.scale(-2.5 + random.nextDouble() * 3))
					.add(0, (random.nextDouble() - .45) * 3.2, 0);
			client.level.addParticle(ParticleTypes.SNOWFLAKE, at.x, at.y, at.z, wind.x * (.5 + random.nextDouble() * .5), -.04 + random.nextGaussian() * .06, wind.z * (.5 + random.nextDouble() * .5));
		}
	}

	private static void white(GuiGraphics graphics, float partial) {
		float force = snow(partial);
		if (force > 0) {
			// ночью метель серая: белый прямоугольник выдал бы картинку поверх игры
			Minecraft client = Minecraft.getInstance();
			float day = client.level == null ? 0 : ru.slaviki.horror.night.Night.daylight(client.level.getDayTime());
			int grey = (int) Mth.lerp(day, 58, 205);
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), (int) (force * 242) << 24 | grey << 16 | grey + 4 << 8 | grey + 10);
		}
	}
}
