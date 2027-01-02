package ru.slaviki.horror.wear.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.wear.client.WearLayer;

@Mixin(PlayerRenderer.class)
abstract class HandMixin {
	@Inject(method = "renderHand", at = @At("TAIL"))
	private void wear$hand(PoseStack poses, MultiBufferSource buffers, int light, AbstractClientPlayer player,
			ModelPart arm, ModelPart sleeve, CallbackInfo ci) {
		WearLayer.hand(poses, buffers, light, player, arm, arm == ((PlayerRenderer) (Object) this).getModel().leftArm);
	}
}
