package ru.slaviki.horror.intruder;

import net.minecraft.util.Mth;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.night.Night;

/** Что он выучил о людях. Лежит в мире и работает с первого дня, даже когда его самого нет рядом. */
public final class Memory extends SavedData {
	/** Как часто запоминаем, где кто */
	static final int SAMPLE = 100;
	private static final int MAX_CELLS = 3000;

	public static final class Person {
		long hideNight = -1;
		int once, twice, fireTicks;
		BlockPos fire;
		boolean pulled;

		void resetNight(ServerLevel level) {
			long today = Night.day(level.getDayTime() - 12000);
			if (hideNight == today) return;
			hideNight = today;
			once = twice = 0;
			pulled = false;
		}

		boolean prefers(int kind) {
			return kind > 0 && (twice & (1 << kind)) != 0;
		}

		/** Участок 16x16x16 -> сколько раз видели там, отдельно днём и ночью */
		final Long2IntOpenHashMap day = new Long2IntOpenHashMap();
		final Long2IntOpenHashMap night = new Long2IntOpenHashMap();
		/** Чем его от этого человека отвадили: трюк -> тик мира. Три дня он обходит это стороной, потом пробует снова */
		final Map<String, Long> foiled = new HashMap<>();
		private static final float AVOIDS = .15f;
		private static final int FORGIVES = 24000 * 3;

		/** 1 - ничему не научили, меньше - помнит отпор */
		float nerve(String trick, long now) {
			Long at = foiled.get(trick);
			return at == null ? 1 : Mth.clamp(AVOIDS + (1 - AVOIDS) * (now - at) / FORGIVES, AVOIDS, 1);
		}

		/** Последняя точка в самом обжитом ночном участке, если кровати нет */
		BlockPos den;
		/** 0 - спокоен, 1 - хватит с него */
		float tension;
		long lastScene = Long.MIN_VALUE / 2;
		/** Когда ему в последний раз кричали в лицо. Не сохраняется: после перезахода можно снова */
		long screamedAt = Long.MIN_VALUE / 2;
		/** Уже ранил и отпустил: второго раза за игру не будет */
		boolean pardoned;
		/** До какого тика мира с него капает кровь */
		long bleedsUntil;
		/** Как убил его в прошлый раз: одинаково подряд не убивает */
		String end = "";
		/** Сколько раз он находил этого человека в укрытии или видел, как тот оттуда вылезает: чем чаще, тем охотнее проверяет шкафы */
		int nooks;
		/** Где именно находил: место -> сколько раз. Знакомую дверцу проверяет первой и стоит у неё дольше */
		final Long2IntOpenHashMap spots = new Long2IntOpenHashMap();
		/** В какой час ночи выходит из дома и сколько раз. 12 часов по тысяче тиков */
		final int[] outs = new int[12];
		private boolean home;

		/** Нашёл его здесь или видел, как он отсюда вылез */
		void hid(BlockPos where) {
			nooks = Math.min(6, nooks + 1);
			spots.addTo(where.asLong(), 1);
		}

		/** Сколько раз прятался в этом месте; шкаф в два блока - одно место */
		int hides(BlockPos where) {
			return spots.long2IntEntrySet().stream().filter(one -> BlockPos.of(one.getLongKey()).distManhattan(where) <= 1).mapToInt(Long2IntOpenHashMap.Entry::getIntValue).sum();
		}

		/** Вышел за порог ночью: далеко от кровати или вниз с вышки */
		void steps(BlockPos bed, BlockPos at, long dayTime) {
			boolean in = bed.distManhattan(new BlockPos(at.getX(), bed.getY(), at.getZ())) < 14 && Math.abs(at.getY() - bed.getY()) < 6;
			if (home && !in && hour(dayTime) >= 0) {
				outs[hour(dayTime)]++;
			}
			home = in;
		}

		private static int hour(long dayTime) {
			long at = dayTime % 24000 - 12000;
			return at < 0 ? -1 : (int) (at / 1000);
		}

		/** Ждать ли его снаружи сейчас или через час, 0..1. Пока видел меньше трёх раз, не гадает */
		float due(long dayTime) {
			int hour = hour(dayTime), all = java.util.Arrays.stream(outs).sum();
			return hour < 0 || all < 3 ? 0 : (outs[hour] + (hour < 11 ? outs[hour + 1] : 0)) / (float) all;
		}

