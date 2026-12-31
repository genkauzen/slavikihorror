package ru.slaviki.horror.story.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.DeviceEntity;
import ru.slaviki.horror.story.FuseBoxBlock;
import ru.slaviki.horror.story.GeneratorBlock;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.TerminalBlock;

/** Светящиеся части приборов поверх модели полной яркостью: ночью у нас темно, обычный свет блока их не показал бы */
public class DeviceRenderer implements BlockEntityRenderer<DeviceEntity> {
	private static final ResourceLocation SCREEN = texture("screen_on");
	private static final ResourceLocation DIAL = texture("dial_on");
	private static final ResourceLocation TUBE = texture("tube_on");
	private static final ResourceLocation GAUGE = texture("gauge_on");
	private static final ResourceLocation NEEDLE = texture("needle_on");
	private static final ResourceLocation PILOT = texture("pilot_on");

	public DeviceRenderer(BlockEntityRendererProvider.Context context) {
	}

	private static ResourceLocation texture(String name) {
		return StoryInit.id("textures/block/" + name + ".png");
	}

	@Override
	public void render(DeviceEntity entity, float partialTick, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
		BlockState state = entity.getBlockState();
		if (!(state.getBlock() instanceof DeviceBlock) || !state.getValue(DeviceBlock.LIT)) {
			return;
		}
		poses.pushPose();
		if (state.getBlock() instanceof GeneratorBlock) {
			// мелкая дрожь работающей машины; сам блок при этом не рисуется
			float time = entity.getLevel().getGameTime() + partialTick;
			poses.translate(Mth.sin(time * 2.7f) * .004f, Math.abs(Mth.sin(time * 3.9f)) * .004f, Mth.cos(time * 3.1f) * .004f);
			var blocks = Minecraft.getInstance().getBlockRenderer();
			blocks.getModelRenderer().renderModel(poses.last(), buffers.getBuffer(ItemBlockRenderTypes.getRenderType(state, false)), state,
					blocks.getBlockModel(state), 1, 1, 1, light, overlay);
		}
		poses.translate(.5, 0, .5);
		poses.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(DeviceBlock.FACING).toYRot()));
		poses.translate(-.5, 0, -.5);
		poses.scale(1 / 16f, 1 / 16f, 1 / 16f);
		if (state.getBlock() instanceof TerminalBlock) {
			quad(poses, buffers, SCREEN, 0, 6.5f, 16, 22.5f, 5.85f, 16, 16);
		} else if (state.getBlock() instanceof RadioBlock) {
			if (state.getValue(RadioBlock.ON)) {
				quad(poses, buffers, DIAL, 3, 1.6f, 11, 3.8f, 4.05f, 16, 4.4f);
				quad(poses, buffers, TUBE, 2.5f, 11, 4.5f, 15, 10.95f, 4, 8);
				quad(poses, buffers, TUBE, 5.5f, 11, 7.5f, 15, 10.95f, 4, 8);
				int meter = state.getValue(RadioBlock.METER);
				float x = 4 + meter * 1.8f;
				quad(poses, buffers, NEEDLE, x, 1.7f, x + .5f, 3.7f, 4.02f, 2, 8);
				if (meter > 0) {
					quad(poses, buffers, PILOT, 12, 8.8f, 13.2f, 10, 4.02f, 4, 4);
				}
			}
		} else if (state.getBlock() instanceof FuseBoxBlock) {
			quad(poses, buffers, PILOT, 10.4f, 12.4f, 11.6f, 13.6f, 13.35f, 4, 4);
		} else if (state.getBlock() instanceof GeneratorBlock) {
			quad(poses, buffers, GAUGE, 6, 10, 10, 14, 3.85f, 6, 6);
			if (state.getValue(GeneratorBlock.LAMP)) {
				quad(poses, buffers, TUBE, 7.3f, 3.8f, 8.9f, 7, 2.35f, 4, 6);
			}
		}
		poses.popPose();
	}

	/** Прямоугольник на передней (северной) стороне в пикселях блока; u, v - сколько пикселей текстуры взять */
	private static void quad(PoseStack poses, MultiBufferSource buffers, ResourceLocation texture, float x1, float y1, float x2, float y2, float z, float u, float v) {
		VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
		PoseStack.Pose pose = poses.last();
		vertex(out, pose, x2, y2, z, 0, 0);
		vertex(out, pose, x2, y1, z, 0, v / 16);
		vertex(out, pose, x1, y1, z, u / 16, v / 16);
		vertex(out, pose, x1, y2, z, u / 16, 0);
	}

	private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v) {
		// нормаль вверх: самая светлая сторона, экран не темнеет от поворота
		out.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
	}
}
