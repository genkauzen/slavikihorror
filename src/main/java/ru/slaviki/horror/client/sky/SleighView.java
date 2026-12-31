package ru.slaviki.horror.client.sky;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.atmos.Shelter;
import ru.slaviki.horror.night.Sleigh;

/** Тень упряжки, которая проходит через луну. Лес и крыши её закрывают, лиц не видно: чёрное на белом. */
public final class SleighView {
	private static final ResourceLocation SHADOW = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/environment/sleigh.png");
	/** Полразмаха пути и ширина упряжки, радианы: сани с седоком помещаются в диск луны целиком */
	private static final float SPAN = .92f, HALF = .135f;
	private static final double FAR = 300;
	/** С этого тика седок уже другой, а звон плывёт; через столько он обрывается */
	private static final int TURN = Sleigh.MOON + 22, CUT = TURN + 84;

	private static boolean flying, broken, back;
	private static int age;

	private SleighView() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Sleigh.Payload.TYPE, (payload, context) -> start(payload.broken(), payload.back()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> flying = false);
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (flying && !mc.isPaused() && (mc.level == null || mc.level.dimension() != Level.OVERWORLD || ++age > Sleigh.LASTS)) {
				flying = false;
			}
		});
	}

	/** Пока летит, облака расходятся: луна должна быть чистой */
	public static boolean flying() {
		return flying;
	}

	private static void start(boolean bad, boolean other) {
		flying = true;
		broken = bad;
		back = other;
		age = 0;
		Minecraft.getInstance().getSoundManager().play(new Bells());
	}

	/** Угол вдоль пути от луны: 0 - ровно на ней */
	private static float along(float time) {
		return Mth.lerp(time / Sleigh.LASTS, -SPAN, SPAN);
	}

	/** Угол над линией пути */
	private static float over(float time) {
		float s = along(time), sink = broken ? Math.max(0, time - CUT + 40) / 150 : 0;
		return -.13f * s * s + Mth.sin(time * .11f) * .0035f - sink * sink * .8f;
	}

	/** Направление на упряжку в этот миг */
	private static Vector3f way(Level level, float time, Vector3f right, Vector3f up) {
		float a = level.getTimeOfDay(1) * Mth.TWO_PI, s = along(time) * (back ? -1 : 1), h = over(time);
		Vector3f moon = new Vector3f(Mth.sin(a), -Mth.cos(a), 0), side = new Vector3f(0, 0, 1);
		Vector3f lift = new Vector3f(side).cross(moon);
		if (lift.y < 0) {
			lift.negate();
		}
		Vector3f way = new Vector3f(moon).mul(Mth.cos(s)).add(new Vector3f(side).mul(Mth.sin(s))).add(new Vector3f(lift).mul(h)).normalize();
		right.set(side).mul(Mth.cos(s)).sub(new Vector3f(moon).mul(Mth.sin(s))).mul(back ? -1 : 1);
		// нос идёт туда, куда летит
		right.add(new Vector3f(lift).mul((over(time + 2) - over(time - 2)) / (along(time + 2) - along(time - 2)))).normalize();
		up.set(way).cross(right).normalize();
		if (up.dot(lift) < 0) {
			up.negate();
		}
		return way;
	}

	public static void render(WorldRenderContext context) {
		if (!flying) {
			return;
		}
		float time = Math.min(Sleigh.LASTS, age + context.tickCounter().getGameTimeDeltaPartialTick(false));
		float alpha = .94f * Mth.clamp(Math.min(time, Sleigh.LASTS - time) / 50, 0, 1) * (1 - context.world().getRainLevel(1));
		Vector3f right = new Vector3f(), up = new Vector3f();
		Vector3f at = way(context.world(), time, right, up).mul((float) FAR);
		float wide = (float) FAR * HALF, high = wide * 40 / 192;
		int strip = broken && time >= TURN ? 2 : (int) (time / 4) & 1;
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (int i = 0; i < 4; i++) {
			float a = i == 0 || i == 3 ? -wide : wide, b = i < 2 ? -high : high;
			buffer.addVertex(at.x + right.x * a + up.x * b, at.y + right.y * a + up.y * b, at.z + right.z * a + up.z * b)
					.setUv(a > 0 ? 1 : 0, (strip + (b > 0 ? 0 : 1)) / 3f).setColor(.012f, .013f, .02f, alpha);
		}
		RenderSystem.getModelViewStack().pushMatrix().set(context.positionMatrix());
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, SHADOW);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		RenderSystem.disableBlend();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.getModelViewStack().popMatrix();
		RenderSystem.applyModelViewMatrix();
	}

	/** Высота звона, когда он ломается: тянет вниз, дважды выправляется и всё-таки падает */
	static float sag(int since) {
		float x = since / (float) (CUT - TURN);
		return x <= 0 ? 1 : x < .28f ? Mth.lerp(x / .28f, 1, .84f) : x < .36f ? Mth.lerp((x - .28f) / .08f, .84f, .99f) : x < .6f ? Mth.lerp((x - .36f) / .24f, .99f, .66f)
				: x < .67f ? Mth.lerp((x - .6f) / .07f, .66f, .76f) : Mth.lerp((x - .67f) / .33f, .76f, .5f);
	}

	/** Бубенцы летят вместе с упряжкой. Подъём и спад громкости уже в самой записи. */
	private static final class Bells extends AbstractTickableSoundInstance {
		Bells() {
			super(Sleigh.BELLS, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
			attenuation = Attenuation.NONE;
			tick();
		}

		@Override
		public void tick() {
			Minecraft mc = Minecraft.getInstance();
			if (!flying || mc.level == null || broken && age >= CUT) {
				stop();      // посреди звона, без затухания
				return;
			}
			Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
			Vector3f way = way(mc.level, age, new Vector3f(), new Vector3f());
			x = eye.x + way.x * 20;
			y = eye.y + way.y * 20;
			z = eye.z + way.z * 20;
			volume = Mth.lerp(Shelter.indoors(), 1, .45f);
			pitch = broken ? sag(age - TURN) : 1;
		}
	}
}
