package ru.slaviki.horror.gear.mixin.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.gear.client.TapeBody;

/** Камера сидит на лбу: своей головы в кадре нет */
@Mixin(PlayerRenderer.class)
public abstract class TapeModelMixin extends LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
	private TapeModelMixin(EntityRendererProvider.Context context, PlayerModel<AbstractClientPlayer> model, float shadow) {
		super(context, model, shadow);
	}

	@Inject(method = "setModelProperties", at = @At("TAIL"))
	private void slaviki$noHead(AbstractClientPlayer player, CallbackInfo ci) {
		if (TapeBody.drawing()) {
			model.head.visible = false;
			model.hat.visible = false;
		}
	}
}
