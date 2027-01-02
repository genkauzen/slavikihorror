package ru.slaviki.horror.api;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Кто где спрятался. Укрытие делает мебель, Intruder о нём знает только то, что увидел или услышал. Состояние серверное. */
public final class Hiding {
	/**
	 * block - блок укрытия, front - точка снаружи перед ним (здесь встанет Intruder), muffle - во сколько раз глушит шум (0..1).
	 * expel вызывается, когда Intruder вытащил человека: блок открывается и выпускает его в front.
	 */
	public record Spot(BlockPos block, Vec3 front, float muffle, java.util.function.Consumer<ServerPlayer> expel) {
	}

	private static final Map<UUID, Spot> HIDDEN = new ConcurrentHashMap<>();

	private static java.util.function.BiConsumer<ServerPlayer, Spot> entered = (p, s) -> {};

	public static void onEnter(java.util.function.BiConsumer<ServerPlayer, Spot> listener) {
		entered = listener;
	}

	public static float cold(Player player) {
		return ru.slaviki.horror.hide.HideInit.pose(player) == ru.slaviki.horror.hide.HideInit.SNOW ? 3 : 1;
	}

	public static boolean holdingBreath(Player player) {
		return ru.slaviki.horror.hide.HideInit.holding(player);
	}

	private Hiding() {
	}

	public static void enter(ServerPlayer player, Spot spot) {
		if (HIDDEN.put(player.getUUID(), spot) == null) entered.accept(player, spot);
	}

	public static void leave(ServerPlayer player) {
		HIDDEN.remove(player.getUUID());
	}

	/** null - не прячется */
	public static Spot of(Player player) {
		return HIDDEN.get(player.getUUID());
	}

	public static void expel(ServerPlayer player) {
		Spot spot = HIDDEN.remove(player.getUUID());
		if (spot != null) {
			spot.expel.accept(player);
		}
	}

	/** Есть ли кто-то в этом блоке */
	public static boolean occupied(Level level, BlockPos block) {
		return HIDDEN.entrySet().stream().anyMatch(e -> e.getValue().block.equals(block) && level.getPlayerByUUID(e.getKey()) != null);
	}

	public static void clear() {
		HIDDEN.clear();
	}
}
