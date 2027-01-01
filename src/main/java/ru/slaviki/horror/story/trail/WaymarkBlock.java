package ru.slaviki.horror.story.trail;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.cases.Cases;

/**
 * Столбик тропы: отражатель спереди и сзади отвечает на огонь в руке. Проходя, он залепляет отражатели снегом с ладони:
 * погасший столбик значит, что он тут был. Протёр рукой - снова отвечает, днём снег сползает сам.
 */
public class WaymarkBlock extends PropBlock implements EntityBlock {
	public static final BooleanProperty DARK = BooleanProperty.create("dark");
	/** Провод к следующему столбику оборван и искрит */
	public static final BooleanProperty CUT = BooleanProperty.create("cut");
	/** Середина отражателя над низом блока */
	public static final double PLATE = 16.5 / 16;
	private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 20, 10);

	public WaymarkBlock(Properties properties) {
		super(properties, false);
		registerDefaultState(defaultBlockState().setValue(DARK, false).setValue(CUT, false));
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(WaymarkBlock::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(DARK, CUT);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		return Block.canSupportCenter(level, pos.below(), Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction from, BlockState other, LevelAccessor level, BlockPos pos, BlockPos fromPos) {
		return from == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			BlockPos broken = Trails.broken(server, pos);
			if (broken != null) {
				splice(server, broken, pos, player);
				return InteractionResult.SUCCESS;
			}
		}
		if (!state.getValue(DARK)) {
			return level.isClientSide ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		if (!level.isClientSide) {
			level.setBlock(pos, state.setValue(DARK, false), 3);
			level.playSound(null, pos, SoundEvents.BRUSH_GENERIC, SoundSource.BLOCKS, .6f, 1.2f);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Срастить: одно касание. Искра видна и слышна далеко, и не только своим */
	private static void splice(ServerLevel level, BlockPos broken, BlockPos hand, Player player) {
		boolean mended = ru.slaviki.horror.story.Towers.of(level).splice(level, broken);
		Vec3 at = hand.getCenter().add(0, .7, 0);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 26, .12, .12, .12, .35);
		level.playSound(null, hand, StoryInit.PART, SoundSource.BLOCKS, 1, 1.1f);
		if (player instanceof net.minecraft.server.level.ServerPlayer who) {
			// искра могла остаться от давнего обрыва, который уже починил рассвет
			if (mended) {
				ru.slaviki.horror.story.Story.of(level).spliced(level);
				if (level == level.getServer().overworld()) {
					Cases.of(level.getServer()).spliced(broken);
				}
			}
			var director = ru.slaviki.horror.intruder.Director.of(level.getServer());
			if (director != null) {
				director.rumor(who, who.position(), 5);
			}
		}
	}

	/** Конец провода лежит на снегу и искрит: ночью видно издалека */
	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(CUT) && random.nextInt(3) == 0) {
			Vec3 at = pos.getCenter().add(Vec3.atLowerCornerOf(state.getValue(FACING).getNormal()).scale(1.7)).add(0, -.35, 0);
			for (int i = random.nextInt(7); i >= 0; i--) {
				level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, (random.nextDouble() - .5) * .5, random.nextDouble() * .4, (random.nextDouble() - .5) * .5);
			}
		}
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return state.getValue(DARK) || state.getValue(CUT);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (level.isDay() && !level.isRaining() && random.nextInt(4) == 0) {
			level.setBlock(pos, state.setValue(DARK, false).setValue(CUT, false), 3);
		}
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Reflector(pos, state);
	}

	/** Ничего не хранит: по ней клиент рисует отблеск, а сервер знает, где тропа */
	public static class Reflector extends BlockEntity {
		public Reflector(BlockPos pos, BlockState state) {
			super(StoryInit.REFLECTOR, pos, state);
		}
	}
}
