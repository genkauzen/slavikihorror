package ru.slaviki.horror.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import ru.slaviki.horror.client.intruder.VeilsClient;
import ru.slaviki.horror.intruder.Veils;

/**
 * Ников над головами нет ни у людей, ни у двойника: он рисуется такой же маской игрока. Кто есть кто, решают жетон и память.
 * Сам вызов остаётся: по нему голосовой чат рисует свой значок. Над тем, кого сейчас обвиняют, висит красный вопрос: иначе из двух одинаковых не понять, о ком речь.
 */
@Mixin(EntityRenderer.class)
public abstract class AccusedNameMixin {
	@ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getDisplayName()Lnet/minecraft/network/chat/Component;"))
	private Component slaviki$accused(Component name, @Local(argsOnly = true) Entity entity) {
		return !(entity instanceof Player) ? name
				: VeilsClient.has(Veils.Kind.ACCUSED, entity.getId()) ? Component.literal("?").withStyle(ChatFormatting.RED, ChatFormatting.BOLD) : Component.empty();
	}

	/** Пустая строка рисовала бы тёмную чёрточку подложки, а счёт под именем выдал бы и самого человека */
	@WrapOperation(method = "renderNameTag", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;drawInBatch(Lnet/minecraft/network/chat/Component;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I"))
	private int slaviki$noNames(Font font, Component text, float x, float y, int color, boolean shadow, Matrix4f at, MultiBufferSource buffers, Font.DisplayMode mode, int back, int light,
			Operation<Integer> draw, @Local(argsOnly = true) Entity entity) {
		return entity instanceof Player && !VeilsClient.has(Veils.Kind.ACCUSED, entity.getId()) ? 0 : draw.call(font, text, x, y, color, shadow, at, buffers, mode, back, light);
	}
}
