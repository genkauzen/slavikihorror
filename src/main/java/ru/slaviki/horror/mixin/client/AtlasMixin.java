package ru.slaviki.horror.mixin.client;

import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Вода, огонь и фонари каждый тик переписывают свои кусочки общего атласа. На Apple такая запись ждёт, пока видеокарта
 * дорисует кадр, и 20 раз в секунду кадр встаёт. Пишем реже, а сами анимации идут с прежней скоростью, см. AnimationMixin.
 */
@Mixin(TextureAtlas.class)
public abstract class AtlasMixin {
	@Unique
	private int slaviki$tick;

	@Inject(method = "cycleAnimationFrames", at = @At("HEAD"), cancellable = true)
	private void slaviki$seldom(CallbackInfo ci) {
		if (++slaviki$tick % 3 != 0) {
			ci.cancel();
		}
	}
}
