package ru.slaviki.horror.rail.client;

import java.util.EnumMap;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.rail.CarAnchorEntity;
import ru.slaviki.horror.rail.CarKind;
import ru.slaviki.horror.rail.RailInit;

/** Отрисовка целого вагона от одного блока-якоря: дальность 128, анимация дверей, рычагов, фары и качки на рессорах. */
public final class CarRenderer implements BlockEntityRenderer<CarAnchorEntity> {
	private static final int VIEW_DISTANCE = 128;
	private static final int UV = OverlayTexture.NO_OVERLAY;
	private final Map<CarKind, RailModel> models = new EnumMap<>(CarKind.class);
	private final Map<CarKind, ResourceLocation> textures = new EnumMap<>(CarKind.class);

	public CarRenderer(BlockEntityRendererProvider.Context ctx) {
		for (CarKind kind : CarKind.values()) {
			models.put(kind, new RailModel(ctx.bakeLayer(RailModel.layerId(kind)), kind));
			textures.put(kind, RailInit.id("textures/rail/" + kind.id + ".png"));
		}
	}

	@Override
	public boolean shouldRenderOffScreen(CarAnchorEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return VIEW_DISTANCE;
	}

	@Override
	public boolean shouldRender(CarAnchorEntity be, Vec3 cameraPos) {
		return be.renderBounds().distanceToSqr(cameraPos) <= (double) VIEW_DISTANCE * VIEW_DISTANCE;
	}

	@Override
	public void render(CarAnchorEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int packedLight, int overlay) {
		CarKind kind = be.kind();
		RailModel model = models.get(kind);
		ResourceLocation tex = textures.get(kind);
		if (model == null) {
			return;
		}
		int light = sampleLight(be, packedLight);
		model.resetPose();
		applyAnimations(be, kind, model, partial);

		Direction dir = be.facing();
		pose.pushPose();
		// якорь на (0, 4, 0) от центрального рельса; geo (0, 0, 0) — центр вагона на уровне рельсов
		pose.translate(0.5 - 0.5 * dir.getStepX(), -4.0, 0.5 - 0.5 * dir.getStepZ());
		pose.mulPose(Axis.YP.rotationDegrees(-dir.toYRot()));

		float roll = be.roll(partial);
		float pitch = be.pitch(partial);
		if (roll != 0f || pitch != 0f) {
			pose.translate(0, 0.8, 0);
			pose.mulPose(Axis.ZP.rotation(roll));
			pose.mulPose(Axis.XP.rotation(pitch));
			pose.translate(0, -0.8, 0);
		}

		ModelPart lights = model.part("lights");
		boolean lit = kind == CarKind.LOCO && be.headlight();
		if (lights != null && lit) {
			lights.visible = false;
		}
		model.render(pose, buffers.getBuffer(RenderType.entityTranslucent(tex)), light, UV);

		if (lights != null && lit) {
			lights.visible = true;
			lights.render(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(tex)), LightTexture.FULL_BRIGHT, UV);
			renderHeadlightHalo(pose, buffers, 0f, 61.5f / 16f, 89.2f / 16f, 0.68f, 0xffffeeaa);
		}
		pose.popPose();
	}

	private static int sampleLight(CarAnchorEntity be, int fallback) {
		Level level = be.getLevel();
		if (level == null) {
			return fallback;
		}
		BlockPos base = be.railPos();
		int mid = LevelRenderer.getLightColor(level, base.above(2));
		int roof = LevelRenderer.getLightColor(level, base.above(5));
		int blockLight = Math.max(LightTexture.block(mid), LightTexture.block(roof));
		int skyLight = Math.max(LightTexture.sky(mid), LightTexture.sky(roof));
		return LightTexture.pack(blockLight, skyLight);
	}

	private static void applyAnimations(CarAnchorEntity be, CarKind kind, RailModel model, float partial) {
		for (CarKind.DoorSpec spec : kind.doors()) {
			ModelPart part = model.part(spec.part());
			if (part == null) {
				continue;
			}
			float t = be.doorProgress(spec.index(), partial);
			float ease = t * t * (3f - 2f * t);
			if (spec.sliding()) {
				part.x = part.getInitialPose().x + spec.slideX() * ease;
				part.z = part.getInitialPose().z + spec.slideZ() * ease;
			} else if (spec.hatch()) {
				part.xRot = (float) Math.toRadians(spec.swingDeg() * ease);
			} else {
				part.yRot = (float) Math.toRadians(spec.swingDeg() * ease);
			}
		}
		if (kind == CarKind.LOCO) {
			ModelPart throttle = model.part("lever_throttle");
			if (throttle != null) {
				throttle.xRot = (be.throttleAnim(partial) - 0.5f) * 0.9f;
			}
			ModelPart brake = model.part("lever_brake");
			if (brake != null) {
				brake.xRot = (be.brakeAnim(partial) - 0.5f) * 0.85f;
			}
			ModelPart horn = model.part("lever_horn");
			if (horn != null) {
				horn.xRot = be.hornAnim(partial) * 0.65f;
			}
		}
	}

	static void renderHeadlightHalo(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float radius, int color) {
		VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(RailInit.id("textures/rail/loco.png")));
		float r = radius;
		// мягкий светящийся квадрат прямо перед линзой прожектора
		out.addVertex(pose.last(), x - r, y - r, z).setColor(color).setUv(0.01f, 0.01f).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
		out.addVertex(pose.last(), x + r, y - r, z).setColor(color).setUv(0.01f, 0.01f).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
		out.addVertex(pose.last(), x + r, y + r, z).setColor(color).setUv(0.01f, 0.01f).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
		out.addVertex(pose.last(), x - r, y + r, z).setColor(color).setUv(0.01f, 0.01f).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
	}
}
