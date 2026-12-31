package ru.slaviki.horror.signal;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.night.Storm;

/**
 * Колокольчик на леске между двумя колышками. Звенит от любого, кто прошёл: от друга, зайца, порыва метели и от Intruder.
 * На Shift человек перешагивает. Он тоже учится: задев эту леску трижды, дальше перешагивает и он.
 */
public class BellLine extends Block {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	public static final BooleanProperty RINGS = BooleanProperty.create("rings");
	/** Сколько раз её задел он */
	public static final IntegerProperty KNOWN = IntegerProperty.create("known", 0, 3);
	private static final MapCodec<BellLine> CODEC = simpleCodec(BellLine::new);
	private static final VoxelShape X = box(0, 0, 6, 16, 9, 10), Z = box(6, 0, 0, 10, 9, 16);
	private static final int SWINGS = 26;
	/** На сколько блоков звон слышит он, когда леску задел человек. Людям слышно на 40. */
	private static final double LOUD = 26;

	public BellLine(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X).setValue(RINGS, false).setValue(KNOWN, 0));
	}

	@Override
	protected MapCodec<BellLine> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, RINGS, KNOWN);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// леска поперёк взгляда: ставишь лицом к проходу, она его перегораживает
		return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getClockWise().getAxis());
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(AXIS) == Direction.Axis.X ? X : Z;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction side, BlockState next, LevelAccessor level, BlockPos pos, BlockPos nextPos) {
		return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
		if (!(level instanceof ServerLevel server) || state.getValue(RINGS) || !(entity instanceof LivingEntity) || entity.isSpectator()
				|| !state.getShape(level, pos).bounds().move(pos).intersects(entity.getBoundingBox())) {
			return;
		}
		if (entity instanceof Intruder) {
			int known = state.getValue(KNOWN);
			if (known >= 3) {
				return;       // выучил
			}
			state = state.setValue(KNOWN, known + 1);
		} else if (entity instanceof Player && entity.isShiftKeyDown()) {
			return;
		}
		ring(server, pos, state, entity);
	}

	static void ring(ServerLevel level, BlockPos pos, BlockState state, Entity by) {
		level.setBlock(pos, state.setValue(RINGS, true), 2);
		level.scheduleTick(pos, state.getBlock(), SWINGS);
		level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.5f, 1.85f + level.random.nextFloat() * .1f);
		if (by instanceof Player player) {
			Noise.make(level, pos.getCenter(), player, LOUD);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(RINGS)) {
			level.setBlock(pos, state.setValue(RINGS, false), 2);
		}
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	/** Порыв метели звенит сам: не каждый звон - гость */
	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (!state.getValue(RINGS) && Storm.force(level, 1) > .5f && level.canSeeSky(pos)) {
			ring(level, pos, state, null);
		}
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		boolean turns = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
		return turns ? state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X) : state;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state;
	}
}
