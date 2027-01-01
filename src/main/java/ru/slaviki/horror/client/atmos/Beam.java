package ru.slaviki.horror.client.atmos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.gear.SearchlightBlock;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.intruder.Intruder;

/** Лучи фонариков в этом кадре: свой, друзей и того, кто притворяется другом. Рисуют их beam.fsh, fog.fsh и flakes.vsh */
public final class Beam {
	private static final int MOST = 4;
	private static final double FAR = 90;
	/** Дальность фонарика в beams.glsl */
	private static final double FLASH = 32;
	/** Прожектор во столько раз ярче фонарика */
	private static final float LAMP = 2.2f;
	private static final ResourceLocation SPOT = ResourceLocation.fromNamespaceAndPath("slaviki_story", "textures/environment/far_light.png");
	/** Куда уже довёлся луч: он чуть отстаёт от головы */
	private static final Map<UUID, Vec3> AIM = new HashMap<>();
	private static final List<One> NOW = new ArrayList<>();
	private static final float[] AT = new float[MOST * 4], TO = new float[MOST * 4];
	private static long last;

	/** reach - во сколько раз луч длиннее фонарика */
	private record One(Vec3 at, Vec3 to, double far, float brightness, float reach) {
	}

	private Beam() {
	}

	static void clear() {
		NOW.clear();
	}

	static int count() {
		return Math.min(MOST, NOW.size());
	}

	static void send(Program program) {
		int count = count();
		program.set("uBeams", count);
		if (count > 0) {
			program.set("uBeamAt", AT);
			program.set("uBeamTo", TO);
		}
	}

