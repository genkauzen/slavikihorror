package ru.slaviki.horror.hide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.*;

public final class CoverBlock extends Block {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty TOP = BooleanProperty.create("upper");
	final int kind;

	CoverBlock(int kind, Block material) {
		super(Properties.of().strength(2).sound(material.defaultBlockState().getSoundType()).dynamicShape().noOcclusion().isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false));
		this.kind = kind;
		registerDefaultState(defaultBlockState().setValue(TOP, false).setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, TOP);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockPos pos = ctx.getClickedPos();
		if (kind == HideInit.LOCKER && (pos.getY() + 1 >= ctx.getLevel().getMaxBuildHeight()
				|| !ctx.getLevel().getBlockState(pos.above()).canBeReplaced(ctx))) return null;
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity who, ItemStack stack) {
		if (kind == HideInit.LOCKER) level.setBlock(pos.above(), state.setValue(TOP, true), UPDATE_ALL);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos near) {
		if (kind == HideInit.LOCKER && side == (state.getValue(TOP) ? Direction.DOWN : Direction.UP)
				&& other != state.cycle(TOP)) return Blocks.AIR.defaultBlockState();
		return state;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (!level.isClientSide && player.isCreative() && state.getValue(TOP) && level.getBlockState(pos.below()).is(this))
			level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), 35);
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override protected BlockState rotate(BlockState state, Rotation turn) {
		return state.setValue(FACING, turn.rotate(state.getValue(FACING)));
	}

	@Override protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
		if (ctx instanceof EntityCollisionContext ec && ec.getEntity() instanceof Player player && HideInit.pose(player) == kind) return Shapes.empty();
		return Shapes.block();
	}
}
