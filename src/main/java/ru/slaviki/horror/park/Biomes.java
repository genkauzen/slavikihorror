package ru.slaviki.horror.park;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;

/** Какой лес где: поляны, редколесье, чаща, горы. Берутся только те биомы, что в этом мире и так есть. */
public final class Biomes {
	private enum Land4 {
		OPEN("terralith:valley_clearing", "minecraft:snowy_plains", "minecraft:plains"),
		WOOD("terralith:siberian_taiga", "minecraft:snowy_taiga", "minecraft:taiga"),
		DEEP("terralith:siberian_grove", "terralith:wintry_forest", "minecraft:old_growth_spruce_taiga"),
		PINE("terralith:shield", "terralith:snowy_shield", "minecraft:old_growth_pine_taiga"),
		HIGH("terralith:wintry_forest", "minecraft:grove", "minecraft:snowy_taiga"),
		PEAK("terralith:wintry_forest", "minecraft:snowy_slopes", "minecraft:grove"),
		WATER("minecraft:frozen_river", "minecraft:river");

		final String[] names;

		Land4(String... names) {
			this.names = names;
		}
	}

	private static final ThreadLocal<Boolean> NATURAL = ThreadLocal.withInitial(() -> false);
	private static volatile MultiNoiseBiomeSource source;
	private static volatile Holder<Biome>[] own;

	private Biomes() {
	}

	/** Спросить биом так, будто карты парка нет: сюжетные места первой главы остаются там же, где были до неё */
	public static <T> T natural(java.util.function.Supplier<T> ask) {
		boolean was = NATURAL.get();
		NATURAL.set(true);
		try {
			return ask.get();
		} finally {
			NATURAL.set(was);
		}
	}

	static boolean natural() {
		return NATURAL.get();
	}

	/** null - решает игра: вне парка и глубоко под землёй */
	public static Holder<Biome> pick(MultiNoiseBiomeSource from, int x, int y, int z) {
		if (NATURAL.get() || !Land.inside(x, z) || Land.weight(x, z) < .5) {
			return null;
		}
		Holder<Biome>[] set = of(from);
		if (set == null) {
			return null;
		}
		double high = Roads.get().height(x, z);
		if (y < high - 18) {
			return null;
		}
		return set[kind(x, z, high).ordinal()];
	}

	private static Land4 kind(int x, int z, double high) {
		if (high < Land.SEA) {
			return Land4.WATER;
		}
		double edge = 8 * Land.noise(x, z, 60, 41);
		if (high + edge > 150) {
			return Land4.PEAK;
		}
		if (high + edge > 122) {
			return Land4.HIGH;
		}
		double wood = Land.forest(x, z), sort = Land.noise(x, z, 520, 42);
		return wood < .1 ? Land4.OPEN : sort > .3 ? Land4.PINE : sort < -.35 ? Land4.DEEP : Land4.WOOD;
	}

	@SuppressWarnings("unchecked")
	private static Holder<Biome>[] of(MultiNoiseBiomeSource from) {
		if (source == from) {
			return own;
		}
		synchronized (Biomes.class) {
			if (source == from) {
				return own;
			}
			Map<String, Holder<Biome>> all = new HashMap<>();
			from.possibleBiomes().forEach(biome -> biome.unwrapKey().ifPresent(key -> all.put(key.location().toString(), biome)));
			Holder<Biome>[] set = null;
			// в Аду ни одного нашего леса нет, там выбирает игра
			if (all.containsKey("minecraft:river") || all.containsKey("minecraft:plains") || all.containsKey("terralith:siberian_taiga")) {
				set = new Holder[Land4.values().length];
				for (Land4 land : Land4.values()) {
					for (String name : land.names) {
						if (set[land.ordinal()] == null) {
							set[land.ordinal()] = all.get(name);
						}
					}
				}
				Holder<Biome> any = null;
				for (Holder<Biome> one : set) {
					any = any == null ? one : any;
				}
				for (int i = 0; i < set.length; i++) {
					set[i] = set[i] == null ? any : set[i];
				}
			}
			own = set;
			source = from;
			return set;
		}
	}
}
