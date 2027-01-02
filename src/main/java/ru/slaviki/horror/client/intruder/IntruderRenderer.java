package ru.slaviki.horror.client.intruder;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.HitResult.Type;
import ru.slaviki.horror.client.fall.DownView;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.home.client.HomeClient;
import ru.slaviki.horror.gear.TripodEntity;
import ru.slaviki.horror.intruder.Feast;
import ru.slaviki.horror.intruder.Gait;
import ru.slaviki.horror.intruder.Mood;

public final class IntruderRenderer extends EntityRenderer<Intruder> {
	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("slaviki_intruder");
	private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/intruder.png");
	private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
	private static final ResourceLocation SNOWY = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/intruder_snow.png"),
			SANTA = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/intruder_santa.png"),
			RIME = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/intruder_rime.png"),
			HARE = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/hare_mask.png"),
			CLOTH = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "textures/entity/guise.png"), GUISES = ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "models/obj/guise.obj");
	private static final String[] EXTRAS = {"hat", "sack", "cap", "drift"};
	/** Лицо и челюсть с мимикой, по номеру части */
	private static final Face.Rig[] FACE = new Face.Rig[2];
	private static IntruderMesh own = IntruderMesh.EMPTY, extras = IntruderMesh.EMPTY;

	/** Сглаженная поза одного тела: сервер говорит «выгляни», а мышцы делают это не мгновенно */
	private static final class Body {
		final Skeleton skeleton = new Skeleton();
		final PoseContacts contacts = new PoseContacts();
		Muscles muscles = new Muscles();
		final Muscles.Orders orders = new Muscles.Orders();
		final Face face = new Face();
		final Trace trace = new Trace();
		final Meal.Course course = new Meal.Course();
		/** Сцена с камерой: тик, минус - её нет, штатив и сама камера в осях тела, сколько раз уже откусил */
		float feast = -1;
		final Feast.Spot tripod = new Feast.Spot(), spot = new Feast.Spot();
		int bites = -1;
		/** Пальцы этого кадра: левая и правая модели */
		final float[] curl = new float[2], spread = new float[2], thumb = new float[2];
		/** Когда о плохой позе последний раз написали в журнал */
		double told = -1e9;
	}

	/** Не больше стольких записей о плохих позах за запуск игры */
	private static int complaints = 12;
	/** Кисти с пальцами и камера, от которой откусывают */
	private static final Fingers[] FINGERS = new Fingers[2];
	private static Remains remains;
	private static final ResourceLocation CAMERA = ru.slaviki.horror.gear.Things.id("textures/block/camera.png"), CAMERA_HEAD = ru.slaviki.horror.gear.Things.id("models/block/camera_head.json");

	private final Map<Intruder, Body> bodies = new WeakHashMap<>();
	private float[] skinBuffer = new float[0];
	private final Vector3f point = new Vector3f(), normal = new Vector3f();

	private IntruderRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = .55f;
		shadowStrength = .8f;
	}

	public static void init() {
		GrabView.init();
		VeilsClient.init();
		ru.slaviki.horror.client.fall.DownView.init();
		EntityRendererRegistry.register(IntruderInit.TYPE, IntruderRenderer::new);
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "intruder");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				own = IntruderMesh.load(manager);
				for (int i = 0; i < FACE.length; i++) {
					FACE[i] = new Face.Rig(own.vertices(), own.start()[i], own.start()[i + 1], i == 1);      // порядок Skeleton.PARTS: голова, челюсть
				}
				FINGERS[0] = new Fingers(own.vertices(), own.start()[HAND_L], own.start()[HAND_L + 1], -1);
				FINGERS[1] = new Fingers(own.vertices(), own.start()[HAND_R], own.start()[HAND_R + 1], 1);
				extras = IntruderMesh.load(manager, GUISES, EXTRAS);
				try (java.io.BufferedReader reader = manager.openAsReader(CAMERA_HEAD)) {
					remains = new Remains(reader, (float) TripodEntity.PIVOT * 16);
				} catch (java.io.IOException e) {
					throw new IllegalStateException("Не читается модель камеры", e);
				}
			}
		});
	}

	@Override
	public boolean shouldRender(Intruder entity, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
		return !ru.slaviki.horror.home.client.HomeClient.dreams(entity) && super.shouldRender(entity, frustum, x, y, z);
	}

	public void render(Intruder entity, float yaw, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
		Morph morph = Masks.morph(entity, partial);
		if (morph.masked() || morph.active()) {
			Masks.render(entity, yaw, partial, poses, buffers, light);
			if (morph.masked()) {
				return;
			}
		}

		IntruderRenderer.Body body = this.bodies.computeIfAbsent(entity, e -> new IntruderRenderer.Body());
		update(entity, body, partial, morph);
		float turn = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
		Vec3 at = entity.getPosition(partial);
		poses.pushPose();
		poses.translate(0.0, entity.sunk(partial), 0.0);
		if (morph.active()) {
			float wide = Mth.lerp(morph.growth(), .72f, 1);
			poses.scale(wide, Mth.lerp(morph.growth(), .66f, 1), wide);
			poses.mulPose(Axis.YP.rotationDegrees(-turn));
			Masks.dissolve(
				buffers, this.getTextureLocation(entity), morph.body(), 0.75F * (1.0F - morph.growth()), out -> this.draw(entity, body, at, turn, poses, out, light)
			);
		} else {
			poses.mulPose(Axis.YP.rotationDegrees(-turn));
			this.draw(entity, body, at, turn, poses, buffers.getBuffer(RenderType.entityCutoutNoCull(this.getTextureLocation(entity))), light);
			this.dressed(entity, body, at, turn, partial, poses, buffers, light);
		}

		if (body.feast >= Feast.GRAB && body.feast < Feast.END) {
			bitten(entity, body, at, turn, partial, poses, buffers, light);
		} else if (!entity.getMainHandItem().isEmpty()) {
			this.loot(entity, body, poses, buffers, light);
		}

		if (entity.pit() || body.face.light > 0.02F) {
			glints(body, poses, buffers, (float)this.entityRenderDispatcher.camera.getPosition().distanceTo(at), entity.pit() ? 1.0F : body.face.light * 0.55F);
		}

		poses.popPose();
		super.render(entity, yaw, partial, poses, buffers, light);
	}

	/** Камера в его руке, а после укусов то, что от неё осталось */
	private static void bitten(Intruder entity, Body body, Vec3 at, float turn, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
		int bites = Feast.bites(body.feast);
		if (remains == null || bites >= Feast.BITES || !Feast.held(body.feast) || inside(entity, body, partial)) {
			return;
		}
		float cos = Mth.cos(turn * Mth.DEG_TO_RAD), sin = Mth.sin(turn * Mth.DEG_TO_RAD);
		Feast.Spot spot = body.spot;
		int lit = light(entity.level(), at.x + spot.x * cos - spot.z * sin, at.y + spot.y, at.z + spot.x * sin + spot.z * cos, light);
		Remains.Shape shape = remains.after(bites);
		VertexConsumer out = buffers.getBuffer(RenderType.entityCutout(CAMERA));
		float[] m = shape.vertices();
		poses.pushPose();
		poses.mulPose(Meal.matrix(spot));
		PoseStack.Pose pose = poses.last();
		for (int i = 0; i < m.length; i += 8) {
			out.addVertex(pose, m[i], m[i + 1], m[i + 2]).setColor(shape.colors()[i / 32]).setUv(m[i + 3], m[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit).setNormal(pose, m[i + 5], m[i + 6], m[i + 7]);
		}
		poses.popPose();
	}

	/** Мы смотрим из этой самой камеры: видны его пальцы и лицо, а корпус вокруг объектива - нет */
	private static boolean inside(Intruder entity, Body body, float partial) {
		return ru.slaviki.horror.gear.client.CameraView.active() && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
				.distanceTo(GrabView.world(entity, new Vector3f(body.spot.x, body.spot.y, body.spot.z), partial)) < .7;
	}

	/** Осколки летят оттуда, где сошлись зубы, и в стороны от лица */
	private static void crumbs(Intruder entity, float partial) {
		Vec3 mouth = GrabView.mouth(entity, partial), out = Vec3.directionFromRotation(0, Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
		mouth = mouth.add(out.scale(Feast.LUNGE)).add(0, -.06, 0);
		var random = entity.getRandom();
		var item = new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, new ItemStack(ru.slaviki.horror.gear.Things.CAMERA_ITEM));
		for (int i = 0; i < 16; i++) {
			Vec3 way = out.scale(.04 + random.nextDouble() * .10).add((random.nextDouble() - .5) * .16, .02 + random.nextDouble() * .12, (random.nextDouble() - .5) * .16);
			entity.level().addParticle(item, mouth.x + (random.nextDouble() - .5) * .12, mouth.y + (random.nextDouble() - .5) * .1, mouth.z + (random.nextDouble() - .5) * .12, way.x, way.y, way.z);
		}
	}

	/** Краденое в правом кулаке: видно, что именно унёс */
	private void loot(Intruder entity, Body body, PoseStack poses, MultiBufferSource buffers, int light) {
		IntruderMesh mesh = own;
		for (int i = 0; i < Skeleton.PARTS.length; i++) {
			if (Skeleton.PARTS[i].equals("hand_r") && mesh.start()[i] != mesh.start()[i + 1]) {
				Vector3f at = middle(mesh, body, i, new Vector3f());
				poses.pushPose();
				poses.translate(at.x, at.y - .05f, at.z);
				poses.mulPose(Axis.XP.rotationDegrees(-60));
				poses.scale(.6f, .6f, .6f);
				net.minecraft.client.Minecraft.getInstance().getItemRenderer().renderStatic(entity.getMainHandItem(), net.minecraft.world.item.ItemDisplayContext.FIXED,
						light, OverlayTexture.NO_OVERLAY, poses, buffers, entity.level(), 0);
				poses.popPose();
			}
		}
	}

	/** Середина части тела в нынешней позе */
	private static Vector3f middle(IntruderMesh mesh, Body body, int part, Vector3f out) {
		int from = mesh.start()[part], to = mesh.start()[part + 1];
		float[] m = mesh.vertices();
		for (int i = from * 8; i < to * 8; i += 8) {
			out.add(m[i] / (to - from), m[i + 1] / (to - from), m[i + 2] / (to - from));
		}
		return body.skeleton.parts[part].transformPosition(out);
	}

	private void draw(Intruder entity, Body body, Vec3 at, float turn, PoseStack poses, VertexConsumer out, int light) {
		float cos = Mth.cos(turn * Mth.DEG_TO_RAD), sin = Mth.sin(turn * Mth.DEG_TO_RAD);
		IntruderMesh mesh = own;
		float[] m = mesh.vertices();
		for (int part = 0; part < Skeleton.PARTS.length; part++) {
			int from = mesh.start()[part], to = mesh.start()[part + 1];
			String name = Skeleton.PARTS[part];
			if (from == to || entity.pit() && name.equals("coat") || name.startsWith(entity.shod() ? "paw" : "boot")) {
				continue;       // в шахте он без плаща, а на ногах что-то одно
			}
			// свет у каждой части свой: фонарь снизу не должен освещать лицо на высоте 4 блоков
			int middle = (from + to) / 2 * 8;
			body.skeleton.parts[part].transformPosition(m[middle], m[middle + 1], m[middle + 2], point);
			int lit = light(entity.level(), at.x + point.x * cos - point.z * sin, at.y + point.y, at.z + point.x * sin + point.z * cos, light);
			int least = pale(name);
			boolean skin = least > 0;
			least += entity.pit() && skin ? 22 : 0;     // под землёй нет даже ночного неба
			if (skin && ru.slaviki.horror.gear.client.NightEye.on()) {
				least = 170;      // инфракрасная камера: кожа отсвечивает, одежда нет
			}
			if (skin) {
				least = Math.max(least, Math.round(170 * GrabView.faces(entity)));
			}
			lit = (lit & 0xFFFF) < least ? lit & 0xFFFF0000 | least : lit;
			int color = !entity.pit() ? -1 : skin ? 0xFFC4BBAE : 0xFF8A8178;     // в каменной пыли
			// спокойное лицо и кисти рисуются прямо из модели
			boolean features = part < FACE.length && !body.face.calm();
			int hand = part == HAND_L ? 0 : part == HAND_R ? 1 : -1;
			float[] v = features ? FACE[part].shape(body.face.weights) : hand >= 0 ? FINGERS[hand].shape(body.curl[hand], body.spread[hand], body.thumb[hand]) : m;
			int shift = v == m ? 0 : from * 8;
			startPart(body, to - from);
			for (int i = from * 8, j = 0; i < to * 8; i += 8, j += 6) {
				body.skeleton.skin(part, v, i - shift, point, normal);
				cache(body, j);
			}
			emit(body, poses.last(), out, m, from, to, color, lit);
		}
	}

	private static final int HAND_L = List.of(Skeleton.PARTS).indexOf("hand_l"), HAND_R = List.of(Skeleton.PARTS).indexOf("hand_r");

	/** Поверх тела: шапка и мешок или снег на голове и плечах */
	private void dressed(Intruder entity, Body body, Vec3 at, float turn, float partial, PoseStack poses, MultiBufferSource buffers, int light) {
		if (entity.guise() == Intruder.Guise.NONE || entity.guise() == Intruder.Guise.RIME) {
			return;
		}
		if (entity.guise() == Intruder.Guise.HARE) {
			hare(body, poses, buffers, light);
			return;
		}
		boolean snow = entity.guise() == Intruder.Guise.SNOW;
		float cos = Mth.cos(turn * Mth.DEG_TO_RAD), sin = Mth.sin(turn * Mth.DEG_TO_RAD);
		VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(CLOTH));
		float[] m = extras.vertices();
		for (int part = snow ? 2 : 0; part < (snow ? 4 : 2); part++) {
			Matrix4f bone = part % 2 == 0 ? body.skeleton.parts[0] : body.skeleton.chest;
			int from = extras.start()[part], to = extras.start()[part + 1];
			bone.transformPosition(m[from * 8], m[from * 8 + 1], m[from * 8 + 2], point);
			int lit = light(entity.level(), at.x + point.x * cos - point.z * sin, at.y + point.y, at.z + point.x * sin + point.z * cos, light);
			boolean sack = part == 1;
			double time = (entity.tickCount + partial) / 20.;
			// в мешке кто-то есть: замрёт, потом толкнётся
			float push = sack ? (float) (Math.max(0, Math.sin(time * .9) - .55) * Math.sin(time * 11) * .11) : 0;
			startPart(body, to - from);
			for (int i = from * 8, j = 0; i < to * 8; i += 8, j += 6) {
				float x = m[i], y = m[i + 1], z = m[i + 2];
				if (sack) {
					float bulge = push * (float) Math.exp(-14 * ((x - .22f) * (x - .22f) + (y - 2.1f) * (y - 2.1f)));
					z -= bulge * 2;
					x += bulge;
				}
				bone.transformPosition(x, y, z, point);
				bone.transformDirection(m[i + 5], m[i + 6], m[i + 7], normal).normalize();
				cache(body, j);
			}
			emit(body, poses.last(), out, m, from, to, -1, lit);
		}
	}

	/** Маска держится на голове и поворачивается вместе с ней */
	private void hare(Body body, PoseStack poses, MultiBufferSource buffers, int light) {
		VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(HARE));
		float[] m = HareMask.VERTICES;
		startPart(body, HareMask.COUNT);
		for (int i = 0, j = 0; i < m.length; i += 8, j += 6) {
			body.skeleton.parts[0].transformPosition(m[i], m[i + 1], m[i + 2], point);
			body.skeleton.parts[0].transformDirection(m[i + 5], m[i + 6], m[i + 7], normal).normalize();
			cache(body, j);
		}
		emit(body, poses.last(), out, m, 0, HareMask.COUNT, -1, light);
	}

	// Общий буфер на самую крупную часть тела или одежды. Скиннинг выполняется один раз.
	private void startPart(Body body, int vertices) {
		if (skinBuffer.length < vertices * 6) skinBuffer = new float[vertices * 6];
		body.contacts.startPart();
	}

	private void cache(Body body, int j) {
		body.contacts.include(point);
		skinBuffer[j] = point.x;
		skinBuffer[j + 1] = point.y;
		skinBuffer[j + 2] = point.z;
		skinBuffer[j + 3] = normal.x;
		skinBuffer[j + 4] = normal.y;
		skinBuffer[j + 5] = normal.z;
	}

	private void emit(Body body, Pose pose, VertexConsumer out, float[] m, int from, int to, int color, int lit) {
		boolean guard = body.contacts.touches();
		for (int i = from * 8, j = 0; i < to * 8; i += 8, j += 6) {
			point.set(skinBuffer[j], skinBuffer[j + 1], skinBuffer[j + 2]);
			if (guard) body.contacts.guard(point);
			out.addVertex(pose, point.x, point.y, point.z).setColor(color).setUv(m[i + 3], m[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(lit)
					.setNormal(pose, skinBuffer[j + 3], skinBuffer[j + 4], skinBuffer[j + 5]);
		}
	}

	/** Бледная кожа чуть светлее темноты: лицо и руки угадываются, одежда нет */
	private static int pale(String part) {
		return part.equals("head") || part.equals("jaw") ? 74 : part.startsWith("hand") || part.equals("neck") ? 58 : part.startsWith("paw") ? 46 : 0;
	}

	/** Два огонька в глазницах: под землёй сначала видно только их */
	private void glints(Body body, PoseStack poses, MultiBufferSource buffers, float far, float light) {
		poses.pushPose();
		poses.mulPose(body.skeleton.parts[0]);
		PoseStack.Pose pose = poses.last();
		VertexConsumer out = buffers.getBuffer(RenderType.eyes(WHITE));
		for (int side = -1; side <= 1; side += 2) {
			// взгляд: огонёк смещается в глазнице туда, куда смотрит
			float x = side * .108f + .030f * body.face.eyeX, y = 3.262f + .018f * body.face.eyeY, z = .70f, r = Mth.clamp(.0032f * far, .016f, .05f);     // издалека не гаснут
			body.skeleton.parts[0].transformPosition(x, y, z, point);
			if (body.contacts.blocked(point, r)) continue;
			float[][] corners = {{x - r, y - r}, {x + r, y - r}, {x + r, y + r}, {x - r, y + r}};
			for (float[] c : corners) {
				out.addVertex(pose, c[0], c[1], z).setColor((int) (0xD8 * light) << 16 | (int) (0xE0 * light) << 8 | (int) (0xC8 * light) | 0xFF000000).setUv(.5f, .5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 0, 1);
			}
		}
		poses.popPose();
	}

	private static void update(Intruder entity, IntruderRenderer.Body body, float partial, Morph morph) {
		Skeleton.State s = body.muscles.state;
		Muscles.Orders o = body.orders;
		entity.wake();
		double now = (entity.tickCount + partial) / 20.0;
		float dt = body.trace.step(now);
		s.time = (float)now;
		Gait gait = entity.gait();
		s.phase = Mth.lerp(partial, gait.phaseO, gait.phase);
		s.speed = Mth.lerp(partial, gait.speedO, gait.speed);
		o.bend = entity.bend();
		o.hide = entity.hides();
		o.peek = entity.peek();
		o.knockY = entity.knockY();
		o.sill = entity.sill();
		o.gesture = entity.gesture();
		o.gestureY = entity.gestureY();
		o.cross = entity.crossed();
		o.jaw = entity.jaw();
		o.hold = entity.holdsVictim();
		o.climb = entity.climbs();
		o.hang = entity.hangs();
		o.crawl = entity.crawls();
		o.reach = entity.reaches();
		s.breath = entity.lungs(partial);
		Vector3f grip = entity.grip();
		o.gripY = 9.0F;
		o.gripZ = 0.6F;
		if (grip != null) {
			Vec3 at = entity.getPosition(partial);
			Vec3 ahead = Vec3.directionFromRotation(0.0F, Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
			o.gripY = (float)(grip.y - at.y);
			o.gripZ = (float)((grip.x - at.x) * ahead.x + (grip.z - at.z) * ahead.z);
		}

		o.tilt = entity.tilt() + (!(entity.sill() > 0.0F) && !(entity.jaw() > 0.1F) && !entity.crossed() ? 0.035F * Mth.sin((float)now * 0.9F) : 0.0F);
		float bodyYaw = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
		float cos = Mth.cos(bodyYaw * (float) (Math.PI / 180.0));
		float sin = Mth.sin(bodyYaw * (float) (Math.PI / 180.0));
		o.moveX = (float)(gait.goX * cos + gait.goZ * sin);
		o.moveZ = (float)(gait.goZ * cos - gait.goX * sin);
		o.wall = wall(entity, partial, bodyYaw);
		o.left = room(entity, partial, bodyYaw, 1);
		o.right = room(entity, partial, bodyYaw, -1);
		s.tap = Skeleton.tap((entity.tickCount + partial - entity.tapAt) / 20.0F);
		Vec3 where = entity.getPosition(partial);
		o.gait = entity.posed() ? null : gait;
		o.partial = partial;
		o.x = where.x;
		o.y = where.y + entity.sunk(partial);
		o.z = where.z;
		o.body = bodyYaw;
		o.head = Mth.rotLerp(partial, entity.yHeadRotO, entity.yHeadRot);
		o.pitch = Mth.lerp(partial, entity.xRotO, entity.getXRot()) * (float) (Math.PI / 180.0);
		o.neck = entity.guise() == Intruder.Guise.SANTA ? 178.0F : 88.0F;
		o.sharp = entity.holdsVictim() || entity.reaches() || entity.jaw() > 0.6F;
		float grow = morph.active() ? morph.growth() : 1;
		PoseContacts contacts = body.contacts;
		contacts.begin(bodyYaw * Mth.DEG_TO_RAD, Mth.lerp(grow, .72f, 1), Mth.lerp(grow, .66f, 1));
		BlockPos tripod = entity.feasts();
		AABB bounds = new AABB(o.x - 3, o.y - 1.8, o.z - 3, o.x + 3, o.y + 5, o.z + 3);
		for (var shape : entity.level().getBlockCollisions(entity, bounds)) {
			if (tripod != null && tripod.equals(BlockPos.containing(shape.bounds().getCenter()))) continue;
			shape.forAllBoxes((x, y, z, x1, y1, z1) -> contacts.add(x - o.x, y - o.y, z - o.z, x1 - o.x, y1 - o.y, z1 - o.z));
		}
		terrain(entity, s, o, partial, bodyYaw);
		feast(entity, body, partial, dt, bodyYaw);
		body.muscles.tick(o, dt);
		if (!o.hang && !o.climb) s.bend = Math.max(s.bend, contacts.bend());
		s.lens = null;
		if (s.knock > 0.0F && CameraView.active() && !CameraView.carried()) {
			Vec3 d = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(o.x, o.y, o.z);
			float side = (float)(d.x * cos + d.z * sin);
			float ahead = (float)(d.z * cos - d.x * sin);
			if (ahead > 0.6F && ahead < 2.65F && Math.abs(side) < 0.8F && Math.abs(d.y - s.knockY) < 0.55) {
				s.lens = new Vector3f(side, (float)d.y, ahead);
			}
		}

		features(entity, body, partial, dt);
		Meal.Keep keep = new Meal.Keep(s);
		if (s.hang > 0.0F) {
			// висящему лево и право, верх и низ меняются местами вместе с переворотом, а не щелчком
			float over = 1.0F - 2.0F * s.hang * s.hang * (3.0F - 2.0F * s.hang);
			s.yaw *= over;
			s.pitch *= over;
		}

		GrabView.act(entity, s, body.skeleton, partial);
		body.course.act(s, body.skeleton, body.feast, body.tripod, dt);
		s.bend = Math.max(s.bend, .55f * (1 - grow));
		body.skeleton.pose(s, contacts);
		GrabView.seen(entity, s, body.skeleton, partial);
		System.arraycopy(s.curl, 0, body.curl, 0, 2);
		System.arraycopy(s.spread, 0, body.spread, 0, 2);
		System.arraycopy(s.thumb, 0, body.thumb, 0, 2);
		body.trace.note(CameraView.active() ? "планшет" : "глаза", entity.tickCount, partial, dt, o.x, o.y, o.z, o, s, body.feast, body.skeleton);
		String fault = Trace.fault(body.skeleton);
		if (fault != null) {
			steady(entity, body, fault, now);
			return;
		}

		keep.back(s);
	}

	/** Поза испортилась: вместо неё обычная живая стойка, а в журнал - что её испортило. Запасная поза не должна прятать причину */
	private static void steady(Intruder entity, Body body, String fault, double now) {
		if (complaints > 0 && (now - body.told > 30 || now < body.told - 1)) {
			body.told = now;
			complaints--;
			LOG.warn("Intruder {}: {}, стоит обычной стойкой. Последние кадры:\n{}", entity.getId(), fault, body.trace.dump());
		}
		Muscles.Orders o = body.orders;
		o.calm();
		if (!(Math.abs(o.body) < 1e6f) || !(Math.abs(o.head) < 1e6f) || !(Math.abs(o.pitch) < 10)) {
			o.body = o.head = o.pitch = 0;
		}
		java.util.Arrays.fill(body.curl, 0);
		java.util.Arrays.fill(body.spread, 0);
		java.util.Arrays.fill(body.thumb, 0);
		body.muscles = new Muscles();
		body.muscles.state.time = (float) now;
		body.muscles.tick(o, 10);
		body.skeleton.pose(body.muscles.state, body.contacts);
		if (Trace.fault(body.skeleton) != null) {
			// врут и ноги: пусть стоит и без походки
			o.gait = null;
			entity.gait().forget();
			body.muscles = new Muscles();
			body.muscles.tick(o, 10);
			body.skeleton.pose(body.muscles.state, body.contacts);
		}
	}

	/** Сцена с камерой в осях тела. Тик берётся один раз за кадр: второй проход с меньшей долей тика не должен двигать часы сцены */
	private static void feast(Intruder entity, Body body, float partial, float dt, float bodyYaw) {
		if (dt > 0 || body.feast < 0) {
			body.feast = entity.feastAge(partial);
		}
		BlockPos camera = entity.feasts();
		if (body.feast < 0 || camera == null) {
			body.feast = -1;
			body.bites = -1;
			return;
		}
		Vector3f at = GrabView.local(entity, Vec3.atBottomCenterOf(camera).add(0, TripodEntity.PIVOT, 0), partial);
		// пока ест, поза только её: приказы прошлой минуты не должны поднимать другую руку
		Muscles.Orders o = body.orders;
		float left = o.left, right = o.right;
		o.calm();
		o.left = left;
		o.right = right;
		body.tripod.x = at.x;
		body.tripod.y = at.y;
		body.tripod.z = at.z;
		if (entity.level().getBlockEntity(camera) instanceof TripodEntity tripod) {
			body.tripod.yaw = Mth.wrapDegrees(bodyYaw - tripod.yaw() + 180) * Mth.DEG_TO_RAD;
			body.tripod.pitch = tripod.pitch() * Mth.DEG_TO_RAD;
		}
		Meal.spot(body.feast, body.tripod, body.spot);
		int bites = Feast.bites(body.feast);
		if (body.bites >= 0 && bites > body.bites) {
			crumbs(entity, partial);
		}
		body.bites = bites;
	}

	/** Лицо и глаза. Дальше 12 блоков лица не видно, и оно спокойное; пока видно, гримаса сходит плавно */
	private static void features(Intruder entity, Body body, float partial, float dt) {
		Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		double far = eye.distanceTo(entity.getPosition(partial).add(0, 2.5, 0));
		if (far > Face.NEAR * 1.4 || dt > 1) {
			body.face.rest();
			return;
		}
		Skeleton.State s = body.muscles.state;
		float side = 0, up = 0;
		Vector3f gaze = entity.gazing();
		if (body.feast >= 0 && body.feast < Feast.EMPTY) {
			gaze = null;       // глаза прямо, в объектив: туда же смотрит голова
		}
		if (gaze != null) {
			Vec3 to = new Vec3(gaze.x, gaze.y, gaze.z);
			var near = entity.level().getNearestPlayer(entity, 14);
			if (near != null && to.distanceToSqr(near.getEyePosition(partial)) < 4) {
				// смотрит в глаза, на руки, снова в глаза, потом на то, что у тебя за спиной
				Vec3 eyes = near.getEyePosition(partial), away = eyes.subtract(entity.getEyePosition()).multiply(1, 0, 1).normalize();
				int beat = (entity.tickCount + entity.getId() * 13) % 150;
				to = beat < 62 || beat > 84 && beat < 124 ? eyes : beat <= 84 ? eyes.add(0, -.75, 0) : eyes.add(away.scale(4)).add(away.z * 1.6, -.4, -away.x * 1.6);
			}
			Vec3 from = entity.getPosition(partial).add(0, entity.sunk(partial) + Skeleton.eyeHeight(s.bend), 0);
			Vec3 way = to.subtract(from);
			float yaw = (float) Math.toDegrees(Mth.atan2(way.z, way.x)) - 90, now = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot) + s.yaw * Mth.RAD_TO_DEG;
			// +X модели - его левая рука: плюс по углу игры уводит взгляд в минус
			side = -Mth.wrapDegrees(yaw - now) * Mth.DEG_TO_RAD;
			up = (float) Mth.atan2(way.y, way.horizontalDistance()) + s.pitch;
		}
		body.face.tick(far > Face.NEAR ? Mood.EMPTY : body.feast >= 0 ? Meal.mood(body.feast) : entity.mood(), side, up, dt);
	}

	/** Земля под каждой ногой и уклон впереди. Тело едет плавно, а ступни стоят там, где блок на самом деле. */
	private static void terrain(Intruder entity, Skeleton.State s, Muscles.Orders o, float partial, float bodyYaw) {
		if (entity.climbs() || entity.hides() || !entity.onGround()) {
			s.ground = null;
			o.slope = 0;
			return;
		}
		Vec3 at = entity.getPosition(partial).add(0, entity.sunk(partial), 0);
		Vec3 forward = Vec3.directionFromRotation(0, bodyYaw), left = new Vec3(forward.z, 0, -forward.x);
		Skeleton.Ground ground = (x, z) -> Intruder.floor(entity.level(), at.x + forward.x * z + left.x * x, at.y, at.z + forward.z * z + left.z * x);
		s.ground = ground;
		o.slope = Mth.clamp((ground.at(0, 1.2f) - ground.at(0, -.6f)) / 1.8f, -1, 1);
	}

	/** Сколько до стены на уровне рук, чтобы они в неё не заходили */
	private static float wall(Intruder entity, float partial, float bodyYaw) {
		// штатив, к которому он тянется, рукам не стена
		if (entity.hides() || entity.climbs() || entity.hangs() || entity.holdsVictim() || entity.feasts() != null) {
			return 9;
		}
		Vec3 forward = Vec3.directionFromRotation(0, bodyYaw);
		Vec3 side = new Vec3(-forward.z, 0, forward.x).scale(.2);
		float best = 9;
		// на высоте запястий и на высоте свисающих пальцев; в погоне руки вытянуты на высоте груди
		double high = entity.knockY() > 0 ? entity.knockY() : entity.sill() > 0 ? entity.sill() + .3 : entity.bend() > .75f ? 1.0 : entity.reaches() ? entity.bend() > .25f ? 1.75 : 2.6 : entity.bend() > .25f ? 1.4 : 1.7;
		for (int i = 0; i < 4; i++) {
			Vec3 from = entity.getPosition(partial).add(side.scale((i & 1) * 2 - 1)).add(0, i < 2 || entity.knockY() > 0 || entity.sill() > 0 ? high : high - .6, 0);
			BlockHitResult hit = entity.level().clip(new ClipContext(from, from.add(forward.scale(2.4)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
			if (hit.getType() != HitResult.Type.MISS) {
				best = Math.min(best, (float) hit.getLocation().distanceTo(from));
			}
		}
		return best;
	}

	/** Сколько свободно сбоку на уровне локтей и чуть впереди, где кисти: в проёме руки прижаты к телу. side: 1 - слева, -1 - справа */
	private static float room(Intruder entity, float partial, float bodyYaw, int side) {
		if (entity.hides() || entity.climbs() || entity.hangs() || entity.holdsVictim()) {
			return 9;
		}
		Vec3 forward = Vec3.directionFromRotation(0, bodyYaw), out = new Vec3(-forward.z, 0, forward.x).scale(side);
		double high = entity.bend() > .75f ? .9 : entity.bend() > .25f ? 1.5 : entity.reaches() ? 2.4 : 1.8;
		float best = 9;
		for (int i = 0; i < 2; i++) {
			Vec3 from = entity.getPosition(partial).add(forward.scale(i * .6)).add(0, high, 0);
			BlockHitResult hit = entity.level().clip(new ClipContext(from, from.add(out.scale(1.2)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
			if (hit.getType() != HitResult.Type.MISS) {
				best = Math.min(best, (float) hit.getLocation().distanceTo(from));
			}
		}
		return best;
	}

	/** Свет плавно между соседними блоками; сплошные блоки не считаются, иначе у стены он бы чернел */
	private static int light(Level level, double x, double y, double z, int fallback) {
		double fx = x - .5, fy = y - .5, fz = z - .5;
		int x0 = Mth.floor(fx), y0 = Mth.floor(fy), z0 = Mth.floor(fz);
		double block = 0, sky = 0, sum = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int i = 0; i < 8; i++) {
			int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
			pos.set(x0 + dx, y0 + dy, z0 + dz);
			if (level.getBlockState(pos).isSolidRender(level, pos)) {
				continue;
			}
			double w = (dx == 0 ? 1 - (fx - x0) : fx - x0) * (dy == 0 ? 1 - (fy - y0) : fy - y0) * (dz == 0 ? 1 - (fz - z0) : fz - z0);
			int packed = LevelRenderer.getLightColor(level, pos);
			block += LightTexture.block(packed) * w;
			sky += LightTexture.sky(packed) * w;
			sum += w;
		}
		return sum < .01 ? fallback : (int) Math.round(sky / sum * 16) << 16 | (int) Math.round(block / sum * 16);
	}

	@Override
	public ResourceLocation getTextureLocation(Intruder entity) {
		return switch (entity.guise()) {
			case SNOW -> SNOWY;
			case SANTA -> SANTA;
			case RIME -> RIME;
			default -> TEXTURE;
		};
	}
}
