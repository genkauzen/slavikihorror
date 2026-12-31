package ru.slaviki.horror.client.atmos;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import ru.slaviki.horror.night.Cold;
import ru.slaviki.horror.night.Haze;

/**
 * Зима вокруг камеры: сколько мути, ветра и снега, и сами хлопья. Хлопья живут на видеокарте: один вызов на все,
 * свет берут из карты света, поэтому у лампы они тёплые, под крышей и в чаще их нет.
 */
final class Snow {
	/** Сторона куба с хлопьями вокруг камеры; карта света должна быть шире */
	private static final int BOX = 32, MOST = 36000;
	/** Сдвиг хлопьев копится, чтобы смена ветра не дёргала их; повторяется через столько блоков */
	private static final double WRAP = BOX * 4;

	private static Haze.Air air = new Haze.Air(0, 0, 0, 0);
	/** 0 - не зима или тёплый биом, 1 - мороз */
	private static float cold;
	private static double ground = Double.NaN;
	private static double driftX, driftZ, fall;
	private static long last;
	private static ClientLevel level;

	private Snow() {
	}

	static void tick(ClientLevel world, Vec3 eye) {
		boolean fresh = world != level;
		level = world;
		float want = Cold.bitter(world, BlockPos.containing(eye)) ? 1 : 0;
		cold = fresh ? want : Mth.lerp(.02f, cold, want);
		if (!fresh && world.getGameTime() % 10 != 0) {
			return;
		}
		// дымка лежит на настоящей земле: на горе и в долине, а не на уровне моря
		double sum = 0;
		int count = 0;
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				int bx = Mth.floor(eye.x) + x * 14, bz = Mth.floor(eye.z) + z * 14;
				if (world.hasChunk(bx >> 4, bz >> 4)) {
					sum += floor(world, bx, bz);
					count++;
				}
			}
		}
		if (count > 0) {
			double now = sum / count;
			ground = fresh || Double.isNaN(ground) || Math.abs(ground - now) > 40 ? now : Mth.lerp(.12, ground, now);
		}
	}

	/** Земля под кроной. Высоту без листвы сервер клиенту не присылает, поэтому спускаемся сами. */
	static int floor(ClientLevel world, int x, int z) {
		int top = world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, top - 1, z);
		for (int i = 0; i < 40; i++, at.move(0, -1, 0)) {
			var state = world.getBlockState(at);
			if (!state.isAir() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS) && !state.canBeReplaced()) {
				return at.getY() + 1;
			}
		}
		return top;
	}

	/** Раз в кадр: какой сейчас воздух и куда унесло хлопья */
	static void frame(ClientLevel world, float partial) {
		air = Haze.now(world, partial);
		long now = System.nanoTime();
		double dt = net.minecraft.client.Minecraft.getInstance().isPaused() ? 0 : Math.min(.1, (now - last) / 1e9);
		last = now;
		double angle = 1.1 + Math.sin(world.getGameTime() / 900.) * .5, speed = air.wind() * gust(world, partial);
		driftX = Mth.positiveModulo(driftX + Math.cos(angle) * speed * dt, WRAP);
		driftZ = Mth.positiveModulo(driftZ + Math.sin(angle) * speed * dt, WRAP);
		fall = Mth.positiveModulo(fall + Mth.lerp(air.glitter(), 1.15, .25) * (1 + air.wind() * .12) * dt, WRAP);
		windX = (float) (Math.cos(angle) * speed);
		windZ = (float) (Math.sin(angle) * speed);
	}

	private static float windX, windZ;

	/** Ветер дышит: порыв раз в полминуты */
	private static double gust(ClientLevel world, float partial) {
		double t = (world.getGameTime() % 1_000_000 + partial) / 20;
		return .75 + .35 * Math.sin(t * .21) + .2 * Math.sin(t * .57 + 1);
	}

	/** Муть с поправкой на зиму: летом и в тёплом краю 0 */
	static float murk() {
		return air.murk() * cold;
	}

	static float cold() {
		return cold;
	}

	static float wind() {
		return air.wind() * cold;
	}

	static double ground(double other) {
		return Double.isNaN(ground) ? other : ground;
	}

	static void draw(Program program, Matrix4f view, Vec3 eye, LightVolume volume, double[] sky, float time, float strength, int height, float[] lamps) {
		float much = Math.max(air.flakes(), air.glitter() * .1f) * cold * strength;
		int count = (int) (MOST * much);
		if (count < 20 || !volume.ready) {
			return;
		}
		RenderSystem.enableBlend();
		GlStateManager._blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
		RenderSystem.enableDepthTest();
		RenderSystem.depthFunc(GL11.GL_LEQUAL);
		RenderSystem.depthMask(false);
		program.use();
		program.set("uLight", 1);
		Beam.send(program);
		program.set("uView", view);
		program.set("uCamera", eye.x - volume.x, eye.y - volume.y, eye.z - volume.z);
		program.set("uSize", LightVolume.WIDE, LightVolume.HIGH, LightVolume.WIDE);
		program.set("uAt", Mth.positiveModulo(eye.x, WRAP), Mth.positiveModulo(eye.y, WRAP), Mth.positiveModulo(eye.z, WRAP));
		program.set("uDrift", driftX, -fall, driftZ);
		program.set("uWind", windX, -1.1, windZ);
		program.set("uSky", sky[0], sky[1], sky[2]);
		program.set("uGlitter", air.glitter());
		program.set("uTime", time);
		program.set("uPixel", 2f / height);
		program.set("uLamps", lamps.length / 4);
		if (lamps.length > 0) {
			program.set("uLamp", lamps);
		}
		GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, count * 6);
		RenderSystem.disableDepthTest();
	}
}
