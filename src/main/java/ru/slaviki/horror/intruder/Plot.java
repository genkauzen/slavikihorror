package ru.slaviki.horror.intruder;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import org.slf4j.Logger;

/**
 * Замысел на 2-4 дня против одного человека. Режиссёр ведёт его по ступеням: на каждой охотнее берётся за подходящие трюки,
 * остальные идут как обычно, поэтому план не читается. Мира здесь нет, только правила: их гоняют тесты.
 */
public enum Plot {
	/** Стук всегда в одно окно, пока на него не привыкнут смотреть. Потом он входит в дверь. */
	WINDOW(new Step(Set.of(KnockAct.ID), 2), new Step(Set.of(BurstAct.ID, StairsAct.ID, SmashAct.ID), 1)) {
		@Override
		double fit(View v) {
			return v.house ? .7 + v.paranoia : 0;
		}
	},
	/** Развести тех, кто всегда вместе, и прийти к отошедшему */
	SPLIT(new Step(Set.of(MimicAct.ID, LureAct.ID, DashAct.ID), 1), new Step(Set.of(BehindAct.ID, FollowAct.ID, CampAct.ID), 1), new Step(Set.of(HuntAct.ID, DropAct.ID, FlashAct.ID), 1)) {
		@Override
		double fit(View v) {
			return v.people < 2 ? 0 : (.3 + v.company) * (v.people > 2 ? 1.6 : 1);
		}
	},
	/** Сначала голос друга там, где его нет, потом сам друг, потом спор, кто из двоих настоящий */
	SWAP(new Step(Set.of(MimicAct.ID, BehindAct.ID), 1), new Step(Set.of(DoubleAct.ID), 1), new Step(Set.of(Trial.ID, DoubleAct.ID), 1)) {
		@Override
		double fit(View v) {
			return v.people < 2 || !v.mannered ? 0 : (v.voice ? .9 : .6) * (v.people > 2 ? 1.6 : 1);
		}
	},
	/** Дом перестаёт быть домом: свет, шаги на крыше, и вот он уже внутри */
	EVICT(new Step(Set.of(PowerAct.ID, SmashAct.ID, ProwlAct.ID, DoorAct.ID), 1), new Step(Set.of(RoofAct.ID, StairsAct.ID, GalleryAct.ID, StareAct.ID), 1), new Step(Set.of(PowerAct.ID, BurstAct.ID), 1)) {
		@Override
		double fit(View v) {
			return v.house && v.lit ? .9 : 0;
		}
	},
	/** Он выучил дорогу: сперва мелочь на ней, потом шаги рядом, потом ждёт в самом тёмном месте */
	ROAD(new Step(Set.of(ScarecrowAct.ID, DashAct.ID), 1), new Step(Set.of(FollowAct.ID, MineAct.ID), 1), new Step(Set.of(DropAct.ID, PeekAct.ID, HuntAct.ID), 1)) {
		@Override
		double fit(View v) {
			return v.road ? (.5 + v.boldness * .6) * (v.people < 2 ? 1.6 : 1) : 0;
		}
	},
	/** Ничего. Целую ночь. */
	HUSH(new Step(Set.of(), 0)) {
		@Override
		double fit(View v) {
			return (v.scared ? .7 : .12) * (v.people < 2 ? 1.6 : 1);
		}
	};

	/** Трюки ступени и сколько раз они должны сыграть, чтобы идти дальше */
	record Step(Set<String> tricks, int times) {
	}

	/** Что режиссёр знает о человеке, когда выбирает замысел. known - какие трюки уже открыты фазой. */
	record View(int people, boolean house, boolean lit, boolean voice, boolean mannered, boolean road, boolean scared,
			float paranoia, float boldness, float company, Set<String> known) {
	}

	/** Дней на весь замысел, на сон без цели и сколько дней сорванный не пробуется на том же человеке */
	static final int LONGEST = 4, SLEEPS = 2, BANNED = 6;
	private static final int PULL = 3;

	final List<Step> steps;

	Plot(Step... steps) {
		this.steps = List.of(steps);
	}

	abstract double fit(View view);

	/** Играется ли он сейчас вообще: на каждой ступени должен быть хоть один открытый трюк */
	private boolean open(View view) {
		return steps.stream().allMatch(s -> s.tricks.isEmpty() || s.tricks.stream().anyMatch(view.known::contains));
	}

	/** Идущий замысел. Один на мир, лежит в памяти мира. */
	static final class Scheme {
		private static final Logger LOG = LogUtils.getLogger();

		Plot plot;
		UUID target;
		int step, done, missed;
		/** Дни: когда начат и когда цель в последний раз была здесь */
		long since, met;
		/** Окно, к которому приучает */
		BlockPos spot;
		private Plot last;
		/** Кому какой замысел до какого дня запрещён */
		private final Map<UUID, Map<Plot, Long>> banned = new HashMap<>();

		boolean on(UUID player) {
			return plot != null && player.equals(target);
		}

		/** Во сколько раз охотнее он берётся за трюк. road - стоит ли человек на своей обычной дороге. */
		double pull(UUID player, String trick, boolean road, boolean promised) {
			double pull = pull(player, trick, road);
			return promised ? Math.max(1, pull) : pull;      // эфир назвал имя: тишина против этого человека отменяется
		}

