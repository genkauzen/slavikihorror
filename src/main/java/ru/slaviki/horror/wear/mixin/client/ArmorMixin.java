package ru.slaviki.horror.wear.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.wear.WearInit;

@Mixin(HumanoidArmorLayer.class)
abstract class ArmorMixin {
	@Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
	private void wear$hide(PoseStack poses, MultiBufferSource buffers, LivingEntity entity, EquipmentSlot slot,
			int light, HumanoidModel<?> model, CallbackInfo ci) {
		if (entity instanceof Player player && player.getItemBySlot(slot).getItem() instanceof ArmorItem
				&& !WearInit.showArmor(player)) ci.cancel();
	}
}
