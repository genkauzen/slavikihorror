package ru.slaviki.horror.gear;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** Прожектор: всё положение в состоянии блока, сущность нужна ради тока и реестра */
public class SearchlightEntity extends PluggedEntity {
	public SearchlightEntity(BlockPos pos, BlockState state) {
		super(Things.SEARCHLIGHT_ENTITY, Things.BEAMS, pos, state);
	}
}
