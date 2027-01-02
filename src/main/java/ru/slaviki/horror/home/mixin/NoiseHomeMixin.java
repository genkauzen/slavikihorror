package ru.slaviki.horror.home.mixin;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.Din;
import ru.slaviki.horror.intruder.Senses;

/** Шаги, двери, сундуки и еда идут в шкалу теми же числами, какими их слышит Intruder */
@Mixin(ServerLevel.class)
public class NoiseHomeMixin {
	@Inject(method = "gameEvent", at = @At("HEAD"))
	private void slavikiHome$din(Holder<GameEvent> event, Vec3 at, GameEvent.Context context, CallbackInfo ci) {
		if (context.sourceEntity() instanceof Player player && !player.isSpectator()) {
			Din.add(player, Senses.loudness(event));
		}
	}
}
