package ru.slaviki.horror.dev;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.math.Axis;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.client.intruder.IntruderMesh;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Только для разработки: показывает модель из Blender (.obj) в мире, без моба.
 * /model [масштаб] - поставить перед собой лицом к себе, /model hide - убрать. F3+T перечитывает файл.
 * /model at <x y z> <поворот> [масштаб] - точно на место; поворот как у игрока, 180 = лицом к -z.
 */
public class ModelViewer implements ClientModInitializer {
	private static final String NAME = "intruder";
	private static final ResourceLocation TEXTURE = id("textures/entity/" + NAME + ".png");

	private static final RenderType SHADOW = RenderType.entityShadow(ResourceLocation.withDefaultNamespace("textures/misc/shadow.png"));

	/** Вершины четвёрками, по 8 чисел: x y z u v nx ny nz */
	private static float[] mesh = new float[0];

	private record Placed(Vec3 pos, float yaw, float scale) { }

	private static final Path SAVED = FabricLoader.getInstance().getGameDir().resolve("model.txt");

	private static volatile Placed placed;

	/** Габариты модели при масштабе 1: полуширина с носом и горбом, рост */
	private static final double HALF = .9;
	private static final double HEIGHT = 3.8;

	private static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, path);
	}

	@Override
	public void onInitializeClient() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return;
		}
		placed = restore();
		ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
			@Override
			public ResourceLocation getFabricId() {
				return id("model_viewer");
			}

			@Override
			public void onResourceManagerReload(ResourceManager manager) {
				mesh = IntruderMesh.load(manager).vertices();
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
				dispatcher.register(Commands.literal("model")
						.executes(context -> place(context.getSource(), 1))
						.then(Commands.literal("hide").executes(context -> {
							remember(null);
							return 1;
						}))
						.then(Commands.literal("at").then(Commands.argument("pos", Vec3Argument.vec3(false))
								.then(Commands.argument("yaw", FloatArgumentType.floatArg())
										.executes(context -> placeAt(context, 1))
										.then(Commands.argument("size", FloatArgumentType.floatArg(0.1f, 10))
												.executes(context -> placeAt(context, FloatArgumentType.getFloat(context, "size")))))))
						.then(Commands.argument("scale", FloatArgumentType.floatArg(0.1f, 10))
								.executes(context -> place(context.getSource(), FloatArgumentType.getFloat(context, "scale"))))));
		WorldRenderEvents.AFTER_ENTITIES.register(ModelViewer::render);
	}

	private static int place(CommandSourceStack source, float scale) {
		float yaw = source.getRotation().y;
		Vec3 forward = Vec3.directionFromRotation(0, yaw);
		// ближайшее к обычному расстоянию место, где фигура целиком помещается и стоит на полу
		for (double away = 0; away <= 3; away += .25) {
			for (int side = -1; side <= 1; side += 2) {
				double distance = 3.5 * scale + away * side;
				if (distance < 1.6 * scale) {
					continue;
				}
				Vec3 pos = stand(source.getLevel(), source.getPosition().add(forward.scale(distance)), scale);
				if (pos != null) {
					remember(new Placed(pos, yaw + 180, scale));
					return 1;
				}
			}
		}
		source.sendFailure(Component.literal("Ему тут тесно: нужно свободное место 2x2 и 4 блока в высоту"));
		return 0;
	}

	private static AABB body(Vec3 pos, float scale) {
		return new AABB(pos.x - HALF * scale, pos.y + .01, pos.z - HALF * scale, pos.x + HALF * scale, pos.y + HEIGHT * scale, pos.z + HALF * scale);
	}

	/** Опускает или поднимает точку на пол (до 3 блоков), null = модель залезла бы в блоки */
	private static Vec3 stand(Level level, Vec3 from, float scale) {
		for (int step : new int[]{0, 1, -1, 2, -2, 3, -3}) {
			BlockPos feet = BlockPos.containing(from.x, from.y + step, from.z);
			VoxelShape floor = level.getBlockState(feet.below()).getCollisionShape(level, feet.below());
			if (floor.isEmpty()) {
				continue;
			}
			Vec3 pos = new Vec3(from.x, feet.getY() - 1 + floor.max(Direction.Axis.Y), from.z);
			if (level.noCollision(body(pos, scale))) {
				return pos;
			}
		}
		return null;
	}

	private static int placeAt(CommandContext<CommandSourceStack> context, float scale) {
		remember(new Placed(Vec3Argument.getVec3(context, "pos"), FloatArgumentType.getFloat(context, "yaw"), scale));
		return 1;
	}

	/** Место модели переживает перезапуск игры: лежит в run/model.txt */
	private static void remember(Placed next) {
		placed = next;
		try {
			if (next == null) {
				Files.deleteIfExists(SAVED);
			} else {
				Files.writeString(SAVED, next.pos.x + " " + next.pos.y + " " + next.pos.z + " " + next.yaw + " " + next.scale);
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static Placed restore() {
		try {
			if (!Files.exists(SAVED)) {
				return null;
			}
			String[] p = Files.readString(SAVED).trim().split(" ");
			return new Placed(new Vec3(Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])),
					Float.parseFloat(p[3]), Float.parseFloat(p[4]));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void render(WorldRenderContext context) {
		Placed model = placed;
		PoseStack poses = context.matrixStack();
		if (model == null || poses == null || context.consumers() == null) {
			return;
		}
		Vec3 camera = context.camera().getPosition();
		if (camera.distanceToSqr(model.pos) > 96 * 96 || context.frustum() != null && !context.frustum().isVisible(body(model.pos, model.scale).inflate(.5))) {
			return;
		}
		int[] light = light(context.world(), model);
		poses.pushPose();
		poses.translate(model.pos.x - camera.x, model.pos.y - camera.y, model.pos.z - camera.z);

		// мягкая тень под ногами, чтобы модель не висела в воздухе
		VertexConsumer shadow = context.consumers().getBuffer(SHADOW);
		PoseStack.Pose flat = poses.last();
		for (int i = 0; i < 7; i++) {
			// несколько слабых кругов друг на друге дают размытый край
			float r = (.30f + i * .10f) * model.scale;
			float y = .010f + i * .0008f;
			float[][] corners = {{-r, -r, 0, 0}, {-r, r, 0, 1}, {r, r, 1, 1}, {r, -r, 1, 0}};
			for (float[] c : corners) {
				shadow.addVertex(flat, c[0], y, c[1]).setColor(1f, 1f, 1f, .11f).setUv(c[2], c[3])
						.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(flat, 0, 1, 0);
			}
		}

		poses.mulPose(Axis.YP.rotationDegrees(-model.yaw));
		poses.scale(model.scale, model.scale, model.scale);
		PoseStack.Pose pose = poses.last();
		VertexConsumer out = context.consumers().getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
		float[] m = mesh;
		for (int i = 0; i < m.length; i += 8) {
			out.addVertex(pose, m[i], m[i + 1], m[i + 2]).setColor(-1).setUv(m[i + 3], m[i + 4])
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light[i / 8])
					.setNormal(pose, m[i + 5], m[i + 6], m[i + 7]);
		}
		poses.popPose();
	}

	private static int[] lightCache = new int[0];
	private static Placed lightOf;
	private static float[] lightMesh;
	private static long lightTime;

	/** Свет считается раз в полсекунды, а не каждый кадр */
	private static int[] light(ClientLevel level, Placed model) {
		long now = level.getGameTime();
		if (lightOf != model || lightMesh != mesh || Math.abs(now - lightTime) >= 10) {
			float[] m = mesh;
			Lights lights = new Lights(level, model);
			int[] next = new int[m.length / 8];
			for (int i = 0; i < next.length; i++) {
				next[i] = lights.at(m[i * 8], m[i * 8 + 1], m[i * 8 + 2]);
			}
			lightCache = next;
			lightOf = model;
			lightMesh = m;
			lightTime = now;
		}
		return lightCache;
	}

	/** Свет по точкам модели: лампа сбоку освещает ближнюю сторону сильнее, а не всю фигуру одинаково */
	private static final class Lights {
		private static final int R = 2;
		private static final int W = 2 * R + 1;
		private final int h;
		private final float[] block;
		private final float[] sky;
		private final BlockPos corner;
		private final Placed model;
		private final double cos;
		private final double sin;

		Lights(ClientLevel level, Placed model) {
			this.model = model;
			cos = Math.cos(Math.toRadians(model.yaw));
			sin = Math.sin(Math.toRadians(model.yaw));
			h = (int) Math.ceil(4 * model.scale) + 2;
			corner = BlockPos.containing(model.pos).offset(-R, 0, -R);
			block = new float[W * W * h];
			sky = new float[W * W * h];
			for (int y = 0; y < h; y++) {
				BlockPos middle = corner.offset(R, y, R);
				for (int z = 0; z < W; z++) {
					for (int x = 0; x < W; x++) {
						BlockPos pos = corner.offset(x, y, z);
						// внутри сплошного блока света нет: берём его из середины
						BlockPos from = level.getBlockState(pos).isSolidRender(level, pos) ? middle : pos;
						int i = (y * W + z) * W + x;
						block[i] = level.getBrightness(LightLayer.BLOCK, from);
						sky[i] = level.getBrightness(LightLayer.SKY, from);
					}
				}
			}
		}

		int at(float x, float y, float z) {
			double wx = model.pos.x + (x * cos - z * sin) * model.scale - corner.getX() - .5;
			double wy = model.pos.y + y * model.scale - corner.getY() - .5;
			double wz = model.pos.z + (x * sin + z * cos) * model.scale - corner.getZ() - .5;
			return Math.round(mix(sky, wx, wy, wz) * 16) << 16 | Math.round(mix(block, wx, wy, wz) * 16);
		}

		private float mix(float[] v, double x, double y, double z) {
			x = Mth.clamp(x, 0, W - 1.001);
			y = Mth.clamp(y, 0, h - 1.001);
			z = Mth.clamp(z, 0, W - 1.001);
			int i = (int) x;
			int j = (int) y;
			int k = (int) z;
			int o = (j * W + k) * W + i;
			return (float) Mth.lerp3(x - i, y - j, z - k, v[o], v[o + 1], v[o + W * W], v[o + W * W + 1],
					v[o + W], v[o + W + 1], v[o + W * W + W], v[o + W * W + W + 1]);
		}
	}
}
