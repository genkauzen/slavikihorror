package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import ru.slaviki.horror.story.Towers;

/**
 * Прибор с тумблером, которому нужен ток. ON - как стоит тумблер, LIT - работает на самом деле.
 * Работающий записан в Running, пока загружен.
 */
public abstract class PluggedEntity extends BlockEntity {
	public static final BooleanProperty ON = BooleanProperty.create("on");
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	/** Как часто проверяется ток */
	static final int STEP = 10;
	/** Дальше по земле от кабины провода не тянутся */
	private static final int REACH = 14;

	private final Running running;

	PluggedEntity(BlockEntityType<?> type, Running running, BlockPos pos, BlockState state) {
		super(type, pos, state);
		this.running = running;
	}

	/** Есть ли ток от вышки: та же проверка, что у сцен Intruder */
	static boolean mains(ServerLevel level, BlockPos pos) {
		Towers.Tower tower = Towers.of(level).near(pos, REACH);
		return tower != null && tower.alive();
	}

	boolean fed(ServerLevel level) {
		return mains(level, worldPosition);
	}

	/** Привести LIT в соответствие с тумблером и током */
	public void refresh() {
		if (level instanceof ServerLevel server) {
			BlockState state = getBlockState();
			boolean lit = state.getValue(ON) && fed(server);
			if (lit != state.getValue(LIT)) {
				server.setBlock(worldPosition, state.setValue(LIT, lit), Block.UPDATE_ALL);
			}
		}
	}

	void tick() {
		if (Math.floorMod(level.getGameTime() + worldPosition.hashCode(), STEP) == 0) {
			refresh();
		}
	}

	/** Записан ли прибор как работающий */
	boolean runs(BlockState state) {
		return state.getValue(LIT);
	}

	private void track() {
		if (level != null) {
			running.set(level, worldPosition, this, !isRemoved() && runs(getBlockState()));
		}
	}

	@Override
	public void clearRemoved() {
		super.clearRemoved();
		track();
	}

	@SuppressWarnings("deprecation")
	@Override
	public void setBlockState(BlockState state) {
		super.setBlockState(state);
		track();
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		track();
	}
}
