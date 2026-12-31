package ru.slaviki.horror.home.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.BlockHitResult;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.client.HomeClient;

@Mixin(GameRenderer.class)
public abstract class GameRendererHomeMixin {
	/** В укрытии и в сцене рук не видно */
	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$noHands(Camera camera, float partialTick, Matrix4f matrix, CallbackInfo ci) {
		if (HomeClient.scene() || HomeClient.kind() != HomeNet.NONE) {
			ci.cancel();
		}
	}

	/** Из-под кровати и в сцене без чёрной обводки; на шкафу её нет никогда: изнутри она лезла бы на вид */
	@Inject(method = "shouldRenderBlockOutline", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$noOutline(CallbackInfoReturnable<Boolean> cir) {
		Minecraft mc = Minecraft.getInstance();
		if (HomeClient.scene() || HomeClient.kind() != HomeNet.NONE || mc.level != null && mc.hitResult instanceof BlockHitResult hit
				&& mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof WardrobeBlock) {
			cir.setReturnValue(false);
		}
	}
}
