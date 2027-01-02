package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.hide.HideInit;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.crawl.Crawl;

/** Кто лежит под кроватью. Всё решает сервер, в тиках. Шкаф - в Wardrobes. */
public final class HomeHiding {
	private static final class Hidden {
		ServerPlayer player;
		ResourceKey<Level> dimension;
		/** изголовье */
		BlockPos pos;
		Vec3 anchor;
		Vec3 front;
		float body;
		/** Shift надо отпустить и нажать заново: под кровать заходят как раз с ним */
		boolean shiftFree;
	}

	private static final Map<UUID, Hidden> ALL = new HashMap<>();
	/** На клиенте: кто спрятан (для позы и отрисовки) */
	public static final Map<UUID, HomeNet.Hide> SEEN = new java.util.concurrent.ConcurrentHashMap<>();

	private HomeHiding() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(HomeHiding::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Hidden hidden : new ArrayList<>(ALL.values())) {
				out(hidden, true);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ALL.clear());
		// вышел посреди укрытия: сохраниться должен снаружи
		// событие приходит из сетевого потока, а список трогает только серверный
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
			Hidden hidden = ALL.get(handler.player.getUUID());
			if (hidden != null && hidden.player == handler.player) {
				out(hidden, true);
			}
		}));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			for (Hidden hidden : ALL.values()) {
				HomeNet.send(handler.player, payload(hidden));
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Hidden hidden = ALL.get(entity.getUUID());
			if (hidden != null) {
				out(hidden, false);
			}
		});

		UseBlockCallback.EVENT.register(HomeHiding::useBlock);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			// вещь в руке работает и под кроватью, вылезает только пустая рука
			if (!busy(player) || !HideInit.bare(player)) {
				return InteractionResultHolder.pass(player.getItemInHand(hand));
			}
			exit(player);
			return InteractionResultHolder.success(player.getItemInHand(hand));
		});
		// изнутри ни бить, ни трогать
		AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> busy(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> busy(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> busy(player) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private static boolean busy(Player player) {
		return player.level().isClientSide ? SEEN.containsKey(player.getUUID()) : has(player);
	}

	private static void exit(Player player) {
		if (player instanceof ServerPlayer server) {
			leave(server);
		}
	}

	private static InteractionResult useBlock(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (player.isSpectator()) {
			return InteractionResult.PASS;
		}
		if (busy(player)) {
			if (!HideInit.bare(player)) {
				// ставить блоки из-под кровати нельзя
				return player.getItemInHand(hand).getItem() instanceof net.minecraft.world.item.BlockItem ? InteractionResult.FAIL : InteractionResult.PASS;
			}
			exit(player);
			return InteractionResult.SUCCESS;
		}
		if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown()) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof BedBlock) {
			if (player instanceof ServerPlayer server) {
				crawlUnder(server, pos);
			}
			return InteractionResult.SUCCESS;
		}
		// щель только снизу: сверху Shift+ПКМ остаётся обычным
		if (state.getBlock() instanceof HatchBlock && !state.getValue(HatchBlock.OPEN) && player.getY() < pos.getY()) {
			if (!level.isClientSide) {
				HatchBlock.setAjar(level, pos, !state.getValue(HatchBlock.AJAR));
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	public static boolean has(Player player) {
		return ALL.containsKey(player.getUUID());
	}

	/** Где этот игрок окажется, выйдя; null - он не прячется */
	static Vec3 front(Player player) {
		Hiding.Spot spot = Hiding.of(player);
		return spot == null ? null : spot.front();
	}

	/** Поза укрытия на обеих сторонах: 0 - не прячется */
	public static int kind(Player player) {
		if (player.level().isClientSide) {
			HomeNet.Hide seen = SEEN.get(player.getUUID());
			return seen == null ? HomeNet.NONE : seen.kind();
		}
		return has(player) ? HomeNet.BED : HomeNet.NONE;
	}

	private static boolean occupied(Level level, BlockPos pos) {
		return ALL.values().stream().anyMatch(h -> h.pos.equals(pos) && h.dimension == level.dimension());
	}

	private static void crawlUnder(ServerPlayer player, BlockPos clicked) {
		ServerLevel level = player.serverLevel();
		BlockState state = level.getBlockState(clicked);
		if (has(player) || player.isPassenger() || !(state.getBlock() instanceof BedBlock)) {
			return;
		}
		Direction bed = state.getValue(BedBlock.FACING);
		BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? clicked : clicked.relative(bed);
		if (occupied(level, head) || !level.getBlockState(clicked.below()).isFaceSturdy(level, clicked.below(), Direction.UP)) {
			return;
		}
		// выползать с той стороны, откуда залез
		Direction side = bed.getClockWise();
		Vec3 from = player.position().subtract(Vec3.atBottomCenterOf(clicked));
		if (from.x * side.getStepX() + from.z * side.getStepZ() < 0) {
			side = side.getOpposite();
		}
		Vec3 front = outside(level, player, clicked, side);
		if (front.distanceToSqr(Vec3.atBottomCenterOf(clicked)) < .1) {
			return;     // со всех сторон глухо, выбраться будет некуда
		}
		Hidden hidden = new Hidden();
		hidden.pos = head.immutable();
		// посередине кровати: тело целиком под каркасом
		hidden.anchor = Vec3.atBottomCenterOf(head).add(Vec3.atLowerCornerOf(bed.getNormal()).scale(-.5));
		hidden.front = front;
		hidden.body = bed.toYRot();
		add(player, hidden);
		Crawl.set(player, false);
		player.setSprinting(false);
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.teleport(hidden.anchor.x, hidden.anchor.y, hidden.anchor.z, player.getYRot(), player.getXRot());
		tell(player.server, payload(hidden));
		Hiding.enter(player, new Hiding.Spot(hidden.pos, hidden.front, .5f, HomeHiding::leave));
		Noise.make(level, hidden.anchor, player, 6);
	}

	/** Свободное место рядом: сначала с нужной стороны, потом с других. Некуда - сам блок. */
	private static Vec3 outside(ServerLevel level, ServerPlayer player, BlockPos pos, Direction facing) {
		for (Direction dir : new Direction[]{facing, facing.getClockWise(), facing.getCounterClockWise(), facing.getOpposite()}) {
			Vec3 at = Vec3.atBottomCenterOf(pos.relative(dir));
			if (level.noCollision(player, EntityType.PLAYER.getDimensions().makeBoundingBox(at))) {
				return at;
			}
		}
		return Vec3.atBottomCenterOf(pos);
	}

	private static void add(ServerPlayer player, Hidden hidden) {
		hidden.player = player;
		hidden.dimension = player.level().dimension();
		ALL.put(player.getUUID(), hidden);
	}

	private static HomeNet.Hide payload(Hidden hidden) {
		return new HomeNet.Hide(hidden.player.getUUID(), HomeNet.BED, hidden.anchor, hidden.body);
	}

	public static void leave(ServerPlayer player) {
		Hidden hidden = ALL.get(player.getUUID());
		if (hidden == null) {
			return;
		}
		out(hidden, true);
		Noise.make(player.serverLevel(), hidden.front, player, 6);
	}

	/** Пока человек лежал, выход могли застроить: ищет свободное место рядом */
	private static Vec3 free(ServerPlayer player, Vec3 front) {
		var size = player.getDimensions(net.minecraft.world.entity.Pose.STANDING);
		for (int far = 0; far <= 3; far++) {
			for (int y = 0; y <= far; y++) {
				for (int x = -far; x <= far; x++) {
					for (int z = -far; z <= far; z++) {
						Vec3 at = front.add(x, y, z);
						if (Math.max(Math.abs(x), Math.abs(z)) + y >= far && player.serverLevel().noCollision(player, size.makeBoundingBox(at).deflate(.02))) {
							return at;
						}
					}
				}
			}
		}
		return front;
	}

	/** Снять укрытие; move - выставить наружу */
	private static void out(Hidden hidden, boolean move) {
		ServerPlayer player = hidden.player;
		ALL.remove(player.getUUID());
		Hiding.leave(player);
		if (move) {
			Vec3 to = free(player, hidden.front);
			player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot());
		}
		tell(player.server, new HomeNet.Hide(player.getUUID(), HomeNet.NONE, Vec3.ZERO, 0));
	}

	private static void tell(MinecraftServer server, HomeNet.Hide hide) {
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			HomeNet.send(other, hide);
		}
	}

	private static void tick(MinecraftServer server) {
		for (Hidden hidden : new ArrayList<>(ALL.values())) {
			tick(server, hidden);
		}
	}

	private static void tick(MinecraftServer server, Hidden hidden) {
		ServerPlayer player = hidden.player;
		ServerLevel level = server.getLevel(hidden.dimension);
		if (server.getPlayerList().getPlayer(player.getUUID()) != player || !player.isAlive() || player.isSpectator()) {
			out(hidden, false);
			return;
		}
		if (!(level.getBlockState(hidden.pos).getBlock() instanceof BedBlock)) {
			out(hidden, false);     // кровать сломали: остаётся где был
			return;
		}
		double drift = player.position().distanceToSqr(hidden.anchor);
		if (player.level() != level || drift > 1.5 * 1.5) {
			out(hidden, false);     // телепортировали: не тащим обратно
			return;
		}
		if (drift > .1 * .1) {
			player.connection.teleport(hidden.anchor.x, hidden.anchor.y, hidden.anchor.z, player.getYRot(), player.getXRot());
		}
		Crawl.set(player, false);
		if (!player.isShiftKeyDown()) {
			hidden.shiftFree = true;
		} else if (hidden.shiftFree) {
			leave(player);
		}
	}
}