	static void frame(ClientLevel level, Vec3 eye, float partial) {
		long now = System.nanoTime();
		double dt = Math.min(.1, (now - last) / 1e9);
		last = now;
		NOW.clear();
		Map<UUID, Vec3> kept = new HashMap<>();
		Player self = Minecraft.getInstance().player;
		boolean inside = Minecraft.getInstance().options.getCameraType().isFirstPerson() && Minecraft.getInstance().getCameraEntity() == self;
		for (var entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity who) || !(who instanceof Player || who instanceof Intruder body && body.mimic() != null) || who.isSpectator() || who.distanceToSqr(eye) > FAR * FAR) {
				continue;
			}
			boolean right = Flashlight.on(who.getMainHandItem());
			if (!right && !Flashlight.on(who.getOffhandItem())) {
				continue;
			}
			double side = right == (who.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT) ? 1 : -1;
			Vec3 look = who.getViewVector(partial), before = AIM.getOrDefault(who.getUUID(), look);
			Vec3 to = before.lerp(look, 1 - Math.exp(-dt * 15)).normalize();
			kept.put(who.getUUID(), to);
			// на ходу рука качает лампу
			double walk = who.walkAnimation.position(partial) * .33, sway = Math.min(1, who.walkAnimation.speed(partial)) * .012;
			Vec3 aside = new Vec3(-look.z, 0, look.x).normalize();
			Vec3 aim = to.add(aside.scale(Math.sin(walk) * sway)).add(0, Math.cos(walk * 2) * sway * .6, 0).normalize();
			boolean mine = who == self && inside;
			Vec3 at = (mine ? eye : who.getEyePosition(partial)).add(aside.scale(.3 * side)).add(0, mine ? -.24 : -.38, 0).add(look.scale(mine ? .15 : .45));
			float brightness = 1;
			if (who instanceof Player && Battery.part(right ? who.getMainHandItem() : who.getOffhandItem()) < .1f) {
				double phase = level.getGameTime() + partial + (who.getUUID().hashCode() & 0xffff);
				brightness = .7f + (float) (.17 * Math.sin(phase * .6) + .08 * Math.sin(phase * 1.7));
			}
			NOW.add(new One(at, aim, at.distanceToSqr(eye), brightness, 1));
		}
		TripodEntity.CLIENT_LIT.removeIf(cam -> cam.isRemoved() || cam.getLevel() != level || !cam.light());
		var camEntity = Minecraft.getInstance().getCameraEntity();
		for (TripodEntity cam : TripodEntity.CLIENT_LIT) {
			boolean viewingThis = camEntity != null && camEntity != self && cam.getBlockPos().closerToCenterThan(eye, 1.5);
			float camYaw = viewingThis ? camEntity.getViewYRot(partial) : cam.yaw(partial);
			float camPitch = viewingThis ? camEntity.getViewXRot(partial) : cam.pitch();
			Vec3 at = viewingThis ? eye : TripodEntity.lens(cam.getBlockPos(), camYaw, camPitch);
			double dist = at.distanceToSqr(eye);
			if (dist <= FAR * FAR) {
				NOW.add(new One(at, Vec3.directionFromRotation(camPitch, camYaw), dist, 1f, 1));
			}
		}
		for (BlockPos pos : Things.BEAMS.at(level)) {
			var state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof SearchlightBlock)) {
				continue;
			}
			Vec3 at = SearchlightBlock.lens(pos, state);
			double dist = at.distanceToSqr(eye);
			if (dist <= FAR * FAR) {
				Vec3 to = Vec3.directionFromRotation(SearchlightBlock.pitch(state), SearchlightBlock.yaw(state));
				NOW.add(new One(at, to, dist, LAMP, (float) (SearchlightBlock.RANGE / FLASH)));
			}
		}
		AIM.clear();
		AIM.putAll(kept);
		NOW.sort(Comparator.comparingDouble(One::far));
		float power = ru.slaviki.horror.client.Flickers.power();
		for (int i = 0; i < count(); i++) {
			One one = NOW.get(i);
			AT[i * 4] = (float) (one.at.x - eye.x);
			AT[i * 4 + 1] = (float) (one.at.y - eye.y);
			AT[i * 4 + 2] = (float) (one.at.z - eye.z);
			AT[i * 4 + 3] = power * one.brightness;
			TO[i * 4] = (float) one.to.x;
			TO[i * 4 + 1] = (float) one.to.y;
			TO[i * 4 + 2] = (float) one.to.z;
			TO[i * 4 + 3] = one.reach;
		}
	}

	/** Светит ли на точку фонарик, который держат у самых глаз: отражатель и глаза зверя возвращают свет туда, откуда он пришёл */
	public static float answer(Vec3 point) {
		float best = 0;
		for (One one : NOW) {
			Vec3 d = point.subtract(one.at);
			if (one.far < 3 * 3) {
				best = Math.max(best, (float) Mth.clamp((d.normalize().dot(one.to) - .94) / .033, 0, 1));
			}
		}
		return best;
	}

	/** Кого сейчас видно без помех, по одному лучу в тик на зверя */
	private static final Map<Integer, long[]> SEEN = new HashMap<>();

	private static boolean seen(ClientLevel level, LivingEntity who, Vec3 eye) {
		long now = level.getGameTime();
		long[] known = SEEN.get(who.getId());
		if (known == null || now - known[0] > 3 || now < known[0]) {
			boolean clear = level.clip(new ClipContext(eye, who.getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS;
			SEEN.put(who.getId(), known = new long[]{now, clear ? 1 : 0});
		}
		return known[1] == 1;
	}

	/** Глаза зверей в луче: две точки издалека, самого зверя ещё не видно */
	static void eyes(WorldRenderContext context) {
		if (NOW.isEmpty() || NOW.get(0).far > 9) {
			SEEN.clear();
			return;
		}
		ClientLevel level = context.world();
		Vec3 eye = context.camera().getPosition();
		float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
		Vector3f left = context.camera().getLeftVector(), up = context.camera().getUpVector();
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		for (var entity : level.entitiesForRendering()) {
			if (!(entity instanceof Animal beast) || beast.isInvisible() || beast.isSleeping()) {
				continue;
			}
			Vec3 from = beast.getEyePosition(partial);
			double far = from.distanceTo(eye);
			float bright = far < 6 || far > 44 ? 0 : answer(from) * (float) (Mth.clamp((far - 6) / 4, 0, 1) * Mth.clamp((44 - far) / 14, 0, 1));
			if (bright < .02f) {
				continue;
			}
			double yaw = Math.toRadians(beast.getViewYRot(partial));
			Vec3 face = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), aside = new Vec3(face.z, 0, -face.x);
			float turned = (float) Mth.clamp(face.dot(eye.subtract(from).normalize()) * 2.2 - .2, 0, 1);      // отвернулся - погасли
			// моргает раз в несколько секунд
			if (turned <= 0 || (beast.tickCount + beast.getId() * 37) % 97 < 4 || !seen(level, beast, eye)) {
				continue;
			}
			Vec3 middle = from.add(face.scale(beast.getBbWidth() * .55 + .12)).subtract(eye);
			double apart = Mth.clamp(beast.getBbWidth() * .16, .05, .16);
			float size = (float) Math.max(.022, far * .0016);
			for (int s = -1; s <= 1; s += 2) {
				spot(buffer, middle.add(aside.scale(apart * s)), left, up, size * 3.2f, bright * turned * .30f);
				spot(buffer, middle.add(aside.scale(apart * s)), left, up, size * 1.3f, bright * turned);
			}
		}
		MeshData mesh = buffer.build();
		if (mesh == null) {
			return;
		}
		RenderSystem.getModelViewStack().pushMatrix().set(context.positionMatrix());
		RenderSystem.applyModelViewMatrix();
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.setShaderTexture(0, SPOT);
		RenderSystem.setShaderColor(1, 1, 1, 1);
		RenderSystem.enableDepthTest();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.enableBlend();
		RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
		BufferUploader.drawWithShader(mesh);
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableBlend();
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.getModelViewStack().popMatrix();
		RenderSystem.applyModelViewMatrix();
	}

	private static void spot(BufferBuilder buffer, Vec3 at, Vector3f left, Vector3f up, float size, float bright) {
		for (int i = 0; i < 4; i++) {
			float a = i == 0 || i == 3 ? -size : size, b = i < 2 ? -size : size;
			buffer.addVertex((float) at.x + left.x * a + up.x * b, (float) at.y + left.y * a + up.y * b, (float) at.z + left.z * a + up.z * b)
					.setUv(a > 0 ? 1 : 0, b > 0 ? 1 : 0).setColor(.86f * bright, bright, .72f * bright, 1);
		}
	}
}