		/** Сколько раз этот человек раскрывал его под чужим лицом, 0..4: с таким он осторожнее и ждёт дольше */
		int sharp;

		void sharper() {
			sharp = Math.min(4, sharp + 1);
		}
		/** Дни (Night.day): вычеркнут друзьями, видит правду, сам обвинил невиновного */
		long crossed = -1, truth = -10, erred = -1;
		/** Кто его вычеркнул: только они могут это снять */
		final java.util.Set<UUID> accusers = new java.util.HashSet<>();
		/** Как человек двигается: по этому его изображает двойник */
		final Habits.Manner manner = new Habits.Manner();

		/** Откуда куда обычно идёт: участок -> следующие участки и сколько раз */
		final Map<Long, Long2IntOpenHashMap> paths = new HashMap<>();
		private long lastCell = Long.MIN_VALUE;
		/** Портрет, 0..1: часто ли озирается, идёт ли на звук */
		float paranoia = .3f;
		float curiosity = .4f;
		/** Идёт ли на него, когда видит, доля времени рядом с друзьями и доля времени в голосе */
		float boldness = .3f, company = .3f, chatter = .1f;

		/** Есть ли у него дорога, которой он ходит снова и снова */
		boolean road() {
			return paths.values().stream().mapToInt(next -> next.values().intStream().max().orElse(0)).filter(n -> n >= 3).limit(3).count() == 3;
		}

		/** Стоит ли он сейчас на такой дороге */
		boolean onRoad(BlockPos at) {
			Long2IntOpenHashMap next = paths.get(SectionPos.asLong(at));
			return next != null && next.values().intStream().anyMatch(n -> n >= 3);
		}
		private float lastYaw;
		/** Когда в его доме последний раз видел свет и слышал его самого; только на этот запуск */
		long litAt = Long.MIN_VALUE / 2, loudAt = Long.MIN_VALUE / 2;
		/** Трюк -> {сумма испуга, сколько раз}: что на этого человека действует */
		final Map<String, float[]> learned = new HashMap<>();

		/** Куда он, скорее всего, пойдёт. Смешивает привычку и то, куда движется сейчас. */
		Vec3 heading(ServerPlayer player) {
			Vec3 now = player.getKnownMovement().multiply(1, 0, 1);
			return heading(player.position(), now.lengthSqr() < .002 ? Vec3.directionFromRotation(0, player.getYRot()).scale(.5) : now.normalize());
		}

		/** То же, но по тому, где его видели в последний раз и куда он тогда бежал */
		Vec3 heading(Vec3 from, Vec3 moved) {
			Vec3 now = moved;
			Long2IntOpenHashMap next = paths.get(SectionPos.asLong(BlockPos.containing(from)));
			if (next != null) {
				Vec3 habit = Vec3.ZERO;
				int sum = 0;
				for (var entry : next.long2IntEntrySet()) {
					Vec3 to = Vec3.atCenterOf(SectionPos.of(entry.getLongKey()).center()).subtract(from).multiply(1, 0, 1);
					habit = habit.add(to.normalize().scale(entry.getIntValue()));
					sum += entry.getIntValue();
				}
				if (sum > 2) {
					now = now.add(habit.scale(1.2 / sum));
				}
			}
			return now.lengthSqr() < .001 ? new Vec3(1, 0, 0) : now.normalize();
		}

		private void walk(long cell) {
			if (lastCell != Long.MIN_VALUE && lastCell != cell && paths.size() < 2000) {
				paths.computeIfAbsent(lastCell, k -> new Long2IntOpenHashMap()).addTo(cell, 1);
			}
			lastCell = cell;
		}

		/** Насколько трюк обещает испугать именно его. Разброс большой, пока опыта мало: пробует новое. */
		float promise(String trick, net.minecraft.util.RandomSource random) {
			float[] known = learned.getOrDefault(trick, new float[2]);
			float mean = (known[0] + .5f) / (known[1] + 1);
			return Math.max(.08f, mean + (float) random.nextGaussian() * .35f / (float) Math.sqrt(known[1] + 1)) * 2;
		}

		void learn(String trick, float reaction) {
			float[] known = learned.computeIfAbsent(trick, k -> new float[2]);
			// старый опыт тускнеет: люди привыкают
			known[0] = known[0] * .85f + reaction;
			known[1] = known[1] * .85f + 1;
		}

