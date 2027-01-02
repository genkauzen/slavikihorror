package ru.slaviki.horror.frost.mixin.client;

import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ru.slaviki.horror.story.client.TerminalScreen.class, targets = "ru.slaviki.horror.story.client.RadioScreen", remap = false)
public interface DeviceAccess {
	@Accessor("pos")
	BlockPos frost$pos();
}
