package ru.slaviki.horror.client;

import com.mojang.blaze3d.systems.RenderSystem;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.night.Cold;
import ru.slaviki.horror.frost.Climate;
import ru.slaviki.horror.frost.client.FrostClient;

/** Холод на экране: иней по краям, дрожь и пар изо рта у всех, кто дышит на морозе */
public final class Rimed {
	private static final ResourceLocation ICE = ResourceLocation.withDefaultNamespace("textures/misc/powder_snow_outline.png");
	private static float want, now, before;

	private Rimed() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Cold.Rime.TYPE, (rime, context) -> want = rime.cold());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> want = now = before = 0);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			before = now;
			now += (want - now) * .04f;
			if (mc.level != null && !mc.isPaused()) {
				breath(mc);
			}
		});
		HudRenderCallback.EVENT.register((graphics, delta) -> render(graphics, delta.getGameTimeDeltaPartialTick(false)));
	}

	/** Для съёмки: сразу столько инея */
	public static void show(float cold) {
		want = now = before = cold;
	}

	public static void render(GuiGraphics graphics, float partial) {
		Minecraft mc = Minecraft.getInstance();
		float alpha = Climate.clientSnapshot() == null ? Cold.rime(Mth.lerp(partial, before, now)) : FrostClient.ice();
		if (alpha <= .01f || !mc.options.getCameraType().isFirstPerson()) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		// чем холоднее, тем дальше иней заходит в кадр. Середина чистая всегда
		int out = (int) (w * .16f * (1 - alpha));
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.enableBlend();
		graphics.setColor(.80f, .88f, 1, alpha * .8f);
		graphics.blit(ICE, -out, -out * h / w, -90, 0, 0, w + out * 2, h + out * 2 * h / w, w + out * 2, h + out * 2 * h / w);
		graphics.setColor(1, 1, 1, 1);
		RenderSystem.disableBlend();
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
	}

	/** Выдох раз в 3 секунды, у каждого в своё время. Двойник дышит так же: пар его не выдаёт. */
	private static void breath(Minecraft mc) {
		long time = mc.level.getGameTime();
		for (var entity : mc.level.entitiesForRendering()) {
			boolean breathes = entity instanceof net.minecraft.world.entity.player.Player player && !player.isSpectator() || entity instanceof Intruder body && body.mimic() != null;
			if (!breathes || (time + entity.getId() * 17L) % 62 > 3 || entity.isInvisible() || entity.isUnderWater()
					|| entity.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) > 24 * 24) {
				continue;
			}
			BlockPos head = BlockPos.containing(entity.getEyePosition());
			boolean cold = Climate.clientSnapshot() != null
					? FrostClient.coldAir() || entity == mc.player && FrostClient.ice() > .04f
					: Cold.bitter(mc.level, head);
			if (!mc.level.canSeeSky(head) || !cold) {
				continue;
			}
			// от первого лица облачко рождается дальше и ниже, чтобы не залепить глаза
			boolean own = entity == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
			Vec3 look = Vec3.directionFromRotation(entity.getXRot(), ((LivingEntity) entity).yHeadRot);
			Vec3 mouth = entity.getEyePosition().add(look.scale(own ? .75 : .32)).add(0, own ? -.38 : -.16, 0);
			Vec3 go = look.scale(.022).add(entity.getDeltaMovement().multiply(.5, 0, .5));
			if (ru.slaviki.horror.client.intruder.GrabView.leads()) {
				return;      // пар закрыл бы его лицо
			}
			mc.level.addParticle(ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z, go.x, .004, go.z);
		}
	}
}
