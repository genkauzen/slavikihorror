package ru.slaviki.horror.home;

import static net.minecraft.commands.Commands.literal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.intruder.Intruder;

/** Прячется тот, кто физически стоит в шкафу с прикрытыми дверцами. Плюс шкала шума для проверки. */
public final class Wardrobes {
	/** Во сколько раз шкаф глушит голос и шорохи */
	public static final float MUFFLE = .65f;

	private static final Map<UUID, ServerPlayer> HIDDEN = new HashMap<>();
	/** Кто сам выключил шкалу шума командой /slaviki noise off */
	private static final Set<UUID> METER_OFF = new HashSet<>();

	private Wardrobes() {
	}

	static void init() {
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			var state = level.getBlockState(hit.getBlockPos());
			if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && state.getBlock() instanceof WardrobeBlock
					&& level.getBlockEntity(WardrobeBlock.controller(hit.getBlockPos(), state)) instanceof WardrobeEntity wardrobe
					&& wardrobe.storage(player, hit)) return net.minecraft.world.InteractionResult.sidedSuccess(level.isClientSide);
			return net.minecraft.world.InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Wardrobes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HIDDEN.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> dispatcher.register(literal("slaviki")
				.then(literal("noise")
						.then(literal("on").executes(c -> meter(c.getSource().getPlayerOrException(), true)))
						.then(literal("off").executes(c -> meter(c.getSource().getPlayerOrException(), false))))));
	}

	private static int meter(ServerPlayer player, boolean on) {
		if (on) {
			METER_OFF.remove(player.getUUID());
		} else {
			METER_OFF.add(player.getUUID());
		}
		player.sendSystemMessage(Component.literal("[Шкала шума] " + (on ? "включена" : "выключена")));
		return 1;
	}

	/** Шкала шума включена для всех игроков, кроме тех, кто сам выключил её командой */
	public static boolean metered(Player player) {
		return !METER_OFF.contains(player.getUUID());
	}

	/** Свой шум спрятанного сейчас, в блоках */
	public static double loudness(Player player) {
		return Din.raw(player) * MUFFLE;
	}

	/** Шкаф, внутри которого стоит игрок, или null */
	public static WardrobeEntity around(Player player) {
		Level level = player.level();
		BlockPos pos = BlockPos.containing(player.position().add(0, .5, 0));
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof WardrobeBlock)
				|| !(level.getBlockEntity(WardrobeBlock.controller(pos, state)) instanceof WardrobeEntity wardrobe)) {
			return null;
		}
		return WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(), player.position()) ? wardrobe : null;
	}

	public static boolean held(ServerPlayer player) {
		var wardrobe = around(player);
		return wardrobe != null && wardrobe.held(player);
	}

	private static void tick(MinecraftServer server) {
		List<ServerPlayer> players = server.getPlayerList().getPlayers();
		for (var it = HIDDEN.entrySet().iterator(); it.hasNext(); ) {
			var entry = it.next();
			ServerPlayer player = entry.getValue();
			if (server.getPlayerList().getPlayer(entry.getKey()) != player) {
				Hiding.leave(player);       // вышел из игры или возродился
				it.remove();
			}
		}
		for (ServerPlayer player : players) {
			WardrobeEntity wardrobe = player.isAlive() && !player.isSpectator() && !player.isPassenger() ? around(player) : null;
			if (wardrobe != null && wardrobe.hides()) {
				hide(player, wardrobe);
			} else if (HIDDEN.remove(player.getUUID()) != null) {
				Hiding.leave(player);
			}
		}
	}

	private static void hide(ServerPlayer player, WardrobeEntity wardrobe) {
		Hiding.Spot spot = Hiding.of(player);
		BlockPos base = wardrobe.getBlockPos();
		if (spot != null && spot.block().equals(base)) {
			HIDDEN.put(player.getUUID(), player);
			return;
		}
		ServerLevel level = player.serverLevel();
		Hiding.enter(player, new Hiding.Spot(base, front(level, player, base, wardrobe.facing()), MUFFLE, p -> expel(p, base)));
		HIDDEN.put(player.getUUID(), player);
	}

	/** Свободное место перед дверцами, иначе сбоку */
	private static Vec3 front(ServerLevel level, ServerPlayer player, BlockPos base, Direction facing) {
		double[][] places = {{1, -.6}, {.5, -.6}, {1.5, -.6}, {1, -1.2}, {-.5, .5}, {2.5, .5}, {1, 1.5}};
		for (double[] place : places) {
			Vec3 at = WardrobeSpace.world(base, facing, new Vec3(place[0], 0, place[1]));
			if (level.noCollision(player, EntityType.PLAYER.getDimensions().makeBoundingBox(at))) {
				return at;
			}
		}
		return WardrobeSpace.world(base, facing, new Vec3(1, 0, -.6));
	}

	/** Intruder вытаскивает: дверцы рывком настежь, человека наружу */
	private static void expel(ServerPlayer player, BlockPos base) {
		HIDDEN.remove(player.getUUID());
		ServerLevel level = player.serverLevel();
		if (level.getBlockEntity(base) instanceof WardrobeEntity wardrobe) {
			Vec3 front = front(level, player, base, wardrobe.facing());
			wardrobe.burst();
			player.connection.teleport(front.x, front.y, front.z, wardrobe.facing().toYRot(), 0);
		}
	}

	/** Кто сейчас спрятан в шкафах */
	public static List<UUID> hidden() {
		return new ArrayList<>(HIDDEN.keySet());
	}
}
