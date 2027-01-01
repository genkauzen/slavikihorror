package ru.slaviki.horror.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.gear.MonitorBlock;
import ru.slaviki.horror.gear.MonitorEntity;

/** Рисует экран настенного монитора (живую картинку из TextureTarget 512x288, помехи или выключенное стекло), диоды и подписи. */
final class MonitorRenderer implements BlockEntityRenderer<MonitorEntity> {
	// увеличенный внутренний экран 13.6x7.65 пикселей (точные 16:9) на передней грани корпуса (z = 12.8/16)
	private static final float X0 = 1.2f / 16.0f;
	private static final float X1 = 14.8f / 16.0f;
	private static final float Y0 = 4.175f / 16.0f;
	private static final float Y1 = 11.825f / 16.0f;
	private static final float Z_SCREEN = 12.78f / 16.0f;
	private static final float Z_OVERLAY = 12.74f / 16.0f;
	private static final float Z_TEXT = 12.70f / 16.0f;

	MonitorRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public int getViewDistance() {
		return 32;
	}

	@Override
	public void render(MonitorEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		BlockState state = entity.getBlockState();
		if (!(state.getBlock() instanceof MonitorBlock)) {
			return;
		}
		BlockPos pos = entity.getBlockPos();
		boolean on = state.getValue(MonitorBlock.ON);
		boolean sound = state.getValue(MonitorBlock.SOUND);
		boolean inCapture = MonitorCapture.active();
		if (on && !inCapture) {
			MonitorCapture.markVisible(pos);
		}

		Direction facing = state.getValue(MonitorBlock.FACING);
		float rotY = switch (facing) {
			case EAST -> -90.0f;
			case SOUTH -> 180.0f;
			case WEST -> 90.0f;
			default -> 0.0f;
		};

		Minecraft mc = Minecraft.getInstance();
		pose.pushPose();
		pose.translate(0.5, 0.5, 0.5);
		pose.mulPose(Axis.YP.rotationDegrees(rotY));
		pose.translate(-0.5, -0.5, -0.5);
		PoseStack.Pose entry = pose.last();

		TvArt.State tape = inCapture ? null : WallTapes.on(pos);
		if (tape != null) {
			tape(mc, entry, pose, buffers, tape);
		} else if (!on || inCapture) {
			VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.overlayTextureId(mc)));
			quad(vc, entry, X0, Y0, X1, Y1, Z_SCREEN, 0, 0, 1, 1, 14, 18, 22, 255, light);
			if (!inCapture) {
				String idle = entity.tabletId() == null ? "LINK" : "OFF";
				drawText(mc, pose, buffers, idle, 0.5f, (Y0 + Y1) * 0.5f, 0.0085f, entity.tabletId() == null ? 0xFFE2A548 : 0xFF607060, true);
			}
		} else {
			boolean live = MonitorCapture.hasLiveFrame(pos);
			if (live) {
				VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.feedTextureId()));
				// OpenGL FBO: v=0 низ, v=1 верх; зритель смотрит на +Z, поэтому слева +X (X1), справа -X (X0)
				quad(vc, entry, X0, Y0, X1, Y1, Z_SCREEN, 0, 0, 1, 1, 255, 255, 255, 255, LightTexture.FULL_BRIGHT);
			} else {
				VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.staticTextureId(mc)));
				boolean night = MonitorCapture.isNightFeed(pos);
				int r = night ? 175 : 210;
				int g = night ? 225 : 210;
				int b = night ? 180 : 215;
				quad(vc, entry, X0, Y0, X1, Y1, Z_SCREEN, 0, 0, 1, 1, r, g, b, 255, LightTexture.FULL_BRIGHT);
				drawText(mc, pose, buffers, "NO SIG", 0.5f, (Y0 + Y1) * 0.5f, 0.007f, 0xFFE2A548, true);
			}

			VertexConsumer ui = buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.overlayTextureId(mc)));
			long time = entity.getLevel() == null ? 0L : entity.getLevel().getGameTime();
			boolean blink = Math.floorMod(time + pos.hashCode() * 5L, 40L) < 20L;
			// REC точка в левом верхнем углу экрана (у зрителя слева — X1)
			float dot = 0.028f;
			float pad = 0.022f;
			if (live) {
				if (blink) {
					quad(ui, entry, X1 - pad - dot, Y1 - pad - dot, X1 - pad, Y1 - pad, Z_OVERLAY, 0, 0, 1, 1, 224, 46, 36, 255, LightTexture.FULL_BRIGHT);
				}
			} else {
				quad(ui, entry, X1 - pad - dot, Y1 - pad - dot, X1 - pad, Y1 - pad, Z_OVERLAY, 0, 0, 1, 1, 165, 112, 34, 255, LightTexture.FULL_BRIGHT);
			}
			// индикатор звука в правом верхнем углу (у зрителя справа — X0)
			if (sound) {
				quad(ui, entry, X0 + pad, Y1 - pad - dot, X0 + pad + dot, Y1 - pad, Z_OVERLAY, 0, 0, 1, 1, 78, 212, 102, 255, LightTexture.FULL_BRIGHT);
			} else {
				quad(ui, entry, X0 + pad, Y1 - pad - dot, X0 + pad + dot, Y1 - pad, Z_OVERLAY, 0, 0, 1, 1, 88, 52, 52, 255, LightTexture.FULL_BRIGHT);
			}
			// подпись камеры и режима внизу экрана
			String label = entity.camIndex() + 1 + " " + (entity.camSpot().isEmpty() ? "CAM"
					: entity.camSpot().startsWith("#") ? net.minecraft.client.resources.language.I18n.get("screen.slaviki_gear.spot." + entity.camSpot().substring(1)) : entity.camSpot());
			label = mc.font.plainSubstrByWidth(label, (int) ((X1 - X0 - .14f) / .0052f));
			drawText(mc, pose, buffers, label, X1 - pad, Y0 + pad + 0.045f, 0.0052f, 0xFFEAF5DC, false);
			boolean night = live ? MonitorCapture.isNightFeed(pos) : entity.isNightMode();
			String badge = night ? "NV" : "DAY";
			drawText(mc, pose, buffers, badge, X0 + pad + mc.font.width(badge) * 0.0052f, Y0 + pad + 0.045f, 0.0052f, night ? 0xFFA5E89B : 0xFFEAF5DC, false);
		}

		pose.popPose();
	}

	/** Кассета на стене: картинка, под ней кто снимал и когда, и ход плёнки */
	private static void tape(Minecraft mc, PoseStack.Pose entry, PoseStack pose, MultiBufferSource buffers, TvArt.State tape) {
		boolean picture = tape.video() != null && tape.shown() < tape.total();
		if (picture) {
			int v = tape.noise() > .6f && tape.frame() % 3 == 0 ? 150 : 255;
			// у загруженной картинки верх - это v = 0, у снимка камеры наоборот
			quad(buffers.getBuffer(RenderType.entityCutoutNoCull(tape.video())), entry, X0, Y0, X1, Y1, Z_SCREEN, 0, 1, 1, 0, v, v, v, 255, LightTexture.FULL_BRIGHT);
		} else {
			quad(buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.staticTextureId(mc))), entry, X0, Y0, X1, Y1, Z_SCREEN, 0, 0, 1, 1, 210, 210, 215, 255, LightTexture.FULL_BRIGHT);
		}
		float pad = .022f, part = tape.total() <= 0 ? 0 : Math.clamp(tape.shown() / (float) tape.total(), 0f, 1f);
		VertexConsumer ui = buffers.getBuffer(RenderType.entityCutoutNoCull(MonitorCapture.overlayTextureId(mc)));
		quad(ui, entry, X0, Y0, X1, Y0 + .008f, Z_OVERLAY, 0, 0, 1, 1, 30, 34, 30, 255, LightTexture.FULL_BRIGHT);
		if (part > 0) {
			quad(ui, entry, X1 - (X1 - X0) * part, Y0, X1, Y0 + .008f, Z_OVERLAY - .001f, 0, 0, 1, 1, tape.death() ? 224 : 127, tape.death() ? 82 : 217, tape.death() ? 58 : 130, 255, LightTexture.FULL_BRIGHT);
		}
		drawText(mc, pose, buffers, tape.playing() ? "PLAY" : "PAUSE", X1 - pad, Y1 - pad, 0.0052f, 0xFFEAF5DC, false);
		drawText(mc, pose, buffers, mc.font.plainSubstrByWidth(tape.label().who(), 110), X1 - pad, Y0 + pad + .045f, 0.0052f, tape.death() ? 0xFFFF9A88 : 0xFFEAF5DC, false);
		String when = ru.slaviki.horror.gear.Clock.text(tape.label().clock());
		drawText(mc, pose, buffers, when, X0 + pad + mc.font.width(when) * .0052f, Y0 + pad + .045f, 0.0052f, 0xFFEAF5DC, false);
	}

	private static void drawText(Minecraft mc, PoseStack pose, MultiBufferSource buffers, String text, float x, float y, float scale, int color, boolean centered) {
		pose.pushPose();
		pose.translate(x, y, Z_TEXT);
		// лицо смотрит в -Z, поэтому ось X инвертирована относительно камеры (+X слева, -X справа)
		pose.scale(-scale, -scale, scale);
		float tx = centered ? -mc.font.width(text) * 0.5f : 0f;
		float ty = centered ? -mc.font.lineHeight * 0.5f : 0f;
		mc.font.drawInBatch(text, tx, ty, color, false, pose.last().pose(), buffers, net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0x80000000, LightTexture.FULL_BRIGHT);
		pose.popPose();
	}

	/** Лицевой прямоугольник с нормалью (0, 0, -1). Для зрителя слева X1 (u=0), справа X0 (u=1). */
	private static void quad(VertexConsumer vc, PoseStack.Pose entry, float x0, float y0, float x1, float y1, float z,
			float u0, float v0, float u1, float v1, int r, int g, int b, int a, int light) {
		vc.addVertex(entry, x1, y0, z).setColor(r, g, b, a).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0, 0, -1);
		vc.addVertex(entry, x0, y0, z).setColor(r, g, b, a).setUv(u1, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0, 0, -1);
		vc.addVertex(entry, x0, y1, z).setColor(r, g, b, a).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0, 0, -1);
		vc.addVertex(entry, x1, y1, z).setColor(r, g, b, a).setUv(u0, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, 0, 0, -1);
	}
}
