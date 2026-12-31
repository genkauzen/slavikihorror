package ru.slaviki.horror.voice.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.maxhenkel.voicechat.voice.client.speaker.ALSpeakerBase;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.gear.client.CameraView;

/** Голосовой чат слушает камерой игры. Пока она смотрит из штатива, уши остаются у игрока: то же, что SoundEngineMixin для звуков. */
@Pseudo
@Mixin(value = ALSpeakerBase.class, remap = false)
abstract class EarsMixin {
	@ModifyExpressionValue(method = "setPositionSync", require = 0,
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getPosition()Lnet/minecraft/world/phys/Vec3;", remap = true))
	private Vec3 slaviki_radio$ears(Vec3 camera) {
		var player = Minecraft.getInstance().player;
		return CameraView.active() && player != null ? player.getEyePosition() : camera;
	}

	@ModifyExpressionValue(method = "setPositionSync", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getLookVector()Lorg/joml/Vector3f;", remap = true))
	private Vector3f slaviki_radio$facing(Vector3f camera) {
		var player = Minecraft.getInstance().player;
		return CameraView.active() && player != null ? player.getViewVector(1).toVector3f() : camera;
	}

	@ModifyExpressionValue(method = "setPositionSync", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getUpVector()Lorg/joml/Vector3f;", remap = true))
	private Vector3f slaviki_radio$up(Vector3f camera) {
		var player = Minecraft.getInstance().player;
		return CameraView.active() && player != null ? player.getUpVector(1).toVector3f() : camera;
	}
}
