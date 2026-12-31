package ru.slaviki.horror.story;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Нужна, чтобы сеть узнала о приборе, когда загрузился его кусок мира, и чтобы экран светился в темноте */
public class DeviceEntity extends BlockEntity {
	public DeviceEntity(BlockPos pos, BlockState state) {
		super(StoryInit.DEVICE, pos, state);
	}
}
