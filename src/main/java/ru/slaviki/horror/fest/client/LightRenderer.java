package ru.slaviki.horror.fest.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.slaviki.horror.fest.LightHookBlock;
import ru.slaviki.horror.fest.LightHookEntity;

/** Провод с провисом и лампочки на нём. Режим мигания у всех одинаковый: считается от времени мира. */
final class LightRenderer implements BlockEntityRenderer<LightHookEntity> {
	private static final int[] COLORS = {0xFFFF5A4D, 0xFF5BE07A, 0xFF5B96FF, 0xFFFFD24A, 0xFFFFE3B0};
	private static final int WIRE = 0xFF26322A;

	LightRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public void render(LightHookEntity hook, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
		BlockPos other = hook.other();
		if (other == null || !hook.master() || hook.getLevel() == null) {
			return;
		}
		int color = COLORS[hook.getBlockState().getValue(LightHookBlock.COLOR)];
		Vector3f from = new Vector3f(.5f, .55f, .5f);
		Vector3f to = new Vector3f(other.getX() - hook.getBlockPos().getX() + .5f, other.getY() - hook.getBlockPos().getY() + .55f,
				other.getZ() - hook.getBlockPos().getZ() + .5f);
		float length = from.distance(to), sag = Math.min(2.2f, length * .11f);
		int parts = Math.max(3, Mth.ceil(length * 2.2f));
		float time = (hook.getLevel().getGameTime() % 24000) + partial;
		VertexConsumer out = Cubes.of(buffers, Cubes.WHITE);
		Vector3f last = from;
		for (int i = 1; i <= parts; i++) {
			float t = i / (float) parts;
			Vector3f at = new Vector3f(from).lerp(to, t);
			at.y -= sag * 4 * t * (1 - t);
			// провод: тонкий брусок от точки к точке
			Vector3f way = new Vector3f(at).sub(last);
			float len = way.length();
			pose.pushPose();
			pose.translate(last.x, last.y, last.z);
			pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 0, 1), way.normalize()));
			Cubes.box(out, pose, -.012f, -.012f, 0, .012f, .012f, len, WIRE, light);
			pose.popPose();
			if (i < parts) {
				float power = power(hook.mode(), i, time);
				int tint = shade(color, .25f + .75f * power);
				int glow = power > .3f ? LightTexture.FULL_BRIGHT : light;
				Cubes.box(out, pose, at.x - .045f, at.y - .14f, at.z - .045f, at.x + .045f, at.y - .03f, at.z + .045f, tint, glow);
				Cubes.box(out, pose, at.x - .025f, at.y - .03f, at.z - .025f, at.x + .025f, at.y + .01f, at.z + .025f, WIRE, light);
			}
			last = at;
		}
		// крючки на обоих концах
		for (Vector3f end : new Vector3f[]{from, to}) {
			Cubes.box(out, pose, end.x - .06f, end.y - .06f, end.z - .06f, end.x + .06f, end.y + .06f, end.z + .06f, WIRE, light);
		}
	}

	private static float power(int mode, int bulb, float time) {
		return switch (mode) {
			case 1 -> (bulb + (int) (time / 14)) % 2 == 0 ? 1 : .1f;
			case 2 -> .15f + .85f * (float) Math.pow(.5 + .5 * Math.sin(bulb * .7 - time * .22), 3);
			case 3 -> .35f + .65f * (.5f + .5f * Mth.sin(time * .07f));
			case 4 -> 0;
			default -> 1;
		};
	}

	private static int shade(int color, float k) {
		return 0xFF000000 | (int) ((color >> 16 & 255) * k) << 16 | (int) ((color >> 8 & 255) * k) << 8 | (int) ((color & 255) * k);
	}

	@Override
	public boolean shouldRenderOffScreen(LightHookEntity hook) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 96;
	}
}
