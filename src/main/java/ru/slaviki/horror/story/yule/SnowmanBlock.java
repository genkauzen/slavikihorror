package ru.slaviki.horror.story.yule;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.StoryInit;

/**
 * Снеговик. Пока на него никто не смотрит, он поворачивается к Intruder, если тот рядом, а больше ничего не делает:
 * поставленный у дома показывает, с какой стороны ждать. Никакой подсказки нет, об этом пишет детская записка в Выселках.
 * Иногда один за ночь подходит к окну ({@link Frosty}), пока на нём ведро.
 */
public class SnowmanBlock extends BaseEntityBlock {
	/** Восьмушки круга по часовой, 0 - лицом на север */
	public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 7);
	/** Что на нём осталось: 3 - ведро, морковь и шарф, 2 - без ведра, 1 - один шарф, 0 - голый снег */
	public static final IntegerProperty DRESS = IntegerProperty.create("dress", 0, 3);
	public static final int ALL = 3;
	private static final double FEELS = 72;
	private static final int EVERY = 30;
	private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 27, 14);
	private static final Map<ServerLevel, Set<BlockPos>> LOADED = new WeakHashMap<>();

	public SnowmanBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(TURN, 0).setValue(DRESS, ALL));
	}

	public static void init() {
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Eyes) {
				LOADED.computeIfAbsent(level, l -> new HashSet<>()).add(entity.getBlockPos().immutable());
			}
		});
		ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Eyes) {
				LOADED.getOrDefault(level, Set.of()).remove(entity.getBlockPos());
			}
		});
	}

	/** Загруженные снеговики не дальше radius */
	public static List<BlockPos> near(ServerLevel level, Vec3 at, double radius) {
		return LOADED.getOrDefault(level, Set.of()).stream().filter(pos -> pos.getCenter().closerThan(at, radius)).toList();
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(SnowmanBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(TURN, DRESS);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean isPathfindable(BlockState state, net.minecraft.world.level.pathfinder.PathComputationType type) {
		return false;
	}

	/** Куда смотреть из from на to */
	public static int turn(Vec3 from, Vec3 to) {
		return Math.floorMod(Math.round((float) Math.toDegrees(Mth.atan2(to.x - from.x, from.z - to.z)) / 45), 8);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockPos pos = context.getClickedPos();
		if (!context.getLevel().getBlockState(pos.above()).canBeReplaced(context)) {
			return null;
		}
		BlockState state = defaultBlockState().setValue(TURN, Math.floorMod(Math.round(context.getRotation() / 45), 8));
		return state.canSurvive(context.getLevel(), pos) ? state : null;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(TURN, rotation.rotate(state.getValue(TURN), 8));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.setValue(TURN, mirror.mirror(state.getValue(TURN), 8));
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return from == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	/** Пустой рукой: снять ведро, потом морковь, потом шарф. Всё лежит у ног, следующий клик одевает обратно */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty()) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide) {
			int left = state.getValue(DRESS), now = left == 0 ? ALL : left - 1;
			level.setBlock(pos, state.setValue(DRESS, now), 3);
			var sound = left == ALL || now == ALL ? SoundType.LANTERN : left == 2 ? SoundType.SNOW : SoundType.WOOL;
			level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, .7f, now == ALL ? 1 : .8f);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel server) {
			Feast.of(server.getServer()).frosty.broken(server, pos);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Eyes(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, StoryInit.EYES, (l, pos, own, eyes) -> {
			if (Math.floorMod(l.getGameTime() + pos.getX() * 7L + pos.getZ() * 3L, EVERY) == 0) {
				look((ServerLevel) l, pos, own);
			}
		});
	}

	/** Повернуться, пока никто не видит. Со скрипом снега: его слышно за спиной */
	public static void look(ServerLevel level, BlockPos pos, BlockState state) {
		if (Feast.of(level.getServer()).frosty.leads(pos)) {
			return;       // этот сегодня смотрит в ваше окно
		}
		Director director = Director.of(level.getServer());
		Intruder body = director == null ? null : director.body();
		if (body == null || body.level() != level || body.isRemoved()) {
			return;
		}
		Vec3 here = Vec3.atBottomCenterOf(pos);
		double far = body.position().distanceTo(here);
		if (far > FEELS || far < 1.5) {
			return;
		}
		int want = turn(here, body.position());
		if (want != state.getValue(TURN) && !Sight.anyoneSees(level, here)) {
			level.setBlock(pos, state.setValue(TURN, want), 2);
			level.playSound(null, pos, SoundEvents.SNOW_STEP, SoundSource.BLOCKS, .35f, .6f);
		}
	}

	/** Ничего не хранит: по ней сервер знает, где стоят снеговики, и даёт им такт */
	public static class Eyes extends BlockEntity {
		public Eyes(BlockPos pos, BlockState state) {
			super(StoryInit.EYES, pos, state);
		}
	}
}
