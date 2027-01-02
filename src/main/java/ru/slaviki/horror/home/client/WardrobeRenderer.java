package ru.slaviki.horror.home.client;

import java.util.EnumMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.WardrobeEntity;
import ru.slaviki.horror.home.WardrobeSpace;
import ru.slaviki.horror.home.Wood;

/**
 * Две глухие филёнчатые створки: щит 13.97x29.96x1.75 пикселя, спереди накладная рама и латунные ручки.
 * Изнутри прикрытого шкафа они полупрозрачные - только для своего игрока. Лист 64x64, рисует blender/home_art.py.
 */
public class WardrobeRenderer implements BlockEntityRenderer<WardrobeEntity> {
	private static final Map<Wood, ResourceLocation> TEXTURES = new EnumMap<>(Wood.class);
	private static final float WIDTH = (float) (WardrobeSpace.LEAF * 16);
	/** Над полом и под верхней доской с отступом, чтобы грани не спорили */
	private static final float BOTTOM = (float) WardrobeSpace.FLOOR + .02f;
	private static final float TOP = (float) WardrobeSpace.CEILING - .02f;
	/** Толщина щита от оси петли: наружу и внутрь */
	private static final float OUT = -.75f;
	private static final float IN = 1;
	/** Насколько рама выступает из щита */
	private static final float RAISED = -1.25f;

	static {
		for (Wood wood : Wood.values()) {
			TEXTURES.put(wood, ResourceLocation.fromNamespaceAndPath(HomeInit.ID, "textures/entity/wardrobe/" + wood.id() + ".png"));
		}
	}