		/** Раз в полсекунды: резко ли обернулся */
		float glance(ServerPlayer player) {
			float turn = Math.abs(net.minecraft.util.Mth.wrapDegrees(player.getYRot() - lastYaw));
			lastYaw = player.getYRot();
			paranoia += ((turn > 100 ? 1 : 0) - paranoia) * .004f;
			return turn;
		}

		/** Трюк -> время мира, когда этот человек видел его в последний раз */
		final Map<String, Long> shown = new HashMap<>();
		/** Когда в последний раз слышал удар «увидел его»; в мир не пишется */
		long stung = -20 * 60 * 60;
	}

	private final Map<UUID, Person> people = new HashMap<>();

	java.util.Collection<Person> people() {
		return people.values();
	}

	/** Все, кого он когда-либо видел, и те, кто сейчас не в игре */
	java.util.Set<UUID> known() {
		return java.util.Set.copyOf(people.keySet());
	}

	/** День, до которого уже забывал */
	private long fadedOn = -1;

	/**
	 * Раз в день выученное понемногу стирается: дорога, которой перестали ходить, через несколько дней уже не дорога,
	 * шкафы он снова проверяет реже, а в пальто на палке опять может поверить.
	 */
	void fade(long day) {
		if (fadedOn < 0 || day < fadedOn) {
			fadedOn = day;
		}
		for (; fadedOn < day; fadedOn++) {
			for (Person person : people.values()) {
				person.paths.values().removeIf(next -> {
					next.replaceAll((cell, n) -> n - Math.max(1, n / 5));
					next.values().removeIf((int n) -> n <= 0);
					return next.isEmpty();
				});
				if (fadedOn % 2 == 0) {
					person.nooks = Math.max(0, person.nooks - 1);
					person.spots.replaceAll((spot, n) -> n - 1);
					person.spots.values().removeIf((int n) -> n <= 0);
					java.util.Arrays.setAll(person.outs, hour -> person.outs[hour] * 4 / 5);
				}
			}
			if (fadedOn % 4 == 0) {
				decoys = Math.max(0, decoys - 1);
			}
			setDirty();
		}
	}

	long observed;
	private long chapterDay;
	long hushUntil;

	boolean firstDay(ServerLevel level) {
		long day = Night.day(level.getDayTime());
		if (chapterDay == 0 && ru.slaviki.horror.two.Chapter.of(level.getServer()).begun()) {
			chapterDay = day;
			setDirty();
		}
		return chapterDay != 0 && day == chapterDay;
	}

	static void entered(ServerPlayer player, ru.slaviki.horror.api.Hiding.Spot spot) {
		ServerLevel level = player.serverLevel();
		if (Night.daylight(level.getDayTime()) >= .5f) return;
		Memory memory = of(level);
		Person person = memory.person(player);
		person.resetNight(level);
		int kind = ru.slaviki.horror.hide.HideInit.pose(player);
		if (kind == 0) kind = shelter(level, spot.block());
		if (kind == 0) return;
		int bit = 1 << kind;
		person.twice |= person.once & bit;
		person.once |= bit;
		memory.setDirty();
	}

