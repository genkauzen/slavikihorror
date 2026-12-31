package ru.slaviki.horror.home;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Кружки на столе, до шести. Над полной идёт пар. Один раз за игру утром их оказывается на одну больше, и над лишней пара нет. */
public final class MugsBlock extends Block {
	public static final int MOST = 6;
	public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, MOST), HOT = IntegerProperty.create("hot", 0, MOST);
	/** Последняя кружка чужая: полная и холодная */
	public static final BooleanProperty EXTRA = BooleanProperty.create("extra");
	/** Где стоит каждая, пиксели. Те же числа в blender/mugs_art.py */
	private static final double[][] SPOTS = {{4.5, 5}, {11, 4}, {8, 8.5}, {3.5, 11.5}, {12.5, 10}, {8.5, 13}};
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 4, 14);

	MugsBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(COUNT, 1).setValue(HOT, 0).setValue(EXTRA, false));
	}

	@Override
	protected MapCodec<? extends Block> codec() {
		return simpleCodec(MugsBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(COUNT, HOT, EXTRA);
	}

	public static BlockState of(int count, int hot) {
		return Tea.MUGS.defaultBlockState().setValue(COUNT, count).setValue(HOT, Math.min(count, hot));
	}

	/** Сколько полных; 0, если это не кружки */
	public static int hot(BlockState state) {
		return state.getBlock() instanceof MugsBlock ? state.getValue(HOT) : 0;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return net.minecraft.world.phys.shapes.Shapes.empty();
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty();
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return from == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	/** Взять кружку: сперва полную */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide) {
			int count = state.getValue(COUNT), hot = state.getValue(HOT);
			boolean strange = state.getValue(EXTRA);
			ItemStack got = new ItemStack(!strange && hot > 0 ? Tea.TEA : Tea.MUG);
			if (strange) {
				player.displayClientMessage(Component.translatable("message.slavikihorror.cold_tea"), true);
			}
			if (!player.addItem(got)) {
				player.drop(got, false);
			}
			int left = strange ? hot : Math.max(0, hot - 1);
			level.setBlock(pos, count == 1 ? Blocks.AIR.defaultBlockState() : state.setValue(COUNT, count - 1).setValue(HOT, Math.min(left, count - 1)).setValue(EXTRA, false), 3);
			level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, .4f, 1.7f);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Поставить ещё одну на стол или к остальным. false - некуда */
	static boolean put(Level level, BlockPos clicked, Direction face, boolean full) {
		BlockState old = level.getBlockState(clicked);
		BlockPos pos = old.getBlock() instanceof MugsBlock ? clicked : clicked.relative(face);
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof MugsBlock) {
			int count = state.getValue(COUNT);
			if (count >= MOST || state.getValue(EXTRA)) {
				return false;
			}
			state = state.setValue(COUNT, count + 1).setValue(HOT, state.getValue(HOT) + (full ? 1 : 0));
		} else {
			state = of(1, full ? 1 : 0);
			if (face != Direction.UP || !level.getBlockState(pos).canBeReplaced() || !state.canSurvive(level, pos)) {
				return false;
			}
		}
		if (!level.isClientSide) {
			level.setBlock(pos, state, 3);
			level.playSound(null, pos, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, .5f, 1.5f);
		}
		return true;
	}

	/** Ночью прибавилась ещё одна. false - некуда */
	public static boolean strange(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof MugsBlock) || state.getValue(COUNT) >= MOST || state.getValue(EXTRA)) {
			return false;
		}
		return level.setBlock(pos, state.setValue(COUNT, state.getValue(COUNT) + 1).setValue(EXTRA, true), 3);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		List<ItemStack> all = new ArrayList<>();
		for (int i = 0; i < state.getValue(COUNT); i++) {
			all.add(new ItemStack(Tea.MUG));
		}
		return all;
	}

	@Override
	public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
		return new ItemStack(Tea.MUG);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		for (int i = 0; i < state.getValue(HOT); i++) {
			if (random.nextInt(5) == 0) {
				level.addParticle(ParticleTypes.WHITE_SMOKE, pos.getX() + SPOTS[i][0] / 16, pos.getY() + .24, pos.getZ() + SPOTS[i][1] / 16, 0, .012, 0);
			}
		}
	}
}
