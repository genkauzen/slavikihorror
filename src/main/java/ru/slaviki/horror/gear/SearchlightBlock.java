package ru.slaviki.horror.gear;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.intruder.Sight;

/** Прожектор на полу или перилах. Светит вдаль, куда повернёшь. Голову рисует client/SearchlightRenderer. */
public class SearchlightBlock extends BaseEntityBlock {
	private static final MapCodec<SearchlightBlock> CODEC = simpleCodec(SearchlightBlock::new);
	/** Восемь сторон по 45 градусов: 0 - юг, 2 - запад, как yaw в игре */
	public static final IntegerProperty FACING = IntegerProperty.create("facing", 0, 7);
	public static final IntegerProperty PITCH = IntegerProperty.create("pitch", 0, 3);
	/** Градусы вниз: с вышки до земли смотреть круто */
	private static final float[] TILTS = {-5, 10, 25, 40};
	/** Ось головы над полом: выше перил в один блок */
	public static final double PIVOT = 18 / 16.;
	/** Дальность луча и косинус половины его раствора, 18 градусов */
	public static final double RANGE = 48;
	private static final double CONE = Math.cos(Math.toRadians(18));
	/** Столько блоков у самого прожектора перила и столбы лучу не помеха, только сплошные стены */
	private static final double OWN = 2;
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 20, 13);

	public SearchlightBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, 0).setValue(PITCH, 1).setValue(PluggedEntity.ON, false).setValue(PluggedEntity.LIT, false));
	}

	public static float yaw(BlockState state) {
		return state.getValue(FACING) * 45;
	}

	public static float pitch(BlockState state) {
		return TILTS[state.getValue(PITCH)];
	}

	public static Vec3 lens(BlockPos pos, BlockState state) {
		return Vec3.atBottomCenterOf(pos).add(0, PIVOT, 0).add(Vec3.directionFromRotation(pitch(state), yaw(state)).scale(.3));
	}

	/** Попадает ли точка в чей-нибудь включённый луч: конус, дальность и стены */
	public static boolean lit(ServerLevel level, Vec3 at) {
		return lit(level, at, null);
	}

	/** Для парной работы напарник должен стоять у того прожектора, который светит на цель. */
	public static boolean lit(ServerLevel level, Vec3 at, Player operator) {
		for (BlockPos pos : Things.BEAMS.at(level)) {
			if (operator != null && !operator.canInteractWithBlock(pos, 2)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof SearchlightBlock) || !state.getValue(PluggedEntity.LIT)) {
				continue;
			}
			Vec3 lens = lens(pos, state), to = at.subtract(lens);
			double far = to.length();
			if (far <= RANGE && far > 0) {
				Vec3 way = to.scale(1 / far);
				if (way.dot(Vec3.directionFromRotation(pitch(state), yaw(state))) >= CONE && open(level, lens, way, far)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean open(ServerLevel level, Vec3 lens, Vec3 way, double far) {
		double own = Math.min(OWN, far);
		for (double step = .25; step <= own; step += .25) {
			BlockPos pos = BlockPos.containing(lens.add(way.scale(step)));
			if (level.getBlockState(pos).isSolidRender(level, pos)) {
				return false;
			}
		}
		return far <= OWN || Sight.clear(level, lens.add(way.scale(own)), lens.add(way.scale(far)));
	}

	/** Следующий наклон */
	public static void tilt(Level level, BlockPos pos, Player player) {
		BlockState state = level.getBlockState(pos).cycle(PITCH);
		level.setBlock(pos, state, Block.UPDATE_ALL);
		level.playSound(null, pos, Things.CAMERA_TILT, SoundSource.BLOCKS, .5f, .8f);
		player.displayClientMessage(Component.translatable("message.slaviki_gear.searchlight.pitch", (int) pitch(state)), true);
	}

	/** С предметом в руке игра не отдаёт Shift+ПКМ блоку, поэтому наклон ловим раньше неё */
	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator() || !player.getAbilities().mayBuild
					|| !(level.getBlockState(hit.getBlockPos()).getBlock() instanceof SearchlightBlock)) {
				return InteractionResult.PASS;
			}
			if (!level.isClientSide) {
				tilt(level, hit.getBlockPos(), player);
			}
			return InteractionResult.sidedSuccess(level.isClientSide);
		});
	}

	@Override
	protected MapCodec<SearchlightBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PITCH, PluggedEntity.ON, PluggedEntity.LIT);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new SearchlightEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, Things.SEARCHLIGHT_ENTITY, (world, pos, now, light) -> light.tick());
	}

	/** Светит туда же, куда смотрит тот, кто ставит */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, Mth.floor((context.getRotation() + 22.5f) / 45) & 7);
		return state.canSurvive(context.getLevel(), context.getClickedPos()) ? state : null;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof SearchlightEntity light) {
			boolean on = !state.getValue(PluggedEntity.ON);
			level.setBlock(pos, state.setValue(PluggedEntity.ON, on), Block.UPDATE_ALL);
			light.refresh();
			level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, .5f, on ? 1.4f : 1.1f);
			player.displayClientMessage(Component.translatable("message.slaviki_gear.searchlight."
					+ (!on ? "off" : level.getBlockState(pos).getValue(PluggedEntity.LIT) ? "on" : "no_power")), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canSupportCenter(level, pos.below(), Direction.UP) || level.getBlockState(pos.below()).getBlock() instanceof TrapDoorBlock;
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

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING), 8));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING), 8));
	}
}
