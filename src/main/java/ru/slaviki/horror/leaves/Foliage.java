package ru.slaviki.horror.leaves;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Intruder;

/** Крона для игрока не стена: сквозь неё продираются, на ней стоят, с высоты её проламывают. Intruder проходит насквозь, прочим мобам листва по-прежнему твёрдая. */
public final class Foliage {
	/** Упал с большей высоты - крона не держит */
	private static final float BREAK_THROUGH = 3;

	private Foliage() {
	}

	/** null - обычная форма блока */
	public static VoxelShape collision(BlockPos pos, CollisionContext context) {
		if (!(context instanceof EntityCollisionContext entity)) {
			return null;
		}
		if (entity.getEntity() instanceof Intruder) {
			return Shapes.empty();
		}
		if (!(entity.getEntity() instanceof Player player)) {
			return null;
		}
		boolean stands = context.isAbove(Shapes.block(), pos, true) && !context.isDescending() && player.fallDistance <= BREAK_THROUGH;
		return stands ? null : Shapes.empty();
	}

	public static void inside(BlockState state, Level level, BlockPos pos, Player player) {
		if (player.isSpectator() || player.getAbilities().flying) {
			return;
		}
		BlockPos eye = BlockPos.containing(player.getEyePosition());
		boolean head = pos.equals(eye);
		boolean main = head || pos.equals(player.blockPosition()) && !(level.getBlockState(eye).getBlock() instanceof LeavesBlock);
		if (player.fallDistance > BREAK_THROUGH) {
			// ветки гасят падение постепенно, один листик с сотни блоков не спасёт
			if (main) {
				player.fallDistance *= .72f;
				player.setDeltaMovement(player.getDeltaMovement().multiply(.9, .8, .9));
				rustle(level, pos, player, .9f);
			}
			return;
		}
		player.makeStuckInBlock(state, new Vec3(.72, .85, .72));
		boolean quiet = player.isShiftKeyDown() || player.isVisuallyCrawling() || player.getPose() == Pose.SWIMMING;
		boolean moving = player.getDeltaMovement().horizontalDistanceSqr() > .0004 || player.getKnownMovement().horizontalDistanceSqr() > .0004;
		if (main && player.tickCount % 8 == 0 && moving) {
			if (player.getKnownMovement().lengthSqr() > .0009 || player.getDeltaMovement().horizontalDistanceSqr() > .0004) {
				rustle(level, pos, player, quiet ? .12f : .45f);
			}
			if (level instanceof ServerLevel sl && player instanceof ServerPlayer p) {
				Noise.make(sl, pos.getCenter(), p, quiet ? 3.5 : 11.0);
			}
		}
	}

	/** Вызывается на обеих сторонах: себе звук играет клиент, остальным сервер */
	private static void rustle(Level level, BlockPos pos, Player player, float volume) {
		level.playSound(player, pos, SoundEvents.AZALEA_LEAVES_HIT, SoundSource.PLAYERS, volume, .75f + level.random.nextFloat() * .3f);
	}
}
