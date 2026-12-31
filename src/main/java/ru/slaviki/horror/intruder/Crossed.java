package ru.slaviki.horror.intruder;

import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.night.Night;

/**
 * «Вычеркнут»: друзья ошиблись и обвинили живого. До рассвета над ним нет имени, а он видит Intruder под любым лицом.
 * Награды тут нет, и тело помнит его первым. Снять может только тот, кто обвинял: протянуть еду.
 */
public final class Crossed {
	/** Правду видит не чаще раза в столько дней: иначе своего обвиняли бы нарочно */
	private static final int TRUTH = 3;
	private static final double SIGHT = 32;

	private Crossed() {
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer friend) || !(entity instanceof ServerPlayer crossed) || player.isSpectator() || hit != null) {
				return InteractionResult.PASS;
			}
			return feed(friend, crossed, player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	private static long today(ServerLevel level) {
		return Night.day(level.getServer().overworld().getDayTime());
	}

	static boolean is(ServerPlayer player) {
		return Memory.of(player.serverLevel()).person(player).crossed == today(player.serverLevel());
	}

	/** Он сегодня видит сквозь лица */
	static boolean sees(ServerLevel level, ServerPlayer player) {
		Memory.Person person = Memory.of(level).person(player);
		return is(player) && person.truth == today(level);
	}

	/** Сегодня уже обвинил невиновного: больше его слово не считается */
	static boolean erred(ServerPlayer player) {
		return Memory.of(player.serverLevel()).person(player).erred == today(player.serverLevel());
	}

	static void mark(ServerLevel level, ServerPlayer player, Set<UUID> accusers) {
		Memory memory = Memory.of(level);
		Memory.Person person = memory.person(player);
		long day = today(level);
		person.crossed = day;
		person.accusers.clear();
		person.accusers.addAll(accusers);
		if (day - person.truth >= TRUTH) {
			person.truth = day;
		}
		for (UUID id : accusers) {
			memory.person(id).erred = day;
		}
		memory.setDirty();
		show(level, player);
	}

	/** true - обвинитель протянул еду, и человека снова узнают */
	static boolean feed(ServerPlayer friend, ServerPlayer crossed, ItemStack food) {
		FoodProperties meal = food.get(DataComponents.FOOD);
		Memory memory = Memory.of(friend.serverLevel());
		Memory.Person person = memory.person(crossed);
		if (meal == null || !is(crossed) || !person.accusers.contains(friend.getUUID())) {
			return false;
		}
		crossed.getFoodData().eat(meal);
		if (!friend.getAbilities().instabuild) {
			food.shrink(1);
		}
		person.crossed = -1;
		memory.setDirty();
		friend.serverLevel().playSound(null, crossed.getX(), crossed.getY(), crossed.getZ(), SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, .7f, 1);
		friend.serverLevel().players().forEach(p -> {
			Veils.lift(p, Veils.Kind.NAMELESS, crossed);
			if (p == crossed && body() != null) {
				Veils.lift(p, Veils.Kind.TRUE, body());
			}
		});
		return true;
	}

	private static Intruder body() {
		return Director.current() == null ? null : Director.current().body();
	}

	/** Видения короткие, поэтому продлеваются: так после входа и выхода не остаётся лишнего */
	static void tick(ServerLevel level) {
		if (level.getGameTime() % 30 == 0) {
			level.players().stream().filter(p -> p.isAlive() && is(p)).forEach(p -> show(level, p));
		}
	}

	private static void show(ServerLevel level, ServerPlayer crossed) {
		for (ServerPlayer player : level.players()) {
			if (player != crossed) {
				Veils.show(player, Veils.Kind.NAMELESS, crossed, 70);
			}
		}
		Intruder body = body();
		if (body != null && body.mimic() != null && body.distanceTo(crossed) < SIGHT && sees(level, crossed)) {
			Veils.show(crossed, Veils.Kind.TRUE, body, 70);
		}
	}
}
