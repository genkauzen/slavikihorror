package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.night.Storm;

/** Вентилятор: сила потока подстраивается под то, что рядом, и меняется на ступень за раз */
public class FanEntity extends PluggedEntity {
	/** Ступень вверх за столько тиков, вниз втрое быстрее */
	static final int RISE = 120;
	private int wait;
	/** Картинка: поворот лопастей и головы, прошлый тик и нынешний */
	private float speed, turn, turned, swing, swung;
	private int age;

	public FanEntity(BlockPos pos, BlockState state) {
		super(Things.FAN_ENTITY, Things.WIND, pos, state);
	}

	@Override
	boolean runs(BlockState state) {
		return state.getValue(FanBlock.POWER) > 0;
	}

	/** К какой силе идёт: без тепла - первая ступень, с теплом - полная, буря отнимает одну */
	private int aim(ServerLevel level) {
		if (!getBlockState().getValue(LIT)) {
			return 0;
		}
		return FanBlock.heat(level, worldPosition) ? Storm.force(level, 1) > .5f ? 3 : 4 : 1;
	}

	@Override
	void tick() {
		super.tick();
		if (!(level instanceof ServerLevel server) || Math.floorMod(level.getGameTime() + worldPosition.hashCode(), STEP) != 0) {
			return;
		}
		int power = getBlockState().getValue(FanBlock.POWER), aim = aim(server);
		if (power == aim) {
			wait = 0;
			return;
		}
		wait += STEP;
		if (power == 0 || wait >= (aim > power ? RISE : RISE / 3)) {
			wait = 0;
			server.setBlock(worldPosition, getBlockState().setValue(FanBlock.POWER, power + (aim > power ? 1 : -1)), Block.UPDATE_ALL);
		}
	}

	@SuppressWarnings("deprecation")
	@Override
	public void setBlockState(BlockState state) {
		boolean moved = state.getValue(FanBlock.POWER) != getBlockState().getValue(FanBlock.POWER) || state.getValue(FanBlock.FACING) != getBlockState().getValue(FanBlock.FACING);
		super.setBlockState(state);
		if (moved && level != null && level.isClientSide) {
			Running.changed.accept(level, worldPosition);
		}
	}

	/** Клиент: гул. Ставит клиентская часть модуля */
	public static java.util.function.Consumer<FanEntity> hum = fan -> {
	};

	/** Клиент: лопасти набирают ход и останавливаются по инерции, голова медленно водит по комнате */
	void spin() {
		BlockState state = getBlockState();
		float full = state.getValue(LIT) ? 26 + 5 * state.getValue(FanBlock.POWER) : 0;
		speed += (full - speed) * (full > speed ? .06f : .025f);
		hum.accept(this);
		turned = turn;
		turn += speed;
		swung = swing;
		if (state.getValue(LIT)) {
			age++;
		}
		swing += ((float) Math.sin(age / 55f) * 32 - swing) * .1f;
		if (turned > 360) {
			turn -= 360;
			turned -= 360;
		}
	}

	public float turn(float partial) {
		return turned + (turn - turned) * partial;
	}

	public float swing(float partial) {
		return swung + (swing - swung) * partial;
	}

	/** 0..1, для звука */
	public float speed() {
		return Math.min(1, speed / 46);
	}
}
