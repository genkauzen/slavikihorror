package ru.slaviki.horror.story;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Латунный тумблер: лампы своей комнаты. Несколько на одну комнату работают как проходные. */
public class LightSwitchBlock extends WallDeviceBlock {
	public static final MapCodec<LightSwitchBlock> CODEC = simpleCodec(LightSwitchBlock::new);
	public static final BooleanProperty ON = BooleanProperty.create("on");

	public LightSwitchBlock(Properties properties) {
		super(properties, Block.box(5, 4, 13, 11, 12, 16));
		registerDefaultState(defaultBlockState().setValue(ON, true));
	}

	@Override
	protected MapCodec<LightSwitchBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(ON);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			Towers towers = Towers.of(server.serverLevel());
			Towers.Tower tower = towers.byDevice(pos);
			if (tower != null) {
				server.serverLevel().playSound(null, pos, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .7f, 1);
				towers.toggle(server.serverLevel(), tower, pos);
				Component why = Towers.why(server.serverLevel(), tower);
				if (why != null) {
					player.displayClientMessage(why, true);
				}
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