	static int shelter(ServerLevel level, BlockPos pos) {
		var state = level.getBlockState(pos);
		if (state.getBlock() instanceof ru.slaviki.horror.home.WardrobeBlock) return 8;
		if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock) return 9;
		return ru.slaviki.horror.hide.HideInit.kind(level, pos);
	}
	/** Замысел: чего он добивается в эти дни и от кого */
	final Plot.Scheme scheme = new Plot.Scheme();
	/** Чего он хочет сегодня вечером и что уже сыграл */
	final Intent.Story story = new Intent.Story();
	/** Когда люди в последний раз видели чучело или Снежного: тик мира. И сколько раз купился на обманку */
	long dollAt = Long.MIN_VALUE / 2;
	int decoys;
	/** Последние нападения: true - убил. Больше трёх не помнит. */
	private final java.util.ArrayDeque<Boolean> attacks = new java.util.ArrayDeque<>();
	long calmUntil;
	/** Чем он занят в ночь eveningOf (номер дня) */
	private Evening evening = Evening.QUIET;
	private long eveningOf = -1;

	/** Настроение на эту ночь; решает один раз в день и помнит после перезахода */
	public Evening evening(ServerLevel level) {
		long day = Night.day(level.getDayTime());
		if (day != eveningOf) {
			evening = Evening.pick(calm(level) ? Math.min(2, phase(level)) : phase(level), evening, level.random);
			eveningOf = day;
			setDirty();
		}
		return evening;
	}

	/** Рассердили или обманули: сегодня придёт */
	public void provoke(ServerLevel level, Evening what) {
		evening = what;
		eveningOf = Night.day(level.getDayTime());
		if (what == Evening.HUNT) {
			calmUntil = 0;
		}
		setDirty();
	}
	/** Раньше этого тика камер не трогает */
	long smashAt;
	/** Раньше этого тика деталей из машин не вынимает */
	long pluckAt;
	/** Изгнан до этого тика мира; 0 - не изгнан */
	private long banished;
	/** Сколько «дней» забыл после изгнания */
	private float forgot;

	/** Последняя ночь выиграна: несколько дней его нет, а потом всё начинается с намёков */
	void banish(ServerLevel level) {
		banished = level.getGameTime() + 20 * 60 * 15 + level.random.nextInt(20 * 60 * 10);
		remembers(level);
		attacks.clear();
		setDirty();
	}

	/** Столько «дней» он помнит и после изгнания: возвращается тем же охотником, а не незнакомцем, который неделю только намекает */
	private static final float KEEPS = 11;
	/** 0 - мир, где изгоняли по-старому: на 3-5 дней и с полной потерей памяти */
	private int exile = 1;

	private void remembers(ServerLevel level) {
		forgot = 0;
		forgot = Math.max(0, knowledge(level) - KEEPS);
	}

	/** Мир, где его уже прогнали до 1.5.4: срок сокращается до трёх минут, память возвращается. Один раз */
	void pardonExile(ServerLevel level) {
		if (exile > 0) {
			return;
		}
		exile = 1;
		setDirty();
		if (forgot <= 0 && banished <= 0) {
			return;
		}
		if (banished > 0) {
			banished = Math.min(banished, level.getGameTime() + 20 * 60 * 3);
		}
		remembers(level);
		org.slf4j.LoggerFactory.getLogger(Memory.class).info("Изгнание по-новому: вернётся через {} с, фаза {}", Math.max(0, banished - level.getGameTime()) / 20, phase(level));
	}

	/** Сколько он уже медлит после срока: постучать бывает и некуда */
	long late(ServerLevel level) {
		return level.getGameTime() - banished;
	}

	/** Т83: срок вышел, и он ещё не дал о себе знать */
	boolean returning(ServerLevel level) {
		return banished > 0 && level.getGameTime() >= banished;
	}

	boolean gone(ServerLevel level) {
		return level.getGameTime() < banished || ru.slaviki.horror.two.Chapter.free(level);
	}

	void back() {
		banished = 0;
		setDirty();
	}

	/** Два раза из трёх убил - сбавляет темп на 1-4 дня, срок случайный */
	void attacked(ServerLevel level, boolean killed) {
		attacks.addLast(killed);
		if (killed) {
			calmUntil = Math.max(calmUntil, level.getGameTime() + 20 * 60 * 8);      // насытился: остаток ночи только смотрит
		}
		if (attacks.size() > 3) {
			attacks.removeFirst();
		}
		if (attacks.stream().filter(k -> k).count() >= 2) {
			calmUntil = level.getGameTime() + (phase(level) > 3 ? 20000 + level.random.nextInt(24000) : 24000 + level.random.nextInt(72000));
			attacks.clear();
		}
		setDirty();
	}

	/** Поймал: убил или отпустил */
	void struck(ServerLevel level, ServerPlayer player, boolean killed) {
		Person person = person(player);
		person.pardoned |= !killed;
		if (killed) {
			person.bleedsUntil = 0;
		}
		ru.slaviki.horror.badge.Badges.of(level.getServer()).strip(player);
		setDirty();
	}

	/** Рана ещё не закрылась: капает на снег */
	public boolean bleeds(ServerPlayer player) {
		Person person = people.get(player.getUUID());
		return person != null && person.bleedsUntil > player.level().getGameTime();
	}

	/** Сегодня он не нападает: ночь тихая или его недавно накормили страхом. Это и обещает спокойный эфир */
	public boolean peaceful(ServerLevel level) {
		return calm(level) || evening(level).peaceful();
	}

	boolean calm(ServerLevel level) {
		return level.getGameTime() < calmUntil;
	}
	/** Характер в этом мире: одни миры достаются любопытному, другие осторожному. Выводится из скорости мира, поэтому не меняется. */
	public record Temper(float curious, float careful) {
	}

	public Temper temper() {
		float a = Math.abs((float) Math.sin(pace * 917.3)), b = Math.abs((float) Math.sin(pace * 431.9 + 2));
		return new Temper(.35f + .55f * a, .25f + .65f * b);
	}

	/** У каждого мира своя скорость, чтобы день первой встречи нельзя было вычислить */
	private float pace;

	public static Memory of(ServerLevel level) {
		return level.getServer().overworld().getDataStorage().computeIfAbsent(
				new Factory<>(() -> new Memory(.8f + level.random.nextFloat() * .4f), Memory::load, null), "slavikihorror_intruder");
	}

	public Memory(float pace) {
		this.pace = pace;
	}

	public Person person(ServerPlayer player) {
		return person(player.getUUID());
	}

	Person person(UUID player) {
		return people.computeIfAbsent(player, id -> new Person());
	}

	public void sample(ServerLevel level) {
		firstDay(level);
		fade(Night.day(level.getDayTime()));
		boolean anyone = false;
		boolean night = Night.daylight(level.getDayTime()) < .5f;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			anyone = true;
			Person person = person(player);
			BlockPos fire = null;
			for (BlockPos pos : BlockPos.withinManhattan(player.blockPosition(), 4, 2, 4)) {
				var b = level.getBlockState(pos);
				if (b.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock && b.getValue(net.minecraft.world.level.block.CampfireBlock.LIT)) {
					fire = pos.immutable();
					break;
				}
			}
			person.fireTicks = fire != null && fire.equals(person.fire) ? person.fireTicks + SAMPLE : 0;
			person.fire = fire;
			person.walk(SectionPos.asLong(player.blockPosition()));
			BlockPos bed = home(player);
			if (bed != null) {
				person.steps(bed, player.blockPosition(), level.getDayTime());
			}
			boolean near = level.players().stream().anyMatch(p -> p != player && Party.plays(p) && p.distanceToSqr(player) < 16 * 16);
			// час наблюдений сдвигает портрет почти целиком
			person.company += ((near ? 1 : 0) - person.company) * .005f;
			person.chatter += ((level.getGameTime() - person.loudAt < SAMPLE * 2 ? 1 : 0) - person.chatter) * .005f;
			Long2IntOpenHashMap cells = night ? person.night : person.day;
			long cell = SectionPos.asLong(player.blockPosition());
			int count = cells.addTo(cell, 1) + 1;
			if (night && (person.den == null || SectionPos.asLong(person.den) == cell || count > person.night.get(SectionPos.asLong(person.den)))) {
				person.den = player.blockPosition();
			}
			if (cells.size() > MAX_CELLS) {
				// забывает места, где бывали реже всего; порог растёт, пока не станет просторно
				for (int rare = 1; cells.size() > MAX_CELLS * 3 / 4; rare *= 2) {
					int least = rare;
					cells.values().removeIf((int n) -> n <= least);
				}
			}
		}
		if (anyone) {
			observed += SAMPLE;
			setDirty();
		}
	}

	void cool(int ticks) {
		for (Person person : people.values()) {
			person.tension = Math.max(0, person.tension - ticks / (20f * 60 * 8));
		}
	}

	/** Дом: кровать, а без неё место, где человек обычно ночует */
	public BlockPos home(ServerPlayer player) {
		if (player.getRespawnPosition() != null && player.getRespawnDimension() == Level.OVERWORLD) {
			return player.getRespawnPosition();
		}
		return person(player).den;
	}

	/** Сколько «дней» он вас знает. Считает и время рядом с вами, и дни мира: проспать всё не выйдет. */
	public float knowledge(ServerLevel level) {
		return (observed / 24000f * .6f + (Night.day(level.getDayTime()) - 1) * .5f) * pace - forgot;
	}

	/** 0 - смотрит, 1 - намекает, 2 - показывается, 3 - охотится, 4 - охотится почти каждую ночь */
	public int phase(ServerLevel level) {
		float days = knowledge(level);
		return days < 2.5f ? 0 : days < 5.5f ? 1 : days < 10 ? 2 : days < 16 ? 3 : 4;
	}

	void shown(ServerPlayer player, String trick, float fear, long now) {
		Person person = person(player);
		person.shown.put(trick, now);
		person.tension = Math.min(1, person.tension + fear);
		person.lastScene = now;
		setDirty();
	}

	/** Сыграл, а человек не заметил или не повёлся: тут же повторять то же самое ему же незачем, но и свежесть трюк теряет лишь наполовину */
	void ignored(ServerPlayer player, String trick, long now) {
		Person person = person(player);
		person.shown.merge(trick, now - 36000, Math::max);
		person.lastScene = Math.max(person.lastScene, now - 9000);
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("chapterDay", chapterDay);
		tag.putLong("hushUntil", hushUntil);
		tag.putLong("observed", observed);
		tag.putFloat("pace", pace);
		tag.put("scheme", scheme.save());
		tag.putString("story", story.save());
		tag.putLong("dollAt", dollAt);
		tag.putInt("decoys", decoys);
		tag.putLong("fadedOn", fadedOn);
		CompoundTag all = new CompoundTag();
		people.forEach((id, person) -> {
			CompoundTag one = new CompoundTag();
			one.put("day", cells(person.day));
			one.put("night", cells(person.night));
			if (person.den != null) {
				one.putLong("den", person.den.asLong());
			}
			one.putFloat("tension", person.tension);
			one.putLong("hideNight", person.hideNight);
			one.putInt("hideOnce", person.once);
			one.putInt("hideTwice", person.twice);
			one.putBoolean("pulled", person.pulled);
			one.putLong("lastScene", person.lastScene);
			one.putBoolean("pardoned", person.pardoned);
			one.putLong("bleeds", person.bleedsUntil);
			one.putString("end", person.end);
			one.putInt("nooks", person.nooks);
			one.put("spots", cells(person.spots));
			one.putIntArray("outs", person.outs);
			one.putInt("sharp", person.sharp);
			one.put("manner", person.manner.save());
			one.putLong("crossed", person.crossed);
			one.putLong("truth", person.truth);
			one.putLong("erred", person.erred);
			net.minecraft.nbt.ListTag accusers = new net.minecraft.nbt.ListTag();
			person.accusers.forEach(who -> accusers.add(net.minecraft.nbt.NbtUtils.createUUID(who)));
			one.put("accusers", accusers);
			CompoundTag shown = new CompoundTag();
			person.shown.forEach(shown::putLong);
			one.put("shown", shown);
			CompoundTag foiled = new CompoundTag();
			person.foiled.forEach(foiled::putLong);
			one.put("foiled", foiled);
			one.putFloat("paranoia", person.paranoia);
			one.putFloat("curiosity", person.curiosity);
			one.putFloat("boldness", person.boldness);
			one.putFloat("company", person.company);
			one.putFloat("chatter", person.chatter);
			CompoundTag learned = new CompoundTag();
			person.learned.forEach((trick, known) -> {
				CompoundTag two = new CompoundTag();
				two.putFloat("sum", known[0]);
				two.putFloat("n", known[1]);
				learned.put(trick, two);
			});
			one.put("learned", learned);
			net.minecraft.nbt.ListTag paths = new net.minecraft.nbt.ListTag();
			person.paths.forEach((from, next) -> {
				CompoundTag path = cells(next);
				path.putLong("from", from);
				paths.add(path);
			});
			one.put("paths", paths);
			all.put(id.toString(), one);
		});
		tag.put("people", all);
		tag.putLong("calm", calmUntil);
		tag.putString("evening", evening.name());
		tag.putLong("eveningOf", eveningOf);
		tag.putLong("smash", smashAt);
		tag.putLong("pluck", pluckAt);
		tag.putInt("exile", exile);
		tag.putLong("banished", banished);
		tag.putFloat("forgot", forgot);
		tag.putString("attacks", attacks.stream().map(k -> k ? "1" : "0").collect(java.util.stream.Collectors.joining()));
		return tag;
	}

	public static Memory load(CompoundTag tag, HolderLookup.Provider registries) {
		Memory memory = new Memory(tag.getFloat("pace"));
		memory.chapterDay = tag.getLong("chapterDay");
		memory.hushUntil = tag.getLong("hushUntil");
		memory.observed = tag.getLong("observed");
		memory.calmUntil = tag.getLong("calm");
		memory.scheme.load(tag.getCompound("scheme"));
		memory.story.load(tag.getString("story"));
		memory.dollAt = tag.contains("dollAt") ? tag.getLong("dollAt") : Long.MIN_VALUE / 2;
		memory.decoys = tag.getInt("decoys");
		memory.fadedOn = tag.contains("fadedOn") ? tag.getLong("fadedOn") : -1;
		if (tag.contains("evening")) {
			memory.evening = Evening.valueOf(tag.getString("evening"));
			memory.eveningOf = tag.getLong("eveningOf");
		}
		memory.smashAt = tag.getLong("smash");
		memory.pluckAt = tag.getLong("pluck");
		memory.exile = tag.getInt("exile");
		memory.banished = tag.getLong("banished");
		memory.forgot = tag.getFloat("forgot");
		tag.getString("attacks").chars().forEach(c -> memory.attacks.addLast(c == '1'));
		CompoundTag all = tag.getCompound("people");
		for (String id : all.getAllKeys()) {
			CompoundTag one = all.getCompound(id);
			Person person = new Person();
			cells(one.getCompound("day"), person.day);
			cells(one.getCompound("night"), person.night);
			person.den = one.contains("den") ? BlockPos.of(one.getLong("den")) : null;
			person.tension = one.getFloat("tension");
			person.hideNight = one.getLong("hideNight");
			person.once = one.getInt("hideOnce");
			person.twice = one.getInt("hideTwice");
			person.pulled = one.getBoolean("pulled");
			person.lastScene = one.getLong("lastScene");
			person.pardoned = one.getBoolean("pardoned");
			person.bleedsUntil = one.getLong("bleeds");
			person.end = one.getString("end");
			person.nooks = one.getInt("nooks");
			cells(one.getCompound("spots"), person.spots);
			int[] outs = one.getIntArray("outs");
			System.arraycopy(outs, 0, person.outs, 0, Math.min(outs.length, person.outs.length));
			person.sharp = one.getInt("sharp");
			person.manner.load(one.getCompound("manner"));
			if (one.contains("crossed")) {
				person.crossed = one.getLong("crossed");
				person.truth = one.getLong("truth");
				person.erred = one.getLong("erred");
				one.getList("accusers", net.minecraft.nbt.Tag.TAG_INT_ARRAY).forEach(who -> person.accusers.add(net.minecraft.nbt.NbtUtils.loadUUID(who)));
			}
			CompoundTag shown = one.getCompound("shown");
			shown.getAllKeys().forEach(key -> person.shown.put(key, shown.getLong(key)));
			CompoundTag foiled = one.getCompound("foiled");
			foiled.getAllKeys().forEach(key -> person.foiled.put(key, foiled.getLong(key)));
			if (one.contains("paranoia")) {
				person.paranoia = one.getFloat("paranoia");
				person.curiosity = one.getFloat("curiosity");
			}
			if (one.contains("boldness")) {
				person.boldness = one.getFloat("boldness");
				person.company = one.getFloat("company");
				person.chatter = one.getFloat("chatter");
			}
			CompoundTag learned = one.getCompound("learned");
			learned.getAllKeys().forEach(key -> person.learned.put(key, new float[]{learned.getCompound(key).getFloat("sum"), learned.getCompound(key).getFloat("n")}));
			for (var path : one.getList("paths", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
				Long2IntOpenHashMap next = new Long2IntOpenHashMap();
				cells((CompoundTag) path, next);
				person.paths.put(((CompoundTag) path).getLong("from"), next);
			}
			memory.people.put(UUID.fromString(id), person);
		}
		return memory;
	}

	private static CompoundTag cells(Long2IntOpenHashMap map) {
		CompoundTag tag = new CompoundTag();
		tag.putLongArray("at", map.keySet().toLongArray());
		tag.putIntArray("n", map.values().toIntArray());
		return tag;
	}

	private static void cells(CompoundTag tag, Long2IntOpenHashMap map) {
		long[] at = tag.getLongArray("at");
		int[] n = tag.getIntArray("n");
		for (int i = 0; i < Math.min(at.length, n.length); i++) {
			map.put(at[i], n[i]);
		}
	}
}
