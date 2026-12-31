package ru.slaviki.horror.home.client;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import ru.slaviki.horror.home.AwningBlock;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.home.SlowDoors;

/**
 * Двери, люки и откидные ставни поворачиваются, а не перескакивают. На сервере всё как было: блок открыт сразу.
 * Пока створка едет, её кусок мира рисуется без неё (Still), а сама она - отдельно, закрытой моделью вокруг петель.
 */
public final class Swing {
	/** Сколько тиков едет сама: дверь, люк, ставня */
	private static final int DOOR = 8, HATCH = 9, AWNING = 14;
	/** Перерисовка куска мира занимает пару кадров: столько тиков створка рисуется поверх уже вставшего блока */
	private static final int LINGER = 5;

	/** hold и back - только у щели: постоять на to и вернуться закрытой */
	private record Motion(BlockState closed, float from, float to, float start, float ticks, float hold, float back) {
		float end() {
			return start + ticks + hold + back;
		}

		float angle(float now) {
			if (back > 0 && now > start + ticks + hold) {
				float t = Mth.clamp((now - start - ticks - hold) / back, 0, 1);
				return Mth.lerp(t * t * (3 - 2 * t), to, 0);
			}
			float t = Mth.clamp((now - start) / ticks, 0, 1);
			float eased = t * t * (3 - 2 * t);
			if (ticks > 20) {
				// медленно и неровно: петли заедают
				eased = Mth.clamp(eased + .035f * Mth.sin(t * 19) * 4 * t * (1 - t), 0, 1);
			}
			return Mth.lerp(eased, from, to);
		}
	}

	private static final Map<BlockPos, Motion> MOVES = new HashMap<>();
	/** Кого не рисовать в кусках мира. Читают потоки сборки. */
	private static final Set<BlockPos> HIDDEN = ConcurrentHashMap.newKeySet();
	/** Сервер предупредил, что эту дверь откроют медленно */
	private static final Map<BlockPos, float[]> SLOW = new HashMap<>();

	private Swing() {
	}

	private static boolean swings(Block block) {
		return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof AwningBlock;
	}

