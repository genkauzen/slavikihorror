package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Щиток на стене: главный рубильник вышки и предохранитель */
public class FuseBoxBlock extends WallDeviceBlock {
	public static final MapCodec<FuseBoxBlock> CODEC = simpleCodec(FuseBoxBlock::new);
	/** Рубильник поднят */
	public static final BooleanProperty ON = BooleanProperty.create("on");
	public static final BooleanProperty BLOWN = BooleanProperty.create("blown");

	public FuseBoxBlock(Properties properties) {
		super(properties, Block.box(2, 1, 13, 14, 15, 16));
		registerDefaultState(defaultBlockState().setValue(ON, true).setValue(BLOWN, false));
	}

	@Override
	protected MapCodec<FuseBoxBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(ON, BLOWN);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (!stack.is(StoryInit.FUSE) || !state.getValue(BLOWN)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (player instanceof ServerPlayer server) {
			Towers towers = Towers.of(server.serverLevel());
			Towers.Tower tower = towers.byDevice(pos);
			if (tower != null && towers.mend(server.serverLevel(), tower)) {
				stack.consume(1, player);
				say(server, tower);
			}
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			ServerLevel world = server.serverLevel();
			Towers towers = Towers.of(world);
			Towers.Tower tower = towers.byDevice(pos);
			if (tower != null) {
				towers.pull(world, tower);
				say(server, tower);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Что теперь с током */
	private static void say(ServerPlayer player, Towers.Tower tower) {
		Component why = Towers.why(player.serverLevel(), tower);
		player.displayClientMessage(!tower.breaker || why == null ? Component.translatable("message.slaviki_story." + (tower.breaker ? "breaker_up" : "breaker_down")) : why, true);
	}
}
