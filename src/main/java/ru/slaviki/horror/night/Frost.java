package ru.slaviki.horror.night;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.gear.FanBlock;
import ru.slaviki.horror.gear.HeaterBlock;
import ru.slaviki.horror.home.ShutterBlock;

/** Т14: зимой стекло на улицу затягивает инеем. Сквозь него не видно ни вам, ни ему. Огонь или обогреватель сгоняют его к раме: остаётся узор по углам. Закрытые ставни не пускают совсем. */
public final class Frost {
	private static final float FROM = .5f;
	/** Свет огня у стекла, от которого иней тает */
	private static final int WARM = 10;

	/** Насколько далеко по стёклам расходится тепло и сколько стёкол смотрим самое большее */
	private static final int WINDOW = 5, PANES = 64;
	/** Ответы этого тика: одно окно спрашивают много раз подряд. Своя память у каждого потока */
	private static final ThreadLocal<Heat> HEAT = ThreadLocal.withInitial(() -> new Heat(new WeakReference<>(null), 0, Map.of()));

	private record Heat(WeakReference<BlockAndTintGetter> level, long now, Map<BlockPos, Boolean> warm) {
	}

	/** Протёрто на минуту, потом затягивает снова */
	private static final int CLEAN = 20 * 60;
	/** Протёртые стёкла: клиенту их присылает сервер, поэтому видно всем одинаково, и ему тоже */
	private static final Set<BlockPos> WIPED = ConcurrentHashMap.newKeySet();
	private static final Map<BlockPos, Long> UNTIL = new HashMap<>();

	/** Стекло протёрли или оно затянулось обратно */
	public record Wipe(BlockPos pos, boolean clean) implements CustomPacketPayload {
		public static final Type<Wipe> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "wipe"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Wipe> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Wipe::pos, ByteBufCodecs.BOOL, Wipe::clean, Wipe::new);

		@Override
		public Type<Wipe> type() {
			return TYPE;
		}
	}

	private Frost() {
	}

	public static void init() {
		PayloadTypeRegistry.playS2C().register(Wipe.TYPE, Wipe.CODEC);
		Panes.init();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			UNTIL.clear();
			WIPED.clear();
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			BlockPos pos = hit.getBlockPos();
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.getMainHandItem().isEmpty() || !on(level, pos, level.getBlockState(pos))) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				wipe(server, pos.immutable());
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (UNTIL.isEmpty() || server.getTickCount() % 20 != 11) {
				return;
			}
			long now = server.overworld().getGameTime();
			UNTIL.entrySet().removeIf(each -> {
				if (now < each.getValue()) {
					return false;
				}
				tell(server.overworld(), each.getKey(), false);
				return true;
			});
		});
	}

	/** Дырка в инее: видно вам, видно и вас */
	public static void wipe(ServerLevel level, BlockPos pos) {
		UNTIL.put(pos, level.getGameTime() + CLEAN);
		tell(level, pos, true);
		level.playSound(null, pos, SoundEvents.SNOW_HIT, SoundSource.BLOCKS, .5f, 1.5f);
	}

	private static void tell(ServerLevel level, BlockPos pos, boolean clean) {
		mark(pos, clean);
		for (ServerPlayer player : level.players()) {
			if (player.blockPosition().closerThan(pos, 128) && ServerPlayNetworking.canSend(player, Wipe.TYPE)) {
				ServerPlayNetworking.send(player, new Wipe(pos, clean));
			}
		}
	}

	public static void mark(BlockPos pos, boolean clean) {
		if (clean) {
			WIPED.add(pos);
		} else {
			WIPED.remove(pos);
		}
	}

	/** Вышли из мира: чужие протёртые стёкла не нужны */
	public static void forget() {
		WIPED.clear();
	}

	public static boolean glass(BlockState state) {
		return state.getBlock() instanceof TransparentBlock && !state.is(Blocks.COPPER_GRATE) && state.getSoundType() == net.minecraft.world.level.block.SoundType.GLASS
				|| state.getBlock() instanceof IronBarsBlock && state.getSoundType() == net.minecraft.world.level.block.SoundType.GLASS;
	}

	public static boolean season() {
		return Winter.now() >= FROM;
	}

	/** Одинаково считается у сервера и у клиента, поэтому взгляд Intruder и картинка совпадают */
	public static boolean on(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		return !(!WIPED.isEmpty() && WIPED.contains(pos)) && frozen(level, pos, state) == 2;
	}

	/** В комнате тепло или стекло протёрли: иней отступил к раме, середина чистая. На взгляд не влияет, это уют */
	public static boolean rim(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		int frozen = frozen(level, pos, state);
		return frozen == 1 || frozen == 2 && WIPED.contains(pos);
	}

	/** 0 - стекло чистое, 1 - узор по краям, 2 - затянуло целиком */
	private static int frozen(BlockAndTintGetter level, BlockPos pos, BlockState state) {
		if (!season() || !glass(state)) {
			return 0;
		}
		boolean street = false;
		var near = new BlockPos.MutableBlockPos();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			near.setWithOffset(pos, side);
			BlockState beside = level.getBlockState(near);
			if (level.getBrightness(LightLayer.SKY, near) >= 9 && !(beside.getBlock() instanceof ShutterBlock && !beside.getValue(ShutterBlock.OPEN))) {
				street = true;
			}
		}
		return !street ? 0 : warm(level, pos) ? 1 : 2;
	}

	private static boolean fire(BlockAndTintGetter level, BlockPos pos) {
		var near = new BlockPos.MutableBlockPos();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (level.getBrightness(LightLayer.BLOCK, near.setWithOffset(pos, side)) >= WARM) {
				return true;
			}
		}
		return HeaterBlock.warms(level, pos) || FanBlock.blows(level, pos);
	}

	/** Окно греется целиком: тепло у одного стекла доходит до соседних, иначе чистые клетки чередуются с белыми */
	private static boolean warm(BlockAndTintGetter level, BlockPos pos) {
		if (fire(level, pos)) {
			return true;
		}
		if (!(level instanceof Level world)) {
			// кусок для сборки чанка Sodium использует снова и снова: по нему не понять, что тепло с прошлого раза сменилось
			return spread(level, pos);
		}
		Heat heat = HEAT.get();
		long now = world.getGameTime();
		if (heat.level.get() != level || heat.now != now) {
			HEAT.set(heat = new Heat(new WeakReference<>(level), now, new HashMap<>()));
		}
		Boolean known = heat.warm.get(pos);
		if (known == null) {
			heat.warm.put(pos.immutable(), known = spread(level, pos));
		}
		return known;
	}

	private static boolean spread(BlockAndTintGetter level, BlockPos from) {
		var seen = new HashSet<BlockPos>();
		var queue = new ArrayDeque<BlockPos>();
		seen.add(from);
		queue.add(from);
		while (!queue.isEmpty()) {
			BlockPos at = queue.poll();
			for (Direction side : Direction.values()) {
				BlockPos next = at.relative(side);
				if (Math.max(Math.abs(next.getY() - from.getY()), Math.max(Math.abs(next.getX() - from.getX()), Math.abs(next.getZ() - from.getZ()))) > WINDOW || seen.size() >= PANES || !glass(level.getBlockState(next)) || !seen.add(next)) {
					continue;
				}
				if (fire(level, next)) {
					return true;
				}
				queue.add(next);
			}
		}
		return false;
	}
}
