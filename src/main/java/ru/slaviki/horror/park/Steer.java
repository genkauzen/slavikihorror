package ru.slaviki.horror.park;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;

/** Врезается в генератор мира: там, где действует карта парка, высоту земли задаёт она, а не шум игры. Остальное (пещеры, руда, вода) работает как было. */
public record Steer(Kind kind, DensityFunction inner) implements DensityFunction {
	/** offset - высота земли, factor - насколько земля ровная, jaggedness - зубцы гор */
	public enum Kind {
		OFFSET("overworld/offset"), FACTOR("overworld/factor"), JAGGEDNESS("overworld/jaggedness");

		public final String key;

		Kind(String key) {
			this.key = key;
		}
	}

	/** Сейчас собирается генератор обычного мира: метка ставится на время RandomState.create */
	public static final ThreadLocal<Boolean> OVERWORLD = ThreadLocal.withInitial(() -> false);

	/** Игра сама запомнит значение на каждые четыре блока */
	public static DensityFunction of(Kind kind, DensityFunction inner) {
		return DensityFunctions.flatCache(new Steer(kind, inner));
	}

	@Override
	public double compute(FunctionContext at) {
		double was = inner.compute(at);
		// прежние места ищутся по биомам тысячи раз подряд, высота парка им не нужна
		if (!Atlas.on() || Biomes.natural()) {
			return was;
		}
		int x = at.blockX(), z = at.blockZ();
		double weight = Land.weight(x, z);
		if (weight <= 0) {
			return was;
		}
		return Land.lerp(weight, was, switch (kind) {
			case OFFSET -> (Roads.get().height(x, z) + .5) / 128 - 1;
			case FACTOR -> Roads.get().calm(x, z) ? 11 : 6.2;
			case JAGGEDNESS -> 0;
		});
	}

	@Override
	public void fillArray(double[] out, ContextProvider at) {
		at.fillAllDirectly(out, this);
	}

	@Override
	public DensityFunction mapAll(Visitor visitor) {
		return visitor.apply(new Steer(kind, inner.mapAll(visitor)));
	}

	@Override
	public double minValue() {
		return Math.min(inner.minValue(), -2);
	}

	@Override
	public double maxValue() {
		return Math.max(inner.maxValue(), 12);
	}

	/** В файлы мира не пишется никогда: врезка собирается заново при каждом запуске */
	@Override
	public KeyDispatchDataCodec<? extends DensityFunction> codec() {
		throw new UnsupportedOperationException();
	}
}
