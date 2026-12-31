package ru.slaviki.horror.voice.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.SoundType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import ru.slaviki.horror.voice.Voice;

/** Всё, что звучит рядом с включённой на передачу рацией или с камерой, в которую смотрят, уходит дальше */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	/** reached - ближе скольких блоков звук игра и так разослала всем */
	@Unique
	private void slaviki_radio$heard(Entity source, double x, double y, double z, Holder<SoundEvent> sound, SoundSource kind, float volume, float pitch, long seed, double reached) {
		Voice voice = Voice.current();
		if (voice != null) {
			voice.sound((ServerLevel) (Object) this, source, x, y, z, sound, kind, volume, pitch, seed, reached);
		}
	}

	@Inject(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V", at = @At("HEAD"))
	private void slaviki_radio$point(Player except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource kind, float volume, float pitch, long seed, CallbackInfo info) {
		slaviki_radio$heard(except, x, y, z, sound, kind, volume, pitch, seed, Double.MAX_VALUE);
	}

	@Inject(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/Holder;Lnet/minecraft/sounds/SoundSource;FFJ)V",
			at = @At("HEAD"))
	private void slaviki_radio$entity(Player except, Entity source, Holder<SoundEvent> sound, SoundSource kind, float volume, float pitch, long seed, CallbackInfo info) {
		slaviki_radio$heard(source, source.getX(), source.getY(), source.getZ(), sound, kind, volume, pitch, seed, Double.MAX_VALUE);
	}

	/** Взрыв уходит клиентам своим пакетом, мимо playSeededSound */
	@Inject(method = "explode", at = @At("TAIL"))
	private void slaviki_radio$explosion(Entity source, DamageSource damage, ExplosionDamageCalculator calculator, double x, double y, double z, float radius, boolean fire,
			Level.ExplosionInteraction interaction, ParticleOptions small, ParticleOptions large, Holder<SoundEvent> sound, CallbackInfoReturnable<Explosion> info) {
		slaviki_radio$heard(null, x, y, z, sound, SoundSource.BLOCKS, 4, .7f, 0, 64);
	}

	/** Сломанный блок - тоже */
	@Inject(method = "levelEvent", at = @At("HEAD"))
	private void slaviki_radio$broken(Player except, int type, BlockPos at, int data, CallbackInfo info) {
		if (type == LevelEvent.PARTICLES_DESTROY_BLOCK) {
			SoundType sound = Block.stateById(data).getSoundType();
			slaviki_radio$heard(except, at.getX() + .5, at.getY() + .5, at.getZ() + .5, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound.getBreakSound()), SoundSource.BLOCKS,
					(sound.getVolume() + 1) / 2, sound.getPitch() * .8f, 0, Double.MAX_VALUE);
		}
	}

	/** Обычный фейерверк хлопает у клиентов по этому событию, без звукового пакета */
	@Inject(method = "broadcastEntityEvent", at = @At("HEAD"))
	private void slaviki_radio$firework(Entity entity, byte event, CallbackInfo info) {
		Voice voice = Voice.current();
		if (voice != null && event == EntityEvent.FIREWORKS_EXPLODE && entity instanceof FireworkRocketEntity) {
			voice.silent((ServerLevel)(Object)this, null, entity.position(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.AMBIENT, 4, 1, Double.MAX_VALUE);
		}
	}

	/** Гром каждый слышит сам на все загруженные участки, по рации он нужен только тем, кто дальше или в другом измерении */
	@Inject(method = "addFreshEntity", at = @At("HEAD"))
	private void slaviki_radio$thunder(Entity entity, CallbackInfoReturnable<Boolean> info) {
		Voice voice = Voice.current();
		if (voice != null && entity instanceof LightningBolt) {
			voice.air.overheard((ServerLevel) (Object) this, null, entity.getX(), entity.getY(), entity.getZ(), BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.LIGHTNING_BOLT_THUNDER), SoundSource.WEATHER, 8, .8f, entity.getRandom().nextLong(), 160);
		}
	}
}
