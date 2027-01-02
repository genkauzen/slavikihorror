package ru.slaviki.horror.intruder;

import java.util.Set;

import net.minecraft.util.RandomSource;

/**
 * Чем он занят этой ночью. Ночи непохожи: одну только смотрит из леса, другую ходит вокруг дома, третью охотится.
 * Чем дольше знает людей, тем реже отдыхает.
 */
public enum Evening {
	/** Почти не показывается. После страшной ночи тишина пугает сама. */
	QUIET(Set.of(ChoreAct.ID)),
	/** Смотрит и идёт следом */
	WATCH(Set.of(PeekAct.ID, StareAct.ID, FollowAct.ID, DashAct.ID, ScarecrowAct.ID, FlashAct.ID, TrailAct.ID, SnowAct.ID, SantaAct.ID, TallyAct.ID, EchoAct.ID, MirrorAct.ID, InspectAct.ID, FourthAct.ID, ChoreAct.ID,
			HitchAct.ID, TrackAct.ID, DriftAct.ID, WindowsAct.ID, WarmAct.ID)),
	/** Проверяет дом: окна, крыша, лестница, свет */
	HOUSE(Set.of(ProwlAct.ID, KnockAct.ID, RoofAct.ID, StairsAct.ID, GalleryAct.ID, LurkAct.ID, PowerAct.ID, SmashAct.ID, FootAct.ID, SnuffAct.ID, DoorAct.ID, RimeAct.ID, GarlandAct.ID, GuestAct.ID, MirrorAct.ID, ClosetAct.ID,
			CarolAct.ID, ChalkAct.ID, WarmAct.ID)),
	/** Разделяет людей: голоса, приманка, третий за спиной */
	FRIENDS(Set.of(MimicAct.ID, DoubleAct.ID, Trial.ID, BehindAct.ID, LureAct.ID, CampAct.ID, BetweenAct.ID, FourthAct.ID, SpeakerAct.ID, PassengerAct.ID, KeyAct.ID)),
	/** Охотится */
	HUNT(Set.of(HuntAct.ID, DropAct.ID, LureAct.ID, FlashAct.ID, BlockadeAct.ID, PassengerAct.ID));

	/** Нападения. В тихую ночь и в ночь, когда он только смотрит, их нет: ни сразу, ни продолжением другой сцены */
	private static final Set<String> ATTACKS = Set.of(HuntAct.ID, DropAct.ID, BurstAct.ID, DecoyAct.ID);

	static boolean attacks(String trick) {
		return ATTACKS.contains(trick);
	}

	/** Ночь без нападений */
	boolean peaceful() {
		return this == QUIET || this == WATCH;
	}

	/** Доли по фазам: тихая, смотрит, дом, разделяет, охота. Смерть теперь настоящая, поэтому и поздней ночью охота не каждый раз */
	private static final int[][] SHARES = {
			{ 60, 40, 0, 0, 0 },
			{ 20, 32, 26, 22, 0 },
			{ 12, 24, 32, 32, 0 },
			{ 8, 15, 26, 25, 26 },
			{ 4, 8, 22, 20, 46 } };

	private final Set<String> tricks;

	Evening(Set<String> tricks) {
		this.tricks = tricks;
	}

	/** Во сколько раз охотнее берётся за этот трюк сегодня */
	float taste(String trick) {
		if (peaceful() && attacks(trick)) {
			return 0;       // в тихую ночь не нападает: спокойный эфир и верное «это не ты» должны чего-то стоить
		}
		return this == QUIET ? trick.equals(ChoreAct.ID) ? 1.6f : .25f : tricks.contains(trick) ? 2.4f : .6f;
	}

	boolean has(String trick) {
		return tricks.contains(trick);
	}

	/** Трюк, который разводит людей: им он берётся за большую компанию */
	static boolean divides(String trick) {
		return FRIENDS.tricks.contains(trick) || trick.equals(PowerAct.ID);
	}

	static Evening pick(int phase, Evening last, RandomSource random) {
		return pick(phase, last, random, 1);
	}

	static Evening pick(int phase, Evening last, RandomSource random, float appetite) {
		int[] shares = SHARES[Math.min(phase, SHARES.length - 1)];
		Evening next = roll(shares, appetite, random);
		// одинаковые ночи подряд редки, кроме охоты, а двух тихих подряд не бывает вовсе
		for (int i = 0; i < 8 && next == last && next != HUNT && (next == QUIET || i == 0); i++) {
			next = roll(shares, appetite, random);
		}
		return next == QUIET && last == QUIET ? WATCH : next;
	}

	private static Evening roll(int[] shares, float appetite, RandomSource random) {
		int[] weighted = shares.clone();
		weighted[HUNT.ordinal()] = Math.round(weighted[HUNT.ordinal()] * appetite);
		int total = java.util.Arrays.stream(weighted).sum();
		int roll = random.nextInt(total);
		for (Evening evening : values()) {
			roll -= weighted[evening.ordinal()];
			if (roll < 0) {
				return evening;
			}
		}
		return WATCH;
	}
}
