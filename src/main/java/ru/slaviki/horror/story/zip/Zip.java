package ru.slaviki.horror.story.zip;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.AABB;
import ru.slaviki.horror.api.Noise;

/** Канатный спуск: кто садится и почему никто не разбивается */
public final class Zip {
	/** Сошедшие с ролика: пока не постоят на земле, падение им не вредит. Значение - сколько тиков уже стоят, меньше нуля - ещё в воздухе */
	private static final Map<UUID, Integer> SOFT = new HashMap<>();
	private static final int STOOD = 5;

	private Zip() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player
				&& (source.is(DamageTypeTags.IS_FALL) && soft(player) || source.is(DamageTypes.IN_WALL) && player.getVehicle() instanceof ZipRoller)));
		ServerTickEvents.END_SERVER_TICK.register(server -> SOFT.entrySet().removeIf(entry -> {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || player.isDeadOrDying()) {
				return true;
			}
			boolean down = player.onGround() || player.isInWater() || player.onClimbable();
			entry.setValue(down ? entry.getValue() + 1 : 0);
			return entry.getValue() > STOOD;
		}));
		// вышел из игры, пока падал: вернувшись, долетит плавно
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer player = handler.player;
			if (soft(player) && !player.onGround()) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false, false));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SOFT.clear());
	}

	static void soften(ServerPlayer player) {
		player.resetFallDistance();
		SOFT.put(player.getUUID(), 0);
	}

	/** Падение с ролика не бьёт и не роняет */
	public static boolean soft(ServerPlayer player) {
		return SOFT.containsKey(player.getUUID());
	}

	/** top - верхняя половина опоры. false - не поехал */
	public static boolean ride(ServerLevel level, BlockPos top, ServerPlayer player) {
		// присевший тут же спрыгнул бы с мостика
		if (player.isShiftKeyDown() || player.isPassenger() || player.isSpectator() || !(level.getBlockEntity(top) instanceof ZipPost post)) {
			return false;
		}
		BlockPos to = post.to();
		if (to == null || !ZipPost.stands(level, to)) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.zip.none"), true);
			return false;
		}
		// первый ещё не отъехал от опоры
		if (!level.getEntitiesOfClass(ZipRoller.class, new AABB(top).inflate(4), one -> one.from().equals(top) && one.travel() < ZipRoller.START + ZipRoller.GAP).isEmpty()) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.zip.wait"), true);
			return false;
		}
		ZipRoller roller = ZipRoller.on(level, top, to);
		if (!level.addFreshEntity(roller) || !player.startRiding(roller)) {
			roller.discard();
			return false;
		}
		level.playSound(null, top, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, .9f);
		Noise.make(level, top.getCenter(), player, 16);
		return true;
	}
}
