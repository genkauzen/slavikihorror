package ru.slaviki.horror.gear.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Marker;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import ru.slaviki.horror.gear.client.CameraView;
import ru.slaviki.horror.gear.client.MonitorCapture;

/** Глаза у камеры, а уши остаются у игрока */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
	@ModifyVariable(method = "play", at = @At("HEAD"), argsOnly = true)
	private SoundInstance slaviki$speaker(SoundInstance sound) {
		return CameraView.hear(sound);
	}

	/** Планшет уже закрыт, а взгляд игры ещё кадр стоит у штатива: уши туда не отпускаем */
	@Unique
	private static boolean slaviki$away(Camera view) {
		return CameraView.active() || MonitorCapture.active() || view.getEntity() instanceof Marker;
	}

	@ModifyExpressionValue(method = "updateSource", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getPosition()Lnet/minecraft/world/phys/Vec3;"))
	private Vec3 slaviki$ears(Vec3 camera, @Local(argsOnly = true) Camera view) {
		var player = Minecraft.getInstance().player;
		return slaviki$away(view) && player != null ? player.getEyePosition() : camera;
	}

	@ModifyExpressionValue(method = "updateSource", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getLookVector()Lorg/joml/Vector3f;"))
	private Vector3f slaviki$facing(Vector3f camera, @Local(argsOnly = true) Camera view) {
		var player = Minecraft.getInstance().player;
		return slaviki$away(view) && player != null ? player.getViewVector(1).toVector3f() : camera;
	}

	@ModifyExpressionValue(method = "updateSource", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getUpVector()Lorg/joml/Vector3f;"))
	private Vector3f slaviki$up(Vector3f camera, @Local(argsOnly = true) Camera view) {
		var player = Minecraft.getInstance().player;
		return slaviki$away(view) && player != null ? player.getUpVector(1).toVector3f() : camera;
	}
}
