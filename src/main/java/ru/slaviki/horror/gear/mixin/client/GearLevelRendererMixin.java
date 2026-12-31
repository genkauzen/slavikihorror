package ru.slaviki.horror.gear.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.gear.client.CameraView;

/**
 * Взгляд из камеры в ванильном отрисовщике. Sodium заменяет setupRender целиком и от игрока не отсчитывает,
 * поэтому require = 0, а приоритет выше обычного: иначе вмешаться в заменённый метод нельзя.
 */
@Mixin(value = LevelRenderer.class, priority = 1500)
public abstract class GearLevelRendererMixin {
	@ModifyExpressionValue(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getX()D"), require = 0)
	private double slaviki$x(double own) {
		Vec3 grid = CameraView.grid(Minecraft.getInstance().player);
		return grid == null ? own : grid.x;
	}

	@ModifyExpressionValue(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getY()D"), require = 0)
	private double slaviki$y(double own) {
		Vec3 grid = CameraView.grid(Minecraft.getInstance().player);
		return grid == null ? own : grid.y;
	}

	@ModifyExpressionValue(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getZ()D"), require = 0)
	private double slaviki$z(double own) {
		Vec3 grid = CameraView.grid(Minecraft.getInstance().player);
		return grid == null ? own : grid.z;
	}

	/** Своё тело игра рисует, только когда смотрит из него. В камеру себя тоже видно. */
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getEntity()Lnet/minecraft/world/entity/Entity;", ordinal = 3), require = 0)
	private Entity slaviki$self(Entity eye) {
		return CameraView.active() ? Minecraft.getInstance().player : eye;
	}
}
