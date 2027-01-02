package ru.slaviki.horror.rail.client;

import java.util.EnumMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.GhostTrainEntity;
import ru.slaviki.horror.rail.RailInit;

/** Поезд-призрак: те же модели вагонов чёрным силуэтом со светлыми окнами и 42 фигурами в окнах (42-я отдаёт честь). */
public final class GhostTrainRenderer extends EntityRenderer<GhostTrainEntity> {
	private static final CarKind[] CONSIST = {CarKind.LOCO, CarKind.COACH, CarKind.COACH, CarKind.COMPARTMENT, CarKind.COACH};
	private static final int[] FIGURES_PER_CAR = {0, 11, 11, 10, 10};
	/** Центры 6 окон пассажирского вагона вдоль Z (в блоках от середины вагона) */
	private static final float[] WINDOW_Z = {5.06f, 3.12f, 1.12f, -0.88f, -2.88f, -4.88f};
	private static final int UV = OverlayTexture.NO_OVERLAY;
	private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

	private final Map<CarKind, RailModel> models = new EnumMap<>(CarKind.class);
	private final Map<CarKind, ResourceLocation> ghostTextures = new EnumMap<>(CarKind.class);

	public GhostTrainRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		for (CarKind kind : CONSIST) {
			if (!models.containsKey(kind)) {
				models.put(kind, new RailModel(ctx.bakeLayer(RailModel.layerId(kind)), kind));
				ghostTextures.put(kind, RailInit.id("textures/rail/ghost_" + kind.id + ".png"));
			}
		}
	}

	@Override
	public ResourceLocation getTextureLocation(GhostTrainEntity entity) {
		return ghostTextures.get(CarKind.LOCO);
	}

	@Override
	public boolean shouldRender(GhostTrainEntity entity, Frustum frustum, double camX, double camY, double camZ) {
		return entity.distanceToSqr(camX, camY, camZ) < 192.0 * 192.0;
	}

	@Override
	public void render(GhostTrainEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
		// нос тепловоза на x = 0, состав тянется на восток (+X) и движется на запад (-X)
		float cursorX = 0f;
		for (int i = 0; i < CONSIST.length; i++) {
			CarKind kind = CONSIST[i];
			RailModel model = models.get(kind);
			ResourceLocation tex = ghostTextures.get(kind);
			float centerX = cursorX + kind.half;

			pose.pushPose();
			pose.translate(centerX, 0.0, 0.0);
			// поворот на запад (-X): локальный +Z -> -X, локальный +X -> +Z
			pose.mulPose(Axis.YP.rotationDegrees(-90f));
			// чуть шире стоящих вагонов (1.03), чтобы поезд-призрак проходил сквозь них без мерцания
			pose.scale(1.03f, 1.02f, 1.0f);
			model.resetPose();
			model.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(tex)), LightTexture.FULL_BRIGHT, UV);

			int figures = FIGURES_PER_CAR[i];
			if (figures > 0) {
				renderSilhouettes(pose, buffers, kind, i, figures);
			}
			pose.popPose();
			cursorX += kind.length;
		}
	}

	/** Рисует чёрные силуэты пассажиров прямо в 6 светящихся окнах вагона (всего ровно 42). */
	private static void renderSilhouettes(PoseStack pose, MultiBufferSource buffers, CarKind kind, int carIdx, int count) {
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
		// распределяем 10 или 11 фигур по 6 окнам (по 1-2 в окне, никогда не на простенке)
		for (int k = 0; k < count; k++) {
			int win = Math.min(WINDOW_Z.length - 1, k * WINDOW_Z.length / count);
			int slot = k - (win * count + WINDOW_Z.length - 1) / WINDOW_Z.length;
			float offset = (k == count - 1) ? 0f : (slot % 2 == 0 ? 0.24f : -0.24f);
			float z = WINDOW_Z[win] + offset;
			boolean lastSalute = (carIdx == CONSIST.length - 1) && (k == count - 1);
			float tall = lastSalute ? 0.86f : 0.62f + ((k * 7 + carIdx * 3) % 4) * 0.05f;
			float yBase = 2.84f;
			// фигура видна с обоих бортов вагона чуть снаружи стекла (x = ±1.44)
			for (int side : new int[]{-1, 1}) {
				float x = side * 1.44f;
				quadX(pose, vc, x, yBase, z - 0.20f, yBase + tall * 0.60f, z + 0.20f, side);
				quadX(pose, vc, x, yBase + tall * 0.60f, z - 0.12f, yBase + tall * 0.92f, z + 0.12f, side);
				if (lastSalute) {
					// фуражка и рука у виска (42-й силуэт в последнем окне отдаёт честь)
					quadX(pose, vc, x, yBase + tall * 0.90f, z - 0.17f, yBase + tall * 1.02f, z + 0.17f, side);
					quadX(pose, vc, x, yBase + tall * 0.50f, z + 0.12f, yBase + tall * 0.88f, z + 0.28f, side);
				}
			}
		}
	}

	private static void quadX(PoseStack pose, VertexConsumer vc, float x, float y0, float z0, float y1, float z1, int side) {
		int col = 0xff0a0b0e;
		float nx = side;
		if (side > 0) {
			vc.addVertex(pose.last(), x, y0, z0).setColor(col).setUv(0, 0).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y0, z1).setColor(col).setUv(1, 0).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y1, z1).setColor(col).setUv(1, 1).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y1, z0).setColor(col).setUv(0, 1).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
		} else {
			vc.addVertex(pose.last(), x, y0, z1).setColor(col).setUv(0, 0).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y0, z0).setColor(col).setUv(1, 0).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y1, z0).setColor(col).setUv(1, 1).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
			vc.addVertex(pose.last(), x, y1, z1).setColor(col).setUv(0, 1).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), nx, 0, 0);
		}
	}
}
