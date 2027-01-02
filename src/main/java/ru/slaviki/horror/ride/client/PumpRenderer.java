package ru.slaviki.horror.ride.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.ride.Pumps;

final class PumpRenderer implements BlockEntityRenderer<Pumps.Meter> {
	private final Font font;

	PumpRenderer(BlockEntityRendererProvider.Context ctx) {
		font = ctx.getFont();
	}

	@Override public boolean shouldRenderOffScreen(Pumps.Meter meter) { return true; }

	@Override
	public void render(Pumps.Meter meter, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		String reading = meter.reading();
		for (int side = 0; side < 4; side++) {
			pose.pushPose();
			pose.translate(.5, .74, .5);
			pose.mulPose(Axis.YP.rotationDegrees(side * 90));
			pose.translate(0, 0, .445);
			pose.scale(-.014f, -.014f, .014f);
			font.drawInBatch(reading, -font.width(reading) / 2f, -4, 0xffefce83, false, pose.last().pose(),
					buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
			pose.popPose();
		}
		var level = meter.getLevel();
		if (level == null) return;
		var here = GlobalPos.of(level.dimension(), meter.getBlockPos());
		Vec3 start = new Vec3(.95, .43, .52), end = new Vec3(1.02, .88, .5);
		for (var p : level.players()) {
			if (!here.equals(p.getAttached(Pumps.NOZZLE))) continue;
			end = p.getRopeHoldPosition(partial).subtract(Vec3.atLowerCornerOf(here.pos()));
			Vec3 tip = end.add(p.getViewVector(partial).scale(.27));
			rope(pose, buffers, end, tip, .055, light);
			rope(pose, buffers, tip, tip.add(0, -.16, 0), .026, LightTexture.FULL_BRIGHT);
			rope(pose, buffers, start, end, .032, light);
			return;
		}
		Vec3 loop = new Vec3(1.22, .13, .56);
		rope(pose, buffers, start, loop, .032, light);
		rope(pose, buffers, loop, end, .032, light);
	}

	static void rope(PoseStack pose, MultiBufferSource buffers, Vec3 start, Vec3 end, double radius, int light) {
		var out = buffers.getBuffer(RenderType.leash());
		Vec3 d = end.subtract(start);
		Vec3 across = d.horizontalDistanceSqr() < .0001 ? new Vec3(1, 0, 0) : new Vec3(d.z, 0, -d.x).normalize();
		for (int ribbon = 0; ribbon < 2; ribbon++) {
			Vec3 edge = (ribbon == 0 ? across : d.cross(across).normalize()).scale(radius);
			for (int i = 0; i <= 16; i++) {
				double t = i / 16.;
				Vec3 point = start.lerp(end, t).add(0, -Math.min(1.8, d.horizontalDistance()) * t * (1 - t), 0);
				for (int j = i == 0 ? -1 : 0; j <= (i == 16 ? 2 : 1); j++) {
					Vec3 a = j <= 0 ? point.subtract(edge) : point.add(edge);
					out.addVertex(pose.last(), (float)a.x, (float)a.y, (float)a.z)
							.setColor(j <= 0 ? 0xff25262a : 0xff585858).setLight(light);
				}
			}
		}
	}
}
