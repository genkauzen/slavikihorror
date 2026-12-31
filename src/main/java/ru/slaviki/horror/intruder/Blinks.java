package ru.slaviki.horror.intruder;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.gear.Flashlight;

/**
 * Условный знак фонариком: мигни другу, и он мигнёт столько же. Двойник тоже отвечает, но всегда на один раз больше.
 * Отвечает, только если у него в руке фонарик: чужих вещей он себе не придумывает.
 */
final class Blinks {
	/** Дольше между вспышками - знак кончился. Одна вспышка - просто включил свет */
	private static final int GAP = 26, LEAST = 2, MOST = 5;
	/** Дальше чужой луч не разобрать */
	private static final double FAR = 64;
	private static final int BEAT = 7;

	private static final class Count {
		boolean lit;
		int flashes;
		long last;
	}

	private static final Map<ServerPlayer, Count> COUNTS = new WeakHashMap<>();
	private static Intruder who;
	private static int left, wait;

	private Blinks() {
	}

	/** Раз в тик от режиссёра */
	static void tick(ServerLevel level, Intruder body, Act act) {
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			int said = said(COUNTS.computeIfAbsent(player, p -> new Count()), !player.isSpectator() && Flicker.lit(player), now);
			if (said >= LEAST && left == 0 && body != null && (act instanceof DoubleAct || act instanceof MimicAct) && body.masked() && hand(body) != null
					&& body.distanceTo(player) < FAR && Sight.clear(level, body.eyes(), player.getEyePosition())) {
				who = body;
				left = (Math.min(said, MOST) + 1) * 2;
				wait = 24 + body.getRandom().nextInt(16);
			}
		}
		if (left > 0) {
			answer(body);
		}
	}

	/** Сколько раз мигнули; 0 - ещё мигают или молчат */
	private static int said(Count count, boolean lit, long now) {
		if (lit != count.lit) {
			count.lit = lit;
			count.flashes += lit ? 1 : 0;
			count.last = now;
		} else if (count.flashes > 0 && now - count.last > GAP) {
			int said = count.flashes;
			count.flashes = 0;
			return said;
		}
		return 0;
	}

	private static InteractionHand hand(Intruder body) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (body.getItemInHand(hand).is(Flashlight.ITEM)) {
				return hand;
			}
		}
		return null;
	}

	private static void answer(Intruder body) {
		InteractionHand hand = body == null || body != who || !body.masked() ? null : hand(body);
		if (hand == null) {
			left = 0;
			who = null;
			return;
		}
		if (--wait > 0) {
			return;
		}
		wait = BEAT;
		left--;
		ItemStack lamp = body.getItemInHand(hand).copy();
		boolean on = !Flashlight.on(lamp);      // щелчков чётное число: горел - горит и дальше
		lamp.set(Flashlight.ON, on);
		body.setItemInHand(hand, lamp);
		body.level().playSound(null, body, SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, .35f, on ? 1.7f : 1.45f);
	}
}
