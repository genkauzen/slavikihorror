package ru.slaviki.horror.home.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.slaviki.horror.home.Corpse;
import ru.slaviki.horror.home.HomeHiding;
import ru.slaviki.horror.home.HomeNet;

@Mixin(Player.class)
public abstract class PlayerHomeMixin extends LivingEntity {
	protected PlayerHomeMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Shadow
	protected abstract void destroyVanishingCursedItems();

	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$pose(CallbackInfo ci) {
		int kind = HomeHiding.kind((Player) (Object) this);
		if (kind != HomeNet.NONE) {
			setPose(Pose.SWIMMING);
			ci.cancel();
		}
	}

	@Inject(method = "dropEquipment", at = @At("HEAD"), cancellable = true)
	private void slavikiHome$corpse(CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player && !level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
			destroyVanishingCursedItems();
			if (Corpse.bury(player)) {
				ci.cancel();
			}
		}
	}
}
