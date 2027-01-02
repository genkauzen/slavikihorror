package ru.slaviki.horror.fest;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Снежный шар с крошечной вышкой: ПКМ поднимает снег и играет мелодию. */
public class GlobeBlock extends Block {
	public static final MapCodec<GlobeBlock> CODEC = simpleCodec(GlobeBlock::new);
	/** 0 стоит тихо, дальше номер следующей ноты */
	public static final IntegerProperty NOTE = IntegerProperty.create("note", 0, 15);
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 13, 13);
	/** Тихий вальс: полутоны нотного блока (12 = основная), пока без записи шкатулки */
	private static final int[] TUNE = {8, 13, 15, 17, 15, 13, 12, 8, 10, 12, 13, 10, 12, 13, 13};

	public GlobeBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(NOTE, 0));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(NOTE);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide && state.getValue(NOTE) == 0) {
			play((ServerLevel) level, pos, state, 0);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		int note = state.getValue(NOTE);
		if (note >= TUNE.length) {
			level.setBlockAndUpdate(pos, state.setValue(NOTE, 0));
		} else if (note > 0) {
			play(level, pos, state, note);
		}
	}

	private void play(ServerLevel level, BlockPos pos, BlockState state, int note) {
		level.playSound(null, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.RECORDS, .35f, (float) Math.pow(2, (TUNE[note] - 12) / 12.0));
		level.sendParticles(ParticleTypes.SNOWFLAKE, pos.getX() + .5, pos.getY() + .55, pos.getZ() + .5, 3, .12, .1, .12, 0);
		level.setBlockAndUpdate(pos, state.setValue(NOTE, note + 1 > 15 ? 0 : note + 1));
		level.scheduleTick(pos, this, note % 3 == 2 ? 12 : 6);
	}
}
