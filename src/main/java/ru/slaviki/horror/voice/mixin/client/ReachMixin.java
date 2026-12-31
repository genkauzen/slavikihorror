package ru.slaviki.horror.voice.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.maxhenkel.voicechat.integration.freecam.FreecamUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.gear.client.CameraView;

/** Расстояние до голоса чат тоже меряет от камеры, а надо от головы: иначе сосед по дивану замолчит, как только откроешь планшет */
@Pseudo
@Mixin(value = FreecamUtil.class, remap = false)
abstract class ReachMixin {
	@ModifyReturnValue(method = "getReferencePoint", require = 0, at = @At("RETURN"))
	private static Vec3 slaviki_radio$head(Vec3 camera) {
		var player = Minecraft.getInstance().player;
		return CameraView.active() && player != null ? player.getEyePosition() : camera;
	}
}
