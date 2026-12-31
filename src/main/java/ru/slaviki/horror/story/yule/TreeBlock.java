package ru.slaviki.horror.story.yule;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.story.StoryInit;

/** Ёлка у вышки: два блока, третий - макушка. Игрушки общие на всю группу, каждые три приносят свёрток. Огни - лампа сети. */
public class TreeBlock extends CopperBulbBlock {
	public static final MapCodec<TreeBlock> CODEC = simpleCodec(TreeBlock::new);
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	/** Сколько троек игрушек висит */
	public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, 4);
	private static final VoxelShape LOW = Block.box(3, 0, 3, 13, 16, 13), HIGH = Block.box(4, 0, 4, 12, 16, 12);

	public TreeBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(HALF, DoubleBlockHalf.LOWER).setValue(STAGE, 0));
	}

	@Override
	public MapCodec<? extends CopperBulbBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(HALF, STAGE);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(HALF) == DoubleBlockHalf.LOWER ? LOW : HIGH;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos up = context.getClickedPos().above();
		return up.getY() < context.getLevel().getMaxBuildHeight() && context.getLevel().getBlockState(up).canBeReplaced(context)
				&& defaultBlockState().canSurvive(context.getLevel(), context.getClickedPos()) ? defaultBlockState() : null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), 3);
		if (level instanceof ServerLevel server) {
			dress(server, pos, state);
		}
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return state.getValue(HALF) == DoubleBlockHalf.UPPER ? level.getBlockState(pos.below()).is(this) : Block.canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		boolean low = state.getValue(HALF) == DoubleBlockHalf.LOWER;
		if (from == (low ? Direction.UP : Direction.DOWN)) {
			return other.is(this) && other.getValue(HALF) != state.getValue(HALF) ? state : Blocks.AIR.defaultBlockState();
		}
		return low && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	/** Нижний блок ближайшей ёлки. null - рядом нет ни одной */
	public static BlockPos near(ServerLevel level, BlockPos at, int radius) {
		BlockPos best = null;
		for (int cx = at.getX() - radius >> 4; cx <= at.getX() + radius >> 4; cx++) {
			for (int cz = at.getZ() - radius >> 4; cz <= at.getZ() + radius >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				for (int i = 0; chunk != null && i < chunk.getSectionsCount(); i++) {
					int y = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
					if (y > at.getY() + radius || y + 15 < at.getY() - radius || !chunk.getSection(i).maybeHas(state -> state.getBlock() instanceof TreeBlock)) {
						continue;
					}
					for (BlockPos pos : BlockPos.betweenClosed(cx << 4, y, cz << 4, (cx << 4) + 15, y + 15, (cz << 4) + 15)) {
						BlockState state = chunk.getBlockState(pos);
						if (state.getBlock() instanceof TreeBlock && state.getValue(HALF) == DoubleBlockHalf.LOWER && pos.closerThan(at, radius)
								&& (best == null || pos.distSqr(at) < best.distSqr(at))) {
							best = pos.immutable();
						}
					}
				}
			}
		}
		return best;
	}

	@Override
	protected void onRemove(BlockState state, Level any, BlockPos pos, BlockState next, boolean moved) {
		if (any instanceof ServerLevel level && !next.is(this) && state.getValue(HALF) == DoubleBlockHalf.LOWER) {
			while (Yule.takeFace(level, pos) instanceof ItemStack face) {
				popResource(level, pos, face);
			}
		}
		super.onRemove(state, any, pos, next, moved);
	}

	/** Показать столько игрушек, сколько повесила группа */
	private static void dress(ServerLevel level, BlockPos low, BlockState state) {
		int stage = Yule.of(level.getServer()).hung() / 3;
		for (BlockPos at : new BlockPos[]{low, low.above()}) {
			BlockState now = level.getBlockState(at);
			if (now.is(state.getBlock()) && now.getValue(STAGE) != stage) {
				level.setBlock(at, now.setValue(STAGE, stage), 2);
			}
		}
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level any, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(StoryInit.TOY)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (any instanceof ServerLevel level) {
			BlockPos low = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
			Yule yule = Yule.of(level.getServer());
			int kind = stack.getOrDefault(StoryInit.TOY_KIND, 0);
			if (!yule.hang(kind)) {
				player.displayClientMessage(Component.translatable("message.slaviki_story.toy_there"), true);
				return ItemInteractionResult.CONSUME;
			}
			yule.signed(kind, player.getScoreboardName());
			stack.consume(1, player);
			level.playSound(null, low, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, .8f + .05f * yule.hung());
			dress(level, low, state);
			if (yule.hung() % 3 == 0) {
				Yule.leave(level, low, false);
			}
			for (ServerPlayer each : level.getServer().getPlayerList().getPlayers()) {
				each.displayClientMessage(count(yule), true);
			}
		}
		return ItemInteractionResult.sidedSuccess(any.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level any, BlockPos pos, Player player, BlockHitResult hit) {
		if (any instanceof ServerLevel level) {
			BlockPos low = state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
			dress(level, low, state);
			ItemStack face = Yule.takeFace(level, low);
			if (face != null) {
				if (!player.addItem(face)) {
					player.drop(face, false);
				}
				level.playSound(null, low, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, .5f);
				player.displayClientMessage(Component.translatable("message.slaviki_story.face_off"), true);
				return InteractionResult.CONSUME;
			}
			Component whose = Yule.of(level.getServer()).whose();
			player.displayClientMessage(whose == null ? count(Yule.of(level.getServer())) : count(Yule.of(level.getServer())).copy().append(". ").append(whose), true);
		}
		return InteractionResult.sidedSuccess(any.isClientSide);
	}

	private static Component count(Yule yule) {
		return yule.hung() >= Yule.TOYS ? Component.translatable("message.slaviki_story.toys_all") : Component.translatable("message.slaviki_story.toys", yule.hung(), Yule.TOYS);
	}
}