	public WardrobeRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(WardrobeEntity wardrobe, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		Wood wood = HomeInit.woodOf(wardrobe.getBlockState().getBlock());
		if (wood == null || wardrobe.getLevel() == null) {
			return;
		}
		Direction facing = wardrobe.facing();
		float clear = wardrobe.clear(partial);
		ResourceLocation texture = TEXTURES.get(wood);
		VertexConsumer out = buffers.getBuffer(clear > 0 ? RenderType.entityTranslucentCull(texture) : RenderType.entityCutout(texture));
		// свет берём снаружи перед дверцами
		int lit = LevelRenderer.getLightColor(wardrobe.getLevel(), wardrobe.getBlockPos().relative(facing).above());
		int alpha = Math.round(255 * (1 - clear * .65f));

		pose.pushPose();
		pose.translate(.5f, 0, .5f);
		pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot() - 180));
		pose.translate(-.5f, 0, -.5f);
		for (int side = 0; side < 2; side++) {
			float angle = wardrobe.open(side, partial) * WardrobeSpace.WIDE;
			pose.pushPose();
			pose.translate(side == 0 ? WardrobeSpace.HINGE : 2 - WardrobeSpace.HINGE, 0, WardrobeSpace.PLANE);
			pose.mulPose(Axis.YP.rotationDegrees(side == 0 ? angle : -angle));
			float x0 = side == 0 ? 0 : -WIDTH;
			if (clear > 0) {
				// сквозь дверцу - только одна грань, внутренняя: слои не накладываются
				float gap = clear * 1.6f;
				face(pose.last(), out, Direction.SOUTH, x0 + (side == 1 ? gap : 0), BOTTOM, OUT,
						x0 + WIDTH - (side == 0 ? gap : 0), TOP, IN, 28, 0, 56, 60, alpha, lit);
			} else {
				leaf(pose.last(), out, x0, side == 0 ? WIDTH - 2.5f : 1.5f, lit);
			}
			pose.popPose();
		}
		if (clear == 0 && (wardrobe.open(0, partial) > .01f || wardrobe.open(1, partial) > .01f)) {
			for (Direction side : Direction.values()) {
				face(pose.last(), out, side, 2, 26, 2, 30, 27, 15, 0, 20, 28, 23, 255, lit);
				face(pose.last(), out, side, 2, 23, 9, 30, 24, 10, 60, 0, 64, 4, 255, lit);
			}
			for (int i = 0; i < 4; i++) {
				var stack = wardrobe.hanging(i);
				if (stack.isEmpty()) continue;
				pose.pushPose();
				pose.translate((5.5 + i * 7) / 16, 19.5 / 16, .58);
				pose.mulPose(Axis.YP.rotationDegrees(180));
				pose.scale(.45f, .5f, .45f);
				Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, lit,
						OverlayTexture.NO_OVERLAY, pose, buffers, wardrobe.getLevel(), i);
				pose.popPose();
			}
		}
		pose.popPose();
	}

	/** x0 - левый край щита от петли, handle - где ручка от левого края; всё в пикселях модели */
	private static void leaf(PoseStack.Pose pose, VertexConsumer out, float x0, float handle, int light) {
		float x1 = x0 + WIDTH;
		face(pose, out, Direction.NORTH, x0, BOTTOM, OUT, x1, TOP, IN, 0, 0, 28, 60, 255, light);
		face(pose, out, Direction.SOUTH, x0, BOTTOM, OUT, x1, TOP, IN, 28, 0, 56, 60, 255, light);
		face(pose, out, Direction.WEST, x0, BOTTOM, OUT, x1, TOP, IN, 56, 0, 60, 60, 255, light);
		face(pose, out, Direction.EAST, x0, BOTTOM, OUT, x1, TOP, IN, 56, 0, 60, 60, 255, light);
		face(pose, out, Direction.UP, x0, BOTTOM, OUT, x1, TOP, IN, 56, 0, 60, 4, 255, light);
		face(pose, out, Direction.DOWN, x0, BOTTOM, OUT, x1, TOP, IN, 56, 0, 60, 4, 255, light);
		// накладная рама: стойки и три поперечины между ними, без задней грани
		float height = TOP - BOTTOM;
		float[][] frame = {{0, 0, 2, height}, {WIDTH - 2, 0, WIDTH, height}, {2, 0, WIDTH - 2, 2.5f}, {2, 13, WIDTH - 2, 15.5f},
				{2, height - 2.5f, WIDTH - 2, height}};
		for (float[] f : frame) {
			for (Direction side : Direction.values()) {
				if (side != Direction.SOUTH) {
					face(pose, out, side, x0 + f[0], BOTTOM + f[1], RAISED, x0 + f[2], BOTTOM + f[3], OUT, f[0] * 2, (height - f[3]) * 2,
							f[2] * 2, (height - f[1]) * 2, 255, light);
				}
			}
		}
		for (Direction side : Direction.values()) {
			if (side != Direction.SOUTH) {
				face(pose, out, side, x0 + handle, 13, -2.2f, x0 + handle + 1, 18, RAISED, 60, 0, 64, 8, 255, light);
			}
		}
	}

	/** Грань куба, обход против часовой снаружи; uv в пикселях листа 64x64 */
	private static void face(PoseStack.Pose pose, VertexConsumer out, Direction face, float x0, float y0, float z0, float x1, float y1, float z1,
			float u0, float v0, float u1, float v1, int alpha, int light) {
		float[][] c = switch (face) {
			case NORTH -> new float[][]{{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}};
			case SOUTH -> new float[][]{{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}};
			case WEST -> new float[][]{{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}};
			case EAST -> new float[][]{{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}};
			case UP -> new float[][]{{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}};
			case DOWN -> new float[][]{{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}};
		};
		for (int i = 0; i < 4; i++) {
			out.addVertex(pose, c[i][0] / 16, c[i][1] / 16, c[i][2] / 16)
					.setColor(255, 255, 255, alpha)
					.setUv((i < 2 ? u0 : u1) / 64, (i == 0 || i == 3 ? v0 : v1) / 64)
					.setOverlay(OverlayTexture.NO_OVERLAY)
					.setLight(light)
					.setNormal(pose, face.getStepX(), face.getStepY(), face.getStepZ());
		}
	}
}
