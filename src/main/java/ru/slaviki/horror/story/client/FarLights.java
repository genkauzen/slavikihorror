package ru.slaviki.horror.story.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;

/**
 * Окна соседней вышки за сотню блоков: тёплое пятно в тумане. Видно, что там живут, что погас свет или закрыли ставни,
 * но не видно, что именно происходит.
 */
public final class FarLights {
	private static final ResourceLocation SPOT = StoryInit.id("textures/environment/far_light.png");
	/** Ближе NEAR светят сами лампы, дальше FAR не видно ничего */
	private static final double NEAR = 38, FULL = 70, FAR = 330;
	/** Радиус вышки с запасом: пятно выносится к глазу, иначе его закроют стены самой комнаты */
	private static final double OUT = 10;

	private static Map<BlockPos, Float> lights = Map.of();
	/** Что показано сейчас: лампы гаснут не мгновенно */
	private static final Map<BlockPos, Float> shown = new HashMap<>();
	private static long last;

	private FarLights() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(StoryNet.Lights.TYPE, (payload, context) -> lights = payload.all());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			lights = Map.of();
			shown.clear();
		});
	}

	/** mist - густота тумана этой ночи */
	public static void render(WorldRenderContext context, float mist) {
		if (lights.isEmpty() && shown.isEmpty() || context.world().dimension() != Level.OVERWORLD) {
			return;
		}
		long now = System.nanoTime();
		float step = Math.min(1, (now - last) / 1e9f * 9);
		last = now;
		lights.keySet().forEach(pos -> shown.putIfAbsent(pos, 0f));
		shown.replaceAll((pos, value) -> value + (Math.abs(lights.getOrDefault(pos, 0f)) - value) * step);
		shown.values().removeIf(value -> value < .004f);

		float dark = 1 - Night.daylight(context.world().getDayTime());
		Vec3 eye = context.camera().getPosition();
		Vector3f left = context.camera().getLeftVector(), up = context.camera().getUpVector();
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		double time = (context.world().getGameTime() % 24000 + context.tickCounter().getGameTimeDeltaPartialTick(false)) / 20;
		for (Map.Entry<BlockPos, Float> one : shown.entrySet()) {
			Vec3 to = one.getKey().getCenter().add(0, 1.7, 0).subtract(eye);
			double far = to.length();
			if (far < NEAR || far > FAR) {
				continue;
			}
			float bright = one.getValue() * (float) (Mth.clamp((far - NEAR) / (FULL - NEAR), 0, 1) * Mth.clamp((FAR - far) / 90, 0, 1));
			bright *= (float) Math.exp(-far * .0052 * mist) * (.12f + .88f * dark);
			if (lights.getOrDefault(one.getKey(), 0f) < 0) {
				// рядом с ним лампы дрожат: соседи заметят раньше хозяев
				bright *= Math.sin(time * 31) * Math.sin(time * 11.3) > .25 ? .25f : 1;
			}
			Vec3 at = to.scale((far - OUT) / far);
			// ореол в тумане и полоса окон: шире, чем выше
			float halo = 6 + (float) far * .05f;
			spot(buffer, at, left, up, halo, halo * .8f, 1, .52f, .2f, bright * .3f);
			spot(buffer, at, left, up, 4.6f + (float) far * .008f, 1.9f + (float) far * .006f, 1, .68f, .34f, bright * .75f);
		}
		MeshData mesh = buffer.build();
		if (mesh == null) {
			return;
		}
		RenderSystem.getModelViewStack().pushMatrix().set(context.positionMatrix());
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, SPOT);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		// яркость в цвете, а не в прозрачности: шейдер игры выбрасывает точки прозрачнее .1, и у пятна был бы резкий край
		RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
		BufferUploader.drawWithShader(mesh);
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.getModelViewStack().popMatrix();
		RenderSystem.applyModelViewMatrix();
	}

	private static void spot(BufferBuilder buffer, Vec3 at, Vector3f left, Vector3f up, float wide, float high, float red, float green, float blue, float alpha) {
		for (int i = 0; i < 4; i++) {
			float a = i == 0 || i == 3 ? -wide : wide, b = i < 2 ? -high : high;
			buffer.addVertex((float) at.x + left.x * a + up.x * b, (float) at.y + left.y * a + up.y * b, (float) at.z + left.z * a + up.z * b)
					.setUv(a > 0 ? 1 : 0, b > 0 ? 1 : 0).setColor(red * alpha, green * alpha, blue * alpha, 1);
		}
	}
}
