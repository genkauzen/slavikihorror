package ru.slaviki.horror.park;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Тонкий столбик посередине блока */
public final class ThinBlock extends Block {
	private final VoxelShape shape;

	public ThinBlock(Properties properties, int from, int high) {
		super(properties);
		shape = Block.box(from, 0, from, 16 - from, high, 16 - from);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shape;
	}
}
