package ru.slaviki.horror.home.mixin;

import java.util.List;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import ru.slaviki.horror.home.Sleep;

@Mixin(ServerLevel.class)
public abstract class ServerLevelHomeMixin {
	@Shadow
	@Final
	private List<ServerPlayer> players;

	@Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/SleepStatus;areEnoughSleeping(I)Z"))
	private boolean slavikiHome$sleep(SleepStatus status, int percentage) {
		boolean enough = status.areEnoughSleeping(percentage) && status.areEnoughDeepSleeping(percentage, players);
		return Sleep.tick((ServerLevel) (Object) this, enough);
	}
}
