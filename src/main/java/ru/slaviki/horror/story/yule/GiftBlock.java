package ru.slaviki.horror.story.yule;

import java.util.List;
import java.util.UUID;

import com.mojang.serialization.MapCodec;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.story.StoryInit;

/**
 * Свёрток у двери. У людских на ленте бирка. У последней обёртки бирки нет: открывший позвал его к себе. Можно не открывать.
 * У тех, что лежат под ёлкой, на бирке имя ({@link Presents}).
 */
public class GiftBlock extends HorizontalDirectionalBlock implements EntityBlock {
	/** Чей свёрток, если он для того, кого среди вас нет */
	public static final UUID NOBODY = Util.NIL_UUID;
	public static final MapCodec<GiftBlock> CODEC = simpleCodec(GiftBlock::new);
	public static final IntegerProperty WRAP = IntegerProperty.create("wrap", 0, 3);
	/** Обёртка без бирки */
	public static final int HIS = 3;
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 9, 13);

	public GiftBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(WRAP, 0));
	}

	@Override
	protected MapCodec<GiftBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, WRAP);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return state.canSurvive(level, pos) ? state : Blocks.AIR.defaultBlockState();
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level any, BlockPos pos, Player player, BlockHitResult hit) {
		if (any instanceof ServerLevel level && player instanceof ServerPlayer who) {
			boolean his = state.getValue(WRAP) == HIS;
			Tag tag = level.getBlockEntity(pos) instanceof Tag one && one.owner != null ? one : null;
			level.removeBlock(pos, false);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + .5, pos.getY() + .4, pos.getZ() + .5, 24, .25, .2, .25, .05);
			level.playSound(null, pos, StoryInit.PAPER, SoundSource.BLOCKS, 1, his ? .7f : 1);
			// подарок общий: чем больше людей рядом, тем он тяжелее
			int people = his || tag != null ? 1 : Mth.clamp((int) level.players().stream().filter(p -> !p.isSpectator() && p.position().closerThan(pos.getCenter(), 24)).count(), 1, 5);
			for (int i = 0; i < people; i++) {
				inside(level, his).forEach(stack -> popResource(level, pos, stack));
			}
			if (tag != null) {
				if (!tag.owner.equals(who.getUUID())) {
					Feast.of(level.getServer()).presents.wrong(level, pos, who);
				}
			} else if (his && Director.of(level.getServer()) != null) {
				Director.of(level.getServer()).invited(who);
			}
		}
		return InteractionResult.sidedSuccess(any.isClientSide);
	}

	public static List<ItemStack> inside(ServerLevel level, boolean his) {
		ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, StoryInit.id(his ? "gifts/his" : "gifts/ours"));
		return level.getServer().reloadableRegistries().getLootTable(key).getRandomItems(new LootParams.Builder(level).create(LootContextParamSets.EMPTY));
	}

	/** Сломать чужой - то же, что открыть */
	@Override
	public BlockState playerWillDestroy(Level any, BlockPos pos, BlockState state, Player player) {
		if (any instanceof ServerLevel level && player instanceof ServerPlayer who && !who.isCreative() && level.getBlockEntity(pos) instanceof Tag tag
				&& tag.owner != null && !tag.owner.equals(who.getUUID())) {
			Feast.of(level.getServer()).presents.wrong(level, pos, who);
		}
		return super.playerWillDestroy(any, pos, state, player);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Tag(pos, state);
	}

	/** Бирка с именем. У обычного свёртка пустая */
	public static class Tag extends BlockEntity {
		private UUID owner;
		private String name = "";

		public Tag(BlockPos pos, BlockState state) {
			super(StoryInit.GIFT_TAG, pos, state);
		}

		/** owner null - стереть */
		public void sign(UUID owner, String name) {
			this.owner = owner;
			this.name = name;
			setChanged();
		}

		/** null - обычный свёрток */
		public UUID owner() {
			return owner;
		}

		public String name() {
			return name;
		}

		@Override
		protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			if (owner != null) {
				tag.putUUID("Owner", owner);
				tag.putString("Name", name);
			}
		}

		@Override
		protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
			name = tag.getString("Name");
		}
	}
}
