package ru.slaviki.horror.story.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.story.Story;

/** Поручения дня считаются по обычной статистике: сделал хлеб, поймал рыбу, поставил фонарь */
@Mixin(ServerPlayer.class)
abstract class PlayerStatMixin {
	@Inject(method = "awardStat(Lnet/minecraft/stats/Stat;I)V", at = @At("HEAD"))
	private void slaviki$errand(Stat<?> stat, int amount, CallbackInfo info) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (player.serverLevel() == player.server.overworld()) {
			Story.of(player.server).stat(player, stat, amount);
		}
	}
}
