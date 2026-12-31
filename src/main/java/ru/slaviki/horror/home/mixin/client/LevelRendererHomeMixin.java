package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.client.Swing;

/** Дверь открыли: запомнить до того, как кусок мира перерисуется */
@Mixin(LevelRenderer.class)
abstract class LevelRendererHomeMixin {
	@Inject(method = "blockChanged", at = @At("HEAD"))
	private void slaviki$swing(BlockGetter level, BlockPos pos, BlockState was, BlockState now, int flags, CallbackInfo info) {
		Swing.changed(pos, was, now);
	}
}