	static void init() {
		ModelLoadingPlugin.register(plugin -> plugin.modifyModelAfterBake().register((model, context) -> {
			var id = context.topLevelId();
			return model != null && id != null && !id.variant().equals("inventory") && swings(BuiltInRegistries.BLOCK.get(id.id())) ? new Still(model) : model;
		}));
		ClientPlayNetworking.registerGlobalReceiver(HomeNet.Slow.TYPE, (payload, context) ->
				SLOW.put(payload.pos(), new float[]{payload.ticks(), context.client().level.getGameTime() + 60}));
		ClientPlayNetworking.registerGlobalReceiver(HomeNet.Ajar.TYPE, (payload, context) -> {
			ajar(context.client(), payload.pos());
			ajar(context.client(), payload.pos().above());
		});
		WorldRenderEvents.AFTER_ENTITIES.register(Swing::render);
		ClientTickEvents.END_CLIENT_TICK.register(Swing::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
			MOVES.clear();
			HIDDEN.clear();
			SLOW.clear();
		});
	}

	/** Блок на клиенте сменился, кусок мира ещё не перерисован */
	public static void changed(BlockPos at, BlockState was, BlockState now) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || !mc.isSameThread() || !swings(was.getBlock()) && !swings(now.getBlock())) {
			return;
		}
		BlockPos pos = at.immutable();
		if (was.getBlock() != now.getBlock() || was.getValue(BlockStateProperties.OPEN) == now.getValue(BlockStateProperties.OPEN)) {
			if (was.getBlock() != now.getBlock()) {
				MOVES.remove(pos);
				HIDDEN.remove(pos);
			}
			return;
		}
		if (!pos.closerToCenterThan(mc.gameRenderer.getMainCamera().getPosition(), 64)) {
			return;
		}
		boolean open = now.getValue(BlockStateProperties.OPEN);
		float time = mc.level.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false);
		Motion old = MOVES.get(pos);
		float from = old != null ? old.angle(time) : open ? 0 : 90;
		Block block = now.getBlock();
		float ticks = block instanceof DoorBlock ? DOOR : block instanceof AwningBlock ? AWNING : HATCH;
		float[] slow = SLOW.containsKey(pos) ? SLOW.get(pos) : SLOW.get(pos.below());
		if (slow != null && open) {
			ticks = slow[0];
		}
		MOVES.put(pos, new Motion(now.setValue(BlockStateProperties.OPEN, false), from, open ? 90 : 0, time, ticks, 0, 0));
		HIDDEN.add(pos);
	}

	/** Щель: блок остаётся закрытым, едет только картинка. Тронет дверь игрок - changed заменит это движение своим */
	private static void ajar(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.OPEN) || MOVES.containsKey(pos)
				|| !pos.closerToCenterThan(mc.gameRenderer.getMainCamera().getPosition(), 64)) {
			return;
		}
		MOVES.put(pos, new Motion(state, 0, SlowDoors.AJAR_ANGLE, mc.level.getGameTime(), SlowDoors.AJAR_OPEN, SlowDoors.AJAR_HOLD, SlowDoors.AJAR_CLOSE));
		HIDDEN.add(pos);
		mc.levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
	}

	private static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || MOVES.isEmpty() && SLOW.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		SLOW.values().removeIf(slow -> slow[1] < now);
		MOVES.entrySet().removeIf(entry -> {
			BlockPos pos = entry.getKey();
			Motion motion = entry.getValue();
			if (now >= motion.end() && HIDDEN.remove(pos)) {
				mc.levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(), pos.getX(), pos.getY(), pos.getZ());
			}
			return now >= motion.end() + LINGER;
		});
	}

	private static void render(WorldRenderContext context) {
		if (MOVES.isEmpty() || context.consumers() == null) {
			return;
		}
		ClientLevel level = context.world();
		Vec3 eye = context.camera().getPosition();
		float now = level.getGameTime() + context.tickCounter().getGameTimeDeltaPartialTick(false);
		BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
		PoseStack pose = context.matrixStack();
		MOVES.forEach((pos, motion) -> {
			BlockState state = motion.closed;
			BakedModel model = blocks.getBlockModel(state);
			pose.pushPose();
			pose.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
			turn(pose, state, motion.angle(now));
			blocks.getModelRenderer().tesselateBlock(level, model instanceof Still still ? still.getWrappedModel() : model, state, pos, pose,
					new Lit(context.consumers().getBuffer(ItemBlockRenderTypes.getMovingBlockRenderType(state)), light(level, pos, state)), false, RandomSource.create(), state.getSeed(pos), OverlayTexture.NO_OVERLAY);
			pose.popPose();
		});
	}

	/** Повернуть закрытую створку вокруг её петель. angle: 0 - закрыта, 90 - открыта */
	private static void turn(PoseStack pose, BlockState state, float angle) {
		Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		Vector3f hinge = new Vector3f(.5f, .5f, .5f);
		Vector3f middle = new Vector3f(.5f, .5f, .5f);     // середина закрытого щита
		Direction from, to;
		if (state.getBlock() instanceof DoorBlock) {
			boolean left = state.getValue(DoorBlock.HINGE) == DoorHingeSide.LEFT;
			Direction side = left ? facing.getCounterClockWise() : facing.getClockWise();
			// щит в три пикселя у грани, противоположной facing; петля в его углу
			middle.add(facing.step().mul(-6.5f / 16));
			hinge.set(middle).add(side.step().mul(6.5f / 16));
			from = side.getOpposite();
			to = facing;
		} else if (state.getBlock() instanceof ShutterBlock) {
			middle.add(facing.step().mul(-6.75f / 16));
			hinge.set(middle);
			hinge.y = (state.getValue(AwningBlock.TOP) ? 1 : 2) - 1.25f / 16;
			from = Direction.DOWN;
			to = facing;
		} else {
			boolean top = state.getValue(TrapDoorBlock.HALF) == Half.TOP;
			hinge.add(facing.step().mul(-6.5f / 16));
			hinge.y = middle.y = top ? 14.5f / 16 : 1.5f / 16;
			from = facing;
			to = top ? Direction.DOWN : Direction.UP;
		}
		Vector3f axis = from.step().cross(to.step());
		pose.rotateAround(new Quaternionf().rotationAxis(angle * Mth.DEG_TO_RAD, axis), hinge.x, hinge.y, hinge.z);
		// чуть тоньше настоящей: пока кусок мира перерисовывается, они стоят в одном месте и иначе мерцали бы
		pose.translate(middle.x, middle.y, middle.z);
		pose.scale(.995f, .995f, .995f);
		pose.translate(-middle.x, -middle.y, -middle.z);
	}

	/** Свет у створки: самый яркий из её клетки и соседних. Торец смотрит в стену и по правилам блоков был бы чёрным. */
	private static int light(ClientLevel level, BlockPos pos, BlockState state) {
		int block = 0, sky = 0;
		Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
		for (BlockPos at : new BlockPos[]{pos, pos.relative(facing), pos.relative(facing.getOpposite())}) {
			int light = LevelRenderer.getLightColor(level, at);
			block = Math.max(block, LightTexture.block(light));
			sky = Math.max(sky, LightTexture.sky(light));
		}
		return LightTexture.pack(block, sky);
	}

	/** Пропускает всё, кроме света: он у всей створки один */
	private record Lit(VertexConsumer to, int light) implements VertexConsumer {
		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			to.addVertex(x, y, z);
			return this;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			to.setColor(r, g, b, a);
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			to.setUv(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			to.setUv1(u, v);
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			to.setUv2(light & 0xFFFF, light >> 16 & 0xFFFF);
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			to.setNormal(x, y, z);
			return this;
		}
	}

	/** Обычная модель, которой нет в куске мира, пока створка едет */
	private static final class Still extends ForwardingBakedModel {
		Still(BakedModel model) {
			wrapped = model;
		}

		@Override
		public boolean isVanillaAdapter() {
			return false;
		}

		@Override
		public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos, Supplier<RandomSource> random, RenderContext context) {
			if (!HIDDEN.contains(pos)) {
				super.emitBlockQuads(view, state, pos, random, context);
			}
		}
	}
}
