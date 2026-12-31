package ru.slaviki.horror.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.crawl.Crawler;
import ru.slaviki.horror.fall.Down;
import ru.slaviki.horror.fall.Downed;

@Mixin(Player.class)
public abstract class PlayerMixin extends LivingEntity implements Crawler, Downed {
	@Unique
	private boolean slaviki$crawl;
	@Unique
	private int slaviki$down;

	protected PlayerMixin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	@Override
	public boolean slaviki$wantsCrawl() {
		return slaviki$crawl;
	}

	@Override
	public void slaviki$setWantsCrawl(boolean crawl) {
		slaviki$crawl = crawl;
	}

	@Override
	public int slaviki$down() {
		return slaviki$down;
	}

	@Override
	public void slaviki$setDown(int ticks) {
		slaviki$down = ticks;
	}

	/** Урон прошёл - значит, упал всерьёз */
	@Inject(method = "causeFallDamage", at = @At("RETURN"))
	private void slaviki$landed(float distance, float soft, DamageSource source, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue() && (Object) this instanceof ServerPlayer player) {
			Down.landed(player, distance, soft);
		}
	}

	@Inject(method = "updatePlayerPose", at = @At("HEAD"), cancellable = true)
	private void slaviki$pose(CallbackInfo ci) {
		if (slaviki$down > 0) {
			slaviki$down--;
		}
		if (Down.lies((Player) (Object) this) && !isPassenger() && !isInWater()) {
			setPose(Pose.SWIMMING);
			ci.cancel();
			return;
		}
		if (slaviki$crawl && Crawl.allowed((Player) (Object) this)) {
			setPose(Pose.SWIMMING);
			ci.cancel();
		}
	}

	/** Ползком не слышно ни игрокам, ни сенсорам */
	@Inject(method = "getMovementEmission", at = @At("HEAD"), cancellable = true)
	private void slaviki$quiet(CallbackInfoReturnable<Entity.MovementEmission> cir) {
		if (onGround() && isVisuallyCrawling()) {
			cir.setReturnValue(Entity.MovementEmission.NONE);
		}
	}
}
