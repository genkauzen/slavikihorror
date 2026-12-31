package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Генератор: три гнезда под детали, бак и заводная ручка. Детали и уголь - ПКМ предметом, ручка - пустой рукой. */
public class GeneratorBlock extends DeviceBlock {
	public static final MapCodec<GeneratorBlock> CODEC = simpleCodec(GeneratorBlock::new);
	public static final BooleanProperty COIL = BooleanProperty.create("coil");
	public static final BooleanProperty LAMP = BooleanProperty.create("lamp");
	public static final BooleanProperty FUSE = BooleanProperty.create("fuse");

	/** Уровень в окошке бака, четвертями */
	public static final IntegerProperty FUEL = IntegerProperty.create("fuel", 0, 4);

	public GeneratorBlock(Properties properties) {
		super(properties, Block.box(0, 0, 1, 16, 15, 15), Block.box(1, 0, 0, 15, 15, 16));
		registerDefaultState(defaultBlockState().setValue(COIL, false).setValue(LAMP, false).setValue(FUSE, false).setValue(FUEL, 0));
	}

	@Override
	protected MapCodec<GeneratorBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(COIL, LAMP, FUSE, FUEL);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!Generator.accepts(stack)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (player instanceof ServerPlayer server) {
			Generator.insert(server, pos, stack);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			if (server.isShiftKeyDown()) {
				Generator.stop(server, pos);
			} else {
				Generator.crank(server, pos);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Работающий дрожит: его рисует DeviceRenderer */
	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return state.getValue(LIT) ? RenderShape.ENTITYBLOCK_ANIMATED : RenderShape.MODEL;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(LIT)) {
			level.addParticle(ParticleTypes.SMOKE, pos.getX() + .5 + (random.nextDouble() - .5) * .2, pos.getY() + 1.05, pos.getZ() + .5 + (random.nextDouble() - .5) * .2, 0, .04, 0);
		}
	}
}
