package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** GPS-метка: маячок на полу, виден на карте всем с планшетом */
public class MarkerBlock extends BaseEntityBlock {
	/** Четыре цвета, которые различимы на серо-зелёной карте */
	public enum Color implements StringRepresentable {
		RED(DyeColor.RED, 0xD8503A), YELLOW(DyeColor.YELLOW, 0xE6B840), BLUE(DyeColor.LIGHT_BLUE, 0x5FB4D8), WHITE(DyeColor.WHITE, 0xEDE6D4);

		public final DyeColor dye;
		public final int rgb;

		Color(DyeColor dye, int rgb) {
			this.dye = dye;
			this.rgb = rgb;
		}

		@Override
		public String getSerializedName() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		static Color of(DyeColor dye) {
			for (Color color : values()) {
				if (color.dye == dye) {
					return color;
				}
			}
			return null;
		}
	}

	public static final EnumProperty<Color> COLOR = EnumProperty.create("color", Color.class);
	private static final MapCodec<MarkerBlock> CODEC = simpleCodec(MarkerBlock::new);
	private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 10, 11);

	public MarkerBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(COLOR, Color.RED));
	}

	@Override
	protected MapCodec<MarkerBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(COLOR);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new MarkerEntity(pos, state);
	}

	/** Без имени с наковальни предлагаем подписать сразу. На Shift окно не открывается: ставят на бегу. */
	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		if (level.isClientSide || !(level.getBlockEntity(pos) instanceof MarkerEntity marker)) {
			return;
		}
		marker.changed();
		if (placer instanceof ServerPlayer player && marker.name().isEmpty() && !player.isShiftKeyDown()) {
			marker.awaitName(player);
			GearNet.send(player, new GearNet.AskName(pos));
		}
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof MarkerEntity marker)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (marker.refill(stack, player)) {
			return ItemInteractionResult.sidedSuccess(level.isClientSide);
		}
		if (stack.getItem() instanceof DyeItem dye) {
			Color color = Color.of(dye.getDyeColor());
			if (color == null) {
				player.displayClientMessage(Component.translatable("message.slaviki_gear.marker_colors"), true);
				return ItemInteractionResult.sidedSuccess(level.isClientSide);
			}
			if (color != state.getValue(COLOR)) {
				if (!level.isClientSide) {
					level.setBlockAndUpdate(pos, state.setValue(COLOR, color));
					marker.changed();
					level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1, 1);
					stack.consume(1, player);
				}
				return ItemInteractionResult.sidedSuccess(level.isClientSide);
			}
		}
		return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof MarkerEntity marker) {
			Component name = marker.name().isEmpty() ? Component.translatable("block.slaviki_gear.marker") : Component.literal(marker.name());
			player.displayClientMessage(Component.translatable("message.slaviki_gear.marker", name, (marker.charge() + Things.DAY - 1) / Things.DAY), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
		if (!state.is(next.getBlock()) && level instanceof ServerLevel server) {
			GearState.of(server.getServer()).removeMarker(GlobalPos.of(level.dimension(), pos));
		}
		super.onRemove(state, level, pos, next, moved);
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
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return net.minecraft.world.phys.shapes.Shapes.empty();
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return true;
	}
}
