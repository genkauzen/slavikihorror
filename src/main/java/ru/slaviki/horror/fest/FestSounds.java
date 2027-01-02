package ru.slaviki.horror.fest;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/** Живые записи для новогодних вещей, источники в sound/sources.tsv */
public final class FestSounds {
	public static final SoundEvent BAUBLE = sound("bauble");
	public static final SoundEvent BIRD_CHIRP = sound("bird_chirp");
	public static final SoundEvent BIRD_FLUSH = sound("bird_flush");
	public static final SoundEvent BLOWUP_SQUEAK = sound("blowup_squeak");
	public static final SoundEvent FIR_GROW = sound("fir_grow");
	public static final SoundEvent GLOBE_MELODY = sound("globe_melody");
	public static final SoundEvent STRING_HANG = sound("string_hang");
	public static final SoundEvent STRING_SWITCH = sound("string_switch");

	private FestSounds() {
	}

	static void init() {
	}

	private static SoundEvent sound(String name) {
		return Registry.register(BuiltInRegistries.SOUND_EVENT, FestInit.id(name), SoundEvent.createVariableRangeEvent(FestInit.id(name)));
	}
}
