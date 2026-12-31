package ru.slaviki.horror.story.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.client.HeldLight;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.trail.Trails;
import ru.slaviki.horror.story.trail.WaymarkBlock;

/** Отражатель отвечает только тому, у чьих глаз огонь: чем прямее взгляд, тем ярче. Своего света у столбика нет. */
final class WaymarkGlow implements BlockEntityRenderer<WaymarkBlock.Reflector> {
	private static final ResourceLocation SPOT = StoryInit.id("textures/environment/far_light.png");
	private static final double FAR = 46;

	WaymarkGlow(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public int getViewDistance() {
		return (int) FAR + 4;
	}

	/** Провод виден и тогда, когда сам столбик за краем экрана */
	@Override
	public boolean shouldRenderOffScreen(WaymarkBlock.Reflector entity) {
		return true;
	}

	/** Столбики, которые видит клиент: по ним же, что и сервер, решает, куда тянется провод */
	private static final java.util.Set<BlockPos> KNOWN = new java.util.HashSet<>();
	private static final java.util.Map<BlockPos, java.util.Optional<BlockPos>> LINKS = new java.util.HashMap<>();

	static void init() {
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof WaymarkBlock.Reflector) {
				KNOWN.add(entity.getBlockPos().immutable());
				LINKS.clear();
			}
		});
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof WaymarkBlock.Reflector) {
				KNOWN.remove(entity.getBlockPos());
				LINKS.clear();
			}
		});
	}

	private static final int PIECES = 14;
	private static final double TOP = 19.2 / 16;

	/** Полевой провод провисает от столбика к столбику; оборванный лежит концами на снегу */
	private static void wire(WaymarkBlock.Reflector entity, PoseStack poses, MultiBufferSource buffers) {
		BlockPos pos = entity.getBlockPos();
		BlockPos next = LINKS.computeIfAbsent(pos, at -> java.util.Optional.ofNullable(Trails.next(KNOWN, at, entity.getBlockState().getValue(PropBlock.FACING)))).orElse(null);
		if (next == null || entity.getLevel() == null) {
			return;
		}
		boolean cut = entity.getBlockState().getValue(WaymarkBlock.CUT);
		Vec3 way = Vec3.atLowerCornerOf(next.subtract(pos));
		VertexConsumer out = buffers.getBuffer(RenderType.leash());
		Vec3 aside = new Vec3(way.z, 0, -way.x).normalize().scale(.014);
		for (int half = 0; half < (cut ? 2 : 1); half++) {
			// две ленты крест-накрест: провод видно и сверху, и сбоку
			for (int ribbon = 0; ribbon < 2; ribbon++) {
				Vec3 thick = ribbon == 0 ? aside : new Vec3(0, .014, 0);
				for (int i = 0; i <= PIECES; i++) {
					double t = i / (double) PIECES;
					Vec3 at = cut ? hang(way, t, half) : way.scale(t).add(0, TOP - Math.sin(t * Math.PI) * .55, 0);
					at = at.add(.5, 0, .5);
					BlockPos cell = pos.offset((int) Math.floor(at.x), (int) Math.floor(at.y), (int) Math.floor(at.z));
					int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(entity.getLevel(), cell);
					float shade = i % 2 == 0 ? .1f : .07f;
					// лента одна на весь слой: первая и последняя точки повторяются, чтобы не тянулась к соседней
					for (int twice = i == 0 ? 2 : 1; twice > 0; twice--) {
						vertex(out, poses, at.subtract(thick), shade, light, i == 0 && twice == 2);
					}
					vertex(out, poses, at.add(thick), shade, light, false);
					if (i == PIECES) {
						vertex(out, poses, at.add(thick), shade, light, true);
					}
				}
			}
		}
	}

	private static void vertex(VertexConsumer out, PoseStack poses, Vec3 at, float shade, int light, boolean end) {
		out.addVertex(poses.last().pose(), (float) at.x, (float) at.y, (float) at.z).setColor(shade, shade, shade * .9f, 1).setLight(light);
	}

	/** Конец у этого столбика (0) или у соседнего (1): падает за полтора блока и лежит на земле */
	private static Vec3 hang(Vec3 way, double t, int half) {
		Vec3 dir = way.multiply(1, 0, 1).normalize();
		double far = t * 3, down = Math.max(.04, TOP - far * far * .62);
		return half == 0 ? dir.scale(far).add(0, down, 0) : way.subtract(dir.scale(far)).add(0, down, 0);
	}

	/** Сколько света дошло от рук до столбика и вернулось в глаз */
	private static float answer(Vec3 eye, Vec3 to, double far) {
		float best = 0;
		float[] lamps = HeldLight.lamps(eye);
		for (int i = 0; i < lamps.length; i += 4) {
			Vec3 lamp = new Vec3(lamps[i], lamps[i + 1], lamps[i + 2]);
			// отражатель возвращает свет туда, откуда он пришёл: чужой огонь виден, только если друг рядом
			double off = Math.max(0, lamp.length() - .8);
			double near = Mth.clamp(1 - off / 3.5, 0, 1);
			best = Math.max(best, (float) (near * Math.min(1, lamps[i + 3] / .5) * Mth.clamp((FAR - far) / 14, 0, 1)));
		}
		// фонарик достаёт дальше факела, но только туда, куда направлен
		return Math.max(best, ru.slaviki.horror.client.atmos.Beam.answer(eye.add(to)) * (float) Mth.clamp((FAR - far) / 14, 0, 1));
	}

	@Override
	public void render(WaymarkBlock.Reflector entity, float partial, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
		var state = entity.getBlockState();
		if (!(state.getBlock() instanceof WaymarkBlock)) {
			return;
		}
		wire(entity, poses, buffers);
		if (state.getValue(WaymarkBlock.DARK)) {
			return;
		}
		Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
		Vec3 plate = Vec3.atBottomCenterOf(entity.getBlockPos()).add(0, WaymarkBlock.PLATE, 0), to = plate.subtract(camera.getPosition());
		double far = to.length();
		Vec3 dir = to.scale(1 / Math.max(.01, far));
		Vector3f look = camera.getLookVector();
		double front = dir.x * state.getValue(PropBlock.FACING).getStepX() + dir.z * state.getValue(PropBlock.FACING).getStepZ();
		double gaze = dir.x * look.x + dir.y * look.y + dir.z * look.z;
		float bright = answer(camera.getPosition(), to, far) * (float) (Mth.clamp((Math.abs(front) - .2) / .35, 0, 1) * Mth.clamp((gaze - .45) / .4, .15, 1));
		if (bright < .02f) {
			return;
		}
		// вплотную видно сам щиток, а не пятно
		bright *= (float) Mth.clamp((far - 1.2) / 3, 0, 1);
		Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
		// пятно у своей стороны столбика, чуть ближе к глазу
		double side = front > 0 ? -.16 : .16;
		poses.pushPose();
		poses.translate(.5 + state.getValue(PropBlock.FACING).getStepX() * side, WaymarkBlock.PLATE, .5 + state.getValue(PropBlock.FACING).getStepZ() * side);
		VertexConsumer out = buffers.getBuffer(RenderType.eyes(SPOT));
		boolean warm = front < 0;
		spot(poses.last(), out, left, up, .1f + (float) far * .0055f, warm ? 1 : .95f, warm ? .42f : .93f, warm ? .16f : .86f, bright);
		spot(poses.last(), out, left, up, .26f + (float) far * .016f, warm ? 1 : .8f, warm ? .3f : .85f, warm ? .1f : .9f, bright * .22f);
		poses.popPose();
	}

	private static void spot(PoseStack.Pose pose, VertexConsumer out, Vector3f left, Vector3f up, float size, float red, float green, float blue, float bright) {
		for (int i = 0; i < 4; i++) {
			float a = i == 0 || i == 3 ? -size : size, b = i < 2 ? -size : size;
			out.addVertex(pose, left.x * a + up.x * b, left.y * a + up.y * b, left.z * a + up.z * b).setColor(red * bright, green * bright, blue * bright, 1)
					.setUv(a > 0 ? 1 : 0, b > 0 ? 1 : 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 1, 0);
		}
	}
}
