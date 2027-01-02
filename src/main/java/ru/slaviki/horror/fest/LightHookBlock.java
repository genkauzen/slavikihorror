package ru.slaviki.horror.fest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Крючок нити. Провод и лампочки рисует клиент от главного конца. ПКМ по любому концу переключает режим. */
public class LightHookBlock extends BaseEntityBlock {
	public static final MapCodec<LightHookBlock> CODEC = simpleCodec(LightHookBlock::new);
	public static final IntegerProperty COLOR = IntegerProperty.create("color", 0, 4);
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	/** 0 ровно, 1 по очереди, 2 волна, 3 дыхание, 4 выключено */
	public static final int MODES = 5;
	private static final VoxelShape SHAPE = Block.box(5, 5, 5, 11, 11, 11);

	public LightHookBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(COLOR, 4).setValue(LIT, true));
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(COLOR, LIT);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LightHookEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.isClientSide || !(level.getBlockEntity(pos) instanceof LightHookEntity here) || here.other() == null) {
			return InteractionResult.SUCCESS;
		}
		LightHookEntity master = here.master() ? here : level.getBlockEntity(here.other()) instanceof LightHookEntity e ? e : null;
		if (master == null) {
			return InteractionResult.CONSUME;
		}
		int mode = (master.mode() + 1) % MODES;
		master.setMode(mode);
		for (BlockPos end : new BlockPos[]{master.getBlockPos(), master.other()}) {
			BlockState at = level.getBlockState(end);
			if (at.is(this)) {
				level.setBlockAndUpdate(end, at.setValue(LIT, mode != 4));
			}
		}
		level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .4f, 1.6f);
		player.displayClientMessage(Component.translatable("message.slaviki_fest.mode" + mode), true);
		return InteractionResult.CONSUME;
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof LightHookEntity here && here.other() != null && !level.isClientSide) {
			BlockPos other = here.other();
			here.unlink();
			// вторую половину убирает первая; нить возвращается одна
			if (level.getBlockEntity(other) instanceof LightHookEntity mate && mate.other() != null) {
				mate.unlink();
				level.removeBlock(other, false);
			}
			popResource(level, pos, new ItemStack(FestInit.STRINGS[state.getValue(COLOR)]));
		}
		super.onRemove(state, level, pos, next, moved);
	}
}
