package ru.slaviki.horror.home;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import ru.slaviki.horror.api.Locks;

/** Дверь открывают медленно, со скрипом. Клиенты растягивают поворот, для сервера проём свободен сразу. */
public final class SlowDoors {
	private SlowDoors() {
	}

	/** Щель: столько тиков приоткрывается, стоит и закрывается; градусы поворота створки */
	public static final int AJAR_OPEN = 30, AJAR_HOLD = 34, AJAR_CLOSE = 22;
	public static final float AJAR_ANGLE = 12;

	/** Общая проверка для всех, кто двигает дверь сам: деревянная, закрытая, не на замке */
	private static boolean mayMove(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof DoorBlock && DoorBlock.isWoodenDoor(state) && !state.getValue(DoorBlock.OPEN)
				&& !Locks.locked(level, state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos : pos.below());
	}

	/**
	 * Приоткрыть на щель и тут же закрыть. Только картинка и тихий скрип: блок не меняется,
	 * пройти нельзя, а всё, что игрок сделает с дверью в это время, остаётся в силе. low - нижняя половина.
	 */
	public static boolean ajar(ServerLevel level, BlockPos low) {
		if (!mayMove(level, low)) {
			return false;
		}
		HomeNet.Ajar ajar = new HomeNet.Ajar(low.immutable());
		PlayerLookup.tracking(level, low).forEach(player -> HomeNet.send(player, ajar));
		level.playSound(null, low, HomeInit.CREAK, SoundSource.BLOCKS, .42f, .65f + level.random.nextFloat() * .05f);
		return true;
	}

	/** Щель закрывается: чуть слышно, если дверь за это время никто не тронул */
	public static void shut(ServerLevel level, BlockPos low) {
		if (ru.slaviki.horror.park.Atlas.live(level, low) && mayMove(level, low)) {
			level.playSound(null, low, HomeInit.CREAK, SoundSource.BLOCKS, .26f, .92f);
		}
	}

	/** Деревянная закрытая дверь; pos - любая её половина. false - открывать нечего */
	public static boolean open(ServerLevel level, BlockPos pos, Entity who, int ticks) {
		BlockState state = level.getBlockState(pos);
		if (!mayMove(level, pos)) {
			return false;
		}
		BlockPos low = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
		HomeNet.Slow slow = new HomeNet.Slow(low.immutable(), ticks);
		PlayerLookup.tracking(level, low).forEach(player -> HomeNet.send(player, slow));
		// без щелчка обычной двери: только петли. Вторую половину откроет сам блок.
		level.setBlock(low, level.getBlockState(low).setValue(DoorBlock.OPEN, true), 10);
		level.playSound(null, low, HomeInit.CREAK, SoundSource.BLOCKS, .7f, (ticks < 10 ? 1.1f : .62f) + level.random.nextFloat() * .1f);
		level.gameEvent(who, GameEvent.BLOCK_OPEN, low);
		return true;
	}
}
