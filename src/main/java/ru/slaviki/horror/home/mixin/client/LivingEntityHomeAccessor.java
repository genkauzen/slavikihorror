package ru.slaviki.horror.home.mixin.client;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingEntityHomeAccessor {
	@Accessor("swimAmount")
	void slavikiHome$swim(float amount);

	@Accessor("swimAmountO")
	void slavikiHome$swimOld(float amount);
}
