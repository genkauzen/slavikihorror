package ru.slaviki.horror.home.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HomeNet;
import ru.slaviki.horror.home.Wardrobes;
import ru.slaviki.horror.home.WardrobeSpace;
import net.minecraft.client.Minecraft;
import ru.slaviki.horror.home.client.HomeClient;

/** Под кроватью человека видно, но еле-еле: прижат к полу под каркасом и в тени */
@Mixin(PlayerRenderer.class)
public abstract class PlayerRendererHomeMixin {
	@Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"), cancellable = true)
	private void slavikiHome$flatten(AbstractClientPlayer player, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
			CallbackInfo ci) {
		var wardrobe = Wardrobes.around(player);
		if (wardrobe != null && wardrobe.hides() && !WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(),
				Minecraft.getInstance().gameRenderer.getMainCamera().getPosition())) {
			ci.cancel();
			return;
		}
		if (HomeClient.hidden(player.getUUID())) {
			pose.pushPose();
			// рисуем ровно под кроватью: сетевая позиция ещё едет сюда от того места, где человек стоял
			HomeNet.Hide hide = HomeClient.place(player.getUUID());
			Vec3 shown = player.getPosition(partial);
			pose.translate(hide.place().x - shown.x, hide.place().y - shown.y, hide.place().z - shown.z);
			LivingEntityHomeAccessor lying = (LivingEntityHomeAccessor) player;
			lying.slavikiHome$swim(1);          // лежит сразу, а не укладывается полсекунды сквозь матрас
			lying.slavikiHome$swimOld(1);
			player.yBodyRot = player.yBodyRotO = hide.body();
			player.yHeadRot = hide.body() + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(player.yHeadRot - hide.body()), -70, 70);
			player.yHeadRotO = player.yHeadRot;
			pose.scale(1, HomeClient.FLAT, 1);
		}
	}

	@Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("RETURN"))
	private void slavikiHome$restore(AbstractClientPlayer player, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light,
			CallbackInfo ci) {
		if (HomeClient.hidden(player.getUUID())) {
			pose.popPose();
		}
	}

	@ModifyVariable(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private int slavikiHome$shade(int light, AbstractClientPlayer player) {
		return HomeClient.hidden(player.getUUID()) ? LightTexture.pack(LightTexture.block(light) / 3, LightTexture.sky(light) / 3) : light;
	}
}
