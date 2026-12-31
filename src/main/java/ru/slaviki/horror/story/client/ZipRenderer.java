package ru.slaviki.horror.story.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.zip.Rope;
import ru.slaviki.horror.story.zip.ZipPost;
import ru.slaviki.horror.story.zip.ZipRoller;

/** Трос от опоры к опоре и ролик с сиденьем */
final class ZipRenderer {
	private static final ResourceLocation ROLLER = StoryInit.id("block/zip_roller");
	/** В модели ролика трос проходит на этой высоте */
	private static final double LINE = 30 / 16.0;

	private ZipRenderer() {
	}

	static void init() {
		ModelLoadingPlugin.register(plugin -> plugin.addModels(ROLLER));
		BlockEntityRenderers.register(StoryInit.ZIP_POST_ENTITY, Line::new);
		EntityRendererRegistry.register(StoryInit.ZIP_ROLLER, Roller::new);
	}

	/** Трос видно издалека: чем дальше кусок, тем толще лента, иначе он пропал бы раньше самих опор */
	private static final class Line implements BlockEntityRenderer<ZipPost> {
		private static final double THIN = .022, GROWS = .0011;

		Line(BlockEntityRendererProvider.Context context) {
		}

		@Override
		public int getViewDistance() {
			return 192;
		}

		/** Опора за краем экрана, а трос над головой */
		@Override
		public boolean shouldRenderOffScreen(ZipPost post) {
			return true;
		}

		@Override
		public void render(ZipPost post, float partial, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
			if (post.to() == null || post.getLevel() == null) {
				return;
			}
			BlockPos pos = post.getBlockPos();
			Rope rope = Rope.of(pos, post.to());
			Vec3 base = Vec3.atLowerCornerOf(pos), eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
			VertexConsumer out = buffers.getBuffer(RenderType.leash());
			Vec3 way = rope.end().subtract(rope.top());
			Vec3 aside = new Vec3(way.z, 0, -way.x).normalize();
			int pieces = Mth.clamp((int) (rope.length() / 2.5), 6, 40);
			// две ленты крест-накрест: трос видно и снизу, и сбоку
			for (int ribbon = 0; ribbon < 2; ribbon++) {
				for (int i = 0; i <= pieces; i++) {
					Vec3 at = rope.at(i / (double) pieces);
					Vec3 thick = (ribbon == 0 ? aside : new Vec3(0, 1, 0)).scale(THIN + at.distanceTo(eye) * GROWS);
					int glow = LevelRenderer.getLightColor(post.getLevel(), BlockPos.containing(at));
					float shade = i % 2 == 0 ? .3f : .24f;
					Vec3 here = at.subtract(base);
					// лента одна на весь слой: первая и последняя точки повторяются, чтобы не тянулась к соседней
					for (int twice = i == 0 ? 2 : 1; twice > 0; twice--) {
						vertex(out, poses, here.subtract(thick), shade, glow);
					}
					for (int twice = i == pieces ? 2 : 1; twice > 0; twice--) {
						vertex(out, poses, here.add(thick), shade, glow);
					}
				}
			}
		}

		private static void vertex(VertexConsumer out, PoseStack poses, Vec3 at, float shade, int light) {
			out.addVertex(poses.last().pose(), (float) at.x, (float) at.y, (float) at.z).setColor(shade, shade, shade * 1.04f, 1).setLight(light);
		}
	}

	private static final class Roller extends EntityRenderer<ZipRoller> {
		Roller(EntityRendererProvider.Context context) {
			super(context);
		}

		@Override
		public ResourceLocation getTextureLocation(ZipRoller roller) {
			return net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS;
		}

		@Override
		public void render(ZipRoller roller, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
			var mc = Minecraft.getInstance();
			var model = mc.getModelManager().getModel(ROLLER);
			// на ходу сиденье чуть качает из стороны в сторону вокруг троса
			float sway = Mth.sin((roller.tickCount + partial) * .23f) * 2.2f;
			pose.pushPose();
			pose.translate(0, Rope.HANG, 0);
			pose.mulPose(Axis.YP.rotationDegrees(180 - roller.getYRot()));
			pose.mulPose(Axis.ZP.rotationDegrees(sway));
			pose.translate(-.5, -LINE, -.5);
			mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(Sheets.cutoutBlockSheet()), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
			super.render(roller, yaw, partial, pose, buffers, light);
		}
	}
}
