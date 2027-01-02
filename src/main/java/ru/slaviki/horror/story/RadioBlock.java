package ru.slaviki.horror.story;

import java.util.function.BiConsumer;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Стационарная ламповая рация. ПКМ открывает станцию ({@link RadioStation}).
 * Говорит через неё модуль голоса: слышно, если {@link #hears}; кому передавать - {@link Towers#linked}.
 */
public class RadioBlock extends DeviceBlock {
	public static final MapCodec<RadioBlock> CODEC = simpleCodec(RadioBlock::new);
	/** Тумблер. Без тока (LIT = false) рация молчит, даже если тумблер включён. */
	public static final BooleanProperty ON = BooleanProperty.create("on");
	public static final int CHANNELS = 4;
	/** Канал теперь один на всех. Свойство осталось, чтобы станции старых миров загружались; на связь оно не влияет. */
	public static final IntegerProperty CHANNEL = IntegerProperty.create("channel", 1, CHANNELS);
	/** Что сейчас показывает стрелка, чтобы это видели и без экрана */
	public static final IntegerProperty METER = IntegerProperty.create("meter", 0, 3);

	/** Шипение включённой станции. Ставит клиент, на сервере звуков-петель нет */
	public static BiConsumer<Level, BlockPos> hiss = (level, pos) -> {
	};

	public RadioBlock(Properties properties) {
		super(properties, Block.box(0, 0, 3, 16, 14, 15), Block.box(1, 0, 0, 13, 14, 16));
		registerDefaultState(defaultBlockState().setValue(ON, false).setValue(CHANNEL, 1).setValue(METER, 0));
	}

	@Override
	protected MapCodec<RadioBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(ON, CHANNEL, METER);
	}

	/** Включена и под током */
	public static boolean hears(BlockState state) {
		return state.getBlock() instanceof RadioBlock && state.getValue(ON) && state.getValue(LIT);
	}

	/** Канал группы вышек по её номеру вида; у старых построек номера нет */
	public static int wave(int variant) {
		return variant <= 0 ? 1 : (variant - 1) % CHANNELS + 1;
	}

	/** Живая рация, в которую можно говорить с этого места. null - нет такой. Состояние блока знает и клиент. */
	public static BlockPos near(Level level, Vec3 at) {
		BlockPos best = null;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at).offset(-3, -2, -3), BlockPos.containing(at).offset(3, 2, 3))) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && hears(level.getBlockState(pos)) && (best == null || pos.distToCenterSqr(at) < best.distToCenterSqr(at))) {
				best = pos.immutable();
			}
		}
		return best != null && best.distToCenterSqr(at) < 3 * 3 ? best : null;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player instanceof ServerPlayer server) {
			RadioStation.open(server, pos);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? createTickerHelper(type, StoryInit.DEVICE, (world, pos, now, entity) -> hiss.accept(world, pos)) : null;
	}
}
