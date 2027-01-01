package ru.slaviki.horror.client;

import java.util.LinkedHashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.track.Tracks;

/** Следы на снегу: плоские вмятины одной пачкой. Их медленно заметает прямо на глазах. */
public final class TrackRenderer {
	private static final RenderType TYPE = RenderType.entityTranslucentCull(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/tracks.png"));
	private static final float SHAPES = Tracks.Shape.values().length;
	private static final int MOST = 600;
	private static final double FAR = 48;

	/** wear отсчитан от начала сеанса: сейчас замело wear + drift */
	private record Seen(Tracks.Print print, float wear) {
	}

	private static final Map<Integer, Seen> ALL = new LinkedHashMap<>();
	private static float rate;
	/** Сколько намело с входа в мир, теми же долями */
	private static double drift;

	private TrackRenderer() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Tracks.Payload.TYPE, (tracks, context) -> {
			rate = tracks.rate();
			tracks.gone().forEach(ALL::remove);
			tracks.fresh().forEach(print -> ALL.put(print.id(), new Seen(print, (float) (print.wear() - drift))));
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ALL.clear());
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.isPaused() || ALL.isEmpty()) {
				return;
			}
			drift += rate;
			if (client.level == null || client.level.getGameTime() % 20 == 0) {
				ALL.values().removeIf(seen -> seen.wear + drift >= seen.print.lifetime());
			}
		});
		WorldRenderEvents.AFTER_ENTITIES.register(TrackRenderer::render);
	}

	private static void render(WorldRenderContext context) {
		if (ALL.isEmpty() || context.world().dimension() != Level.OVERWORLD || context.consumers() == null) {
			return;
		}
		Vec3 eye = context.camera().getPosition();
		PoseStack poses = context.matrixStack();
		VertexConsumer out = context.consumers().getBuffer(TYPE);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int drawn = 0;
		for (Seen seen : ALL.values()) {
			Tracks.Print p = seen.print;
			double x = p.x() - eye.x, y = p.y() - eye.y, z = p.z() - eye.z;
			if (x * x + z * z > FAR * FAR || context.frustum() != null && !context.frustum().isVisible(new net.minecraft.world.phys.AABB(p.x() - .6, p.y() - .1, p.z() - .6, p.x() + .6, p.y() + .1, p.z() + .6))) {
				continue;
			}
			if (++drawn > MOST) {
				break;
			}
			float left = 1 - Mth.clamp((float) (seen.wear + drift) / p.lifetime(), 0, 1);
			int light = LevelRenderer.getLightColor(context.world(), pos.set(p.x(), p.y() + .3, p.z()));
			// издалека плоское пятно дрожит, поэтому чем дальше, тем выше лежит
			float lift = .006f + (float) Math.sqrt(x * x + y * y + z * z) * .0006f;
			poses.pushPose();
			poses.translate(x, y + lift, z);
			poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-p.yaw() * 360f / 256));
			int shape = p.shape().ordinal();
			float u0 = shape / SHAPES, u1 = (shape + 1) / SHAPES;
			if (p.left()) {
				float swap = u0;
				u0 = u1;
				u1 = swap;
			}
			float half = .5f;
			int alpha = (int) (Math.min(1, left * 1.6f) * 215);
			var pose = poses.last();
			corner(out, pose, -half, half, u1, 0, alpha, light);
			corner(out, pose, half, half, u0, 0, alpha, light);
			corner(out, pose, half, -half, u0, 1, alpha, light);
			corner(out, pose, -half, -half, u1, 1, alpha, light);
			poses.popPose();
		}
	}

	private static void corner(VertexConsumer out, PoseStack.Pose pose, float x, float z, float u, float v, int alpha, int light) {
		out.addVertex(pose, x, 0, z).setColor(255, 255, 255, alpha).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
	}
}
