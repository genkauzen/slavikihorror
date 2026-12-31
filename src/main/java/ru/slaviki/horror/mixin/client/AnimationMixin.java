package ru.slaviki.horror.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Атлас обновляется раз в 3 тика, поэтому каждый шаг анимации засчитывает сразу три */
@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$Ticker")
public abstract class AnimationMixin {
	@Unique
	private int slaviki$time = 3;

	@ModifyExpressionValue(method = "tickAndUpload", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/texture/SpriteContents$FrameInfo;time:I"), require = 0)
	private int slaviki$time(int time) {
		slaviki$time = time;
		return time;
	}

	@ModifyConstant(method = "tickAndUpload", constant = @Constant(intValue = 1, ordinal = 0))
	private int slaviki$three(int one) {
		return 3;
	}

	/** Кадр короче трёх тиков: перескакивает через один-два */
	@ModifyConstant(method = "tickAndUpload", constant = @Constant(intValue = 1, ordinal = 1))
	private int slaviki$skip(int one) {
		return Math.max(1, 3 / Math.max(1, slaviki$time));
	}
}
