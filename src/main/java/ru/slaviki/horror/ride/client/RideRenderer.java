package ru.slaviki.horror.ride.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.ride.RideInit;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.ride.Vehicles.Kind;

public final class RideRenderer extends EntityRenderer<Vehicle> {
	private static final ResourceLocation GLOW = RideInit.id("textures/entity/glow.png");
	private static final int UV = OverlayTexture.NO_OVERLAY;
	private final ResourceLocation texture, snow, dent;
	private final RideModel model;

	RideRenderer(EntityRendererProvider.Context ctx, ModelLayerLocation layer, Kind kind) {
		super(ctx);
		model = new RideModel(ctx.bakeLayer(layer), kind);
		texture = RideInit.id("textures/entity/" + kind.id + ".png");
		dent = RideInit.id("textures/entity/dent_" + kind.id + ".png");
		snow = RideInit.id("textures/entity/snow_" + kind.id + ".png");
		shadowRadius = kind.cab() ? 1.45f : .8f;
	}

	@Override
	public ResourceLocation getTextureLocation(Vehicle v) { return texture; }

	/** Где фара: высота и вынос вперёд в блоках */
	private static float lampY(Kind k) {
		return k.cab() ? 23 / 16f : k == Kind.TAIGA ? 13.4f / 16 : 14.5f / 16;
	}

	private static float lampZ(Kind k) {
		return k.cab() ? 30.4f / 16 : k == Kind.TAIGA ? 18.2f / 16 : 18.8f / 16;
	}

	public static Vec3 lens(Vehicle v, float partial) {
		Vec3 f = Vec3.directionFromRotation((float)Math.toDegrees(v.pitch), v.getViewYRot(partial));
		return v.getPosition(partial).add(f.scale(lampZ(v.kind))).add(0, lampY(v.kind) + v.lift, 0);
	}

	@Override
	public void render(Vehicle v, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
		float age = v.tickCount + partial;
		model.partial(partial);
		model.setupAnim(v, 0, 0, age, 0, 0);
		var tow = v.towId() < 0 ? null : v.level().getEntity(v.towId());
		if (tow != null) {
			Vec3 end = tow.getPosition(partial).subtract(v.getPosition(partial)).add(0, .6, 0);
			if (tow instanceof Vehicle car) end = end.subtract(car.forward().scale(1.15));
			PumpRenderer.rope(pose, buffers, v.forward().scale(1.28).add(0, .29, 0), end, .025, light);
		}
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(-yaw));
		pose.translate(0, Mth.lerp(partial, v.oLift, v.lift) + v.shake * Mth.sin(age * 4) * .12, 0);
		if (v.flipped()) {
			pose.translate(.57, .63, 0);
			pose.mulPose(Axis.ZP.rotationDegrees(90));
		}
		pose.mulPose(Axis.XP.rotation(Mth.lerp(partial, v.oPitch, v.pitch)));
		pose.mulPose(Axis.ZP.rotation(Mth.lerp(partial, v.oRoll, v.roll) + v.shake * Mth.sin(age * 3) * .08f));
		if (v.kind != Kind.SLED) model.root.getChild("lights").visible = !v.lights() && !v.missing(3);
		if (v.kind == Kind.PLOW) model.root.getChild("beacon").visible = !v.engine();
		model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(texture)), light, UV);
		if (v.dented() && v.kind != Kind.SLED) {
			pose.pushPose();
			pose.scale(1.003f, 1.003f, 1.003f);
			model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(dent)), light, UV);
			pose.popPose();
		}
		if (v.snowy()) {
			model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCullZOffset(snow, false)), light, UV);
		}
		if (v.kind == Kind.PLOW && v.engine()) {
			bright("beacon", pose, buffers);
			glow(pose, buffers, 0, 47 / 16f, 11.5f / 16 + .16f, .5f, 0xffff9b37);
		}
		if (v.lights() && v.kind != Kind.SLED) {
			bright("lights", pose, buffers);
			boolean cab = v.kind.cab();
			if (cab) {
				for (int sign = -1; sign <= 1; sign += 2) glow(pose, buffers, sign * 11.5f / 16, lampY(v.kind), lampZ(v.kind), .7f, 0xffffedb9);
			} else glow(pose, buffers, 0, lampY(v.kind), lampZ(v.kind), .75f, 0xffffedb9);
		}
		pose.popPose();
		super.render(v, yaw, partial, pose, buffers, light);
	}

	private void bright(String name, PoseStack pose, MultiBufferSource buffers) {
		var part = model.root.getChild(name);
		part.visible = true;
		part.render(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(texture)), LightTexture.FULL_BRIGHT, UV);
	}

	private static void glow(PoseStack pose, MultiBufferSource buffers, float x, float y, float z, float radius, int color) {
		VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucentEmissive(GLOW));
		for (int i = 0; i < 4; i++) {
			int u = i == 0 || i == 3 ? 0 : 1, v = i < 2 ? 0 : 1;
			out.addVertex(pose.last(), x + (u * 2 - 1) * radius, y + (v * 2 - 1) * radius, z)
					.setColor(color).setUv(u, v).setOverlay(UV).setLight(LightTexture.FULL_BRIGHT).setNormal(pose.last(), 0, 0, 1);
		}
	}
}