		double pull(UUID player, String trick, boolean road) {
			if (!on(player)) {
				return 1;
			}
			if (plot == HUSH) {
				return 0;
			}
			boolean fits = plot.steps.get(step).tricks.contains(trick);
			return fits && (plot != ROAD || road || trick.equals(MineAct.ID)) ? PULL : 1;
		}

		/** Внутри замысла повтор и нужен: одно окно три вечера подряд */
		boolean repeats(UUID player, String trick) {
			return on(player) && plot.steps.get(step).tricks.contains(trick);
		}

		boolean last() {
			return step == plot.steps.size() - 1;
		}

		/** Раз в несколько секунд: сроки. here - цель сейчас в игре. */
		void day(long day, boolean here) {
			if (plot == null) {
				return;
			}
			if (here) {
				met = day;
			}
			if (plot == HUSH ? day > since : day - since >= LONGEST || day - met >= SLEEPS) {
				end(plot == HUSH ? "ночь тишины прошла" : "брошен: вышел срок", day, false);
			}
		}

		/** Выбрать новый. Возвращает true, если нашлось что начать. */
		boolean begin(UUID player, View view, long day, RandomSource random) {
			double sum = 0;
			double[] weights = new double[values().length];
			for (Plot p : values()) {
				boolean no = p == last || !p.open(view) || banned.getOrDefault(player, Map.of()).getOrDefault(p, -1L) > day;
				weights[p.ordinal()] = no ? 0 : p.fit(view);
				sum += weights[p.ordinal()];
			}
			double roll = random.nextDouble() * sum;
			for (Plot p : values()) {
				roll -= weights[p.ordinal()];
				if (weights[p.ordinal()] > 0 && roll < 0) {
					plot = p;
					target = player;
					step = done = missed = 0;
					since = met = day;
					spot = null;
					LOG.info("[Plot] день {}: {} против {}, вес {} из {}", day, p, player, String.format("%.2f", weights[p.ordinal()]), String.format("%.2f", sum));
					return true;
				}
			}
			return false;
		}

		/** Сыгран трюк. worked - человек это заметил и испугался. */
		void played(UUID player, String trick, boolean worked, long day) {
			if (!on(player) || !plot.steps.get(step).tricks.contains(trick)) {
				return;
			}
			if (!worked) {
				if (++missed >= 2) {
					end("сорван", day, true);
				}
				return;
			}
			missed = 0;
			if (++done < plot.steps.get(step).times) {
				return;
			}
			if (last()) {
				end("удался", day, false);
				return;
			}
			step++;
			done = 0;
			LOG.info("[Plot] {}: ступень {} из {}", plot, step + 1, plot.steps.size());
		}

		private void end(String how, long day, boolean ban) {
			LOG.info("[Plot] день {}: {} {}", day, plot, how);
			if (ban) {
				banned.computeIfAbsent(target, id -> new EnumMap<>(Plot.class)).put(plot, day + BANNED);
			}
			last = plot;
			plot = null;
			target = null;
			spot = null;
		}

		String report() {
			return plot == null ? "нет" + (last == null ? "" : ", прошлый " + last)
					: plot + " ступень " + (step + 1) + " из " + plot.steps.size() + " с дня " + since + (missed > 0 ? ", промахов " + missed : "") + (spot == null ? "" : ", окно " + spot.toShortString());
		}

		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			if (last != null) {
				tag.putString("last", last.name());
			}
			CompoundTag bans = new CompoundTag();
			banned.forEach((id, map) -> {
				CompoundTag one = new CompoundTag();
				map.forEach((p, until) -> one.putLong(p.name(), until));
				bans.put(id.toString(), one);
			});
			tag.put("banned", bans);
			if (plot != null) {
				tag.putString("plot", plot.name());
				tag.putUUID("target", target);
				tag.putIntArray("at", new int[]{ step, done, missed });
				tag.putLong("since", since);
				tag.putLong("met", met);
				if (spot != null) {
					tag.putLong("spot", spot.asLong());
				}
			}
			return tag;
		}

		void load(CompoundTag tag) {
			last = named(tag.getString("last"));
			CompoundTag bans = tag.getCompound("banned");
			for (String id : bans.getAllKeys()) {
				CompoundTag one = bans.getCompound(id);
				Map<Plot, Long> map = banned.computeIfAbsent(UUID.fromString(id), key -> new EnumMap<>(Plot.class));
				one.getAllKeys().stream().filter(key -> named(key) != null).forEach(key -> map.put(named(key), one.getLong(key)));
			}
			plot = named(tag.getString("plot"));
			int[] at = tag.getIntArray("at");
			if (plot == null || at.length < 3 || at[0] >= plot.steps.size() || !tag.hasUUID("target")) {
				plot = null;
				return;
			}
			target = tag.getUUID("target");
			step = at[0];
			done = at[1];
			missed = at[2];
			since = tag.getLong("since");
			met = tag.getLong("met");
			spot = tag.contains("spot") ? BlockPos.of(tag.getLong("spot")) : null;
		}

		private static Plot named(String name) {
			for (Plot p : values()) {
				if (p.name().equals(name)) {
					return p;
				}
			}
			return null;
		}
	}
}
