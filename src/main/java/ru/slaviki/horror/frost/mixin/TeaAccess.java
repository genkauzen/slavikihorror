package ru.slaviki.horror.frost.mixin;

import java.util.Map;
import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import ru.slaviki.horror.night.Cold;

@Mixin(value = Cold.class, remap = false)
public interface TeaAccess {
	@Accessor("TEA")
	static Map<UUID, Long> frost$tea() {
		throw new AssertionError();
	}
}
