package ru.slaviki.horror.gear;

import java.util.List;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Камера на штативе. Ноги - модель блока, голова поворачивается отдельно, см. client/TripodRenderer. */
public class TripodBlock extends BaseEntityBlock {
	/** Остался в сохранённых мирах: камера больше не светит, штатив гасит его сам */
	public static final BooleanProperty LIT = BlockStateProperties.LIT;
	private static final MapCodec<TripodBlock> CODEC = simpleCodec(TripodBlock::new);
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

	public TripodBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(LIT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}

	static void unlight(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof TripodBlock) {
			level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL);
		}
	}

	/** С предметом в руке игра не отдаёт Shift+ПКМ блоку, поэтому наклон ловим раньше неё */
	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator() || !player.getAbilities().mayBuild
					|| !(level.getBlockEntity(hit.getBlockPos()) instanceof TripodEntity camera)) {
				return InteractionResult.PASS;
			}
			if (camera.headless() || camera.gripped()) {
				return InteractionResult.FAIL;
			}
			if (!level.isClientSide) {
				camera.nextTilt();
				level.playSound(null, hit.getBlockPos(), Things.CAMERA_TILT, SoundSource.BLOCKS, .5f, 1);
				player.displayClientMessage(Component.translatable("message.slaviki_gear.tilt", (int) -camera.pitch()), true);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
	}

	@Override
	protected MapCodec<TripodBlock> codec() {
		return CODEC;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new TripodEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, Things.TRIPOD_ENTITY, (world, pos, now, camera) -> camera.tick());
	}

	/** Смотрит туда же, куда человек, который её ставит, то есть спиной к нему */
	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		if (placer != null && level.getBlockEntity(pos) instanceof TripodEntity camera) {
			camera.turn(placer.getYRot());
		}
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof TripodEntity camera)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (camera.headless() || camera.gripped()) {
			return ItemInteractionResult.FAIL;      // камера не на штативе, а у него в руке
		}
		if (camera.refill(stack, player)) {
			return ItemInteractionResult.sidedSuccess(level.isClientSide);
		}
		if (stack.is(Things.TABLET)) {
			if (player instanceof ServerPlayer server) {
				player.displayClientMessage(Tablets.link(server, stack, camera), true);
			}
			return ItemInteractionResult.sidedSuccess(level.isClientSide);
		}
		return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof TripodEntity camera && !camera.headless()) {
			int percent = Battery.percent(camera.part());
			int number = player instanceof ServerPlayer server ? Tablets.number(server, camera) : camera.number();
			player.displayClientMessage(number > 0 ? Component.translatable("message.slaviki_gear.camera", number, percent)
					: Component.translatable("message.slaviki_gear.camera_free", percent), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!state.is(next.getBlock()) && level instanceof ServerLevel server) {
			GearState.of(server.getServer()).removeCamera(GlobalPos.of(level.dimension(), pos));
		}
		super.onRemove(state, level, pos, next, moved);
	}

	/** Как бы ни сломали пустой штатив, камеру он не отдаёт: только железо, и только один раз */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof TripodEntity camera && camera.headless()
				? List.of(new ItemStack(Items.IRON_NUGGET, 4)) : super.getDrops(state, params);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level, BlockPos pos, BlockPos from) {
		return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, side, neighbor, level, pos, from);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}
}
