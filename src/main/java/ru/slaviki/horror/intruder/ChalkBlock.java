package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Число мелом на двери: сколько в доме живёт. Он всегда пишет на одного больше. Рука стирает, мел или уголь убавляет на единицу.
 * Исправили верно - этой ночью он проходит мимо.
 */
public final class ChalkBlock extends Block {
	public static final int MOST = 9;
	/** Куда смотрит исписанная сторона */
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final IntegerProperty COUNT = IntegerProperty.create("count", 1, MOST);
	/** Дверь закрыта. На распахнутой надпись повисла бы в воздухе */
	public static final BooleanProperty SHOWN = BooleanProperty.create("shown");

	ChalkBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(COUNT, 1).setValue(SHOWN, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, COUNT, SHOWN);
	}

	private static boolean flush(BlockGetter level, BlockPos wall, Direction facing) {
		return Block.isFaceFull(level.getBlockState(wall).getCollisionShape(level, wall), facing);
	}

	/** Можно ли писать: за этой клеткой ровная стена или закрытая дверь */
	static boolean room(ServerLevel level, BlockPos at, Direction facing) {
		return level.getBlockState(at).isAir() && flush(level, at.relative(facing.getOpposite()), facing);
	}

	/** Сколько людей он должен был насчитать у этой двери */
	static int lodgers(ServerLevel level, BlockPos at) {
		return (int) level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.blockPosition().closerThan(at, 40)).count();
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return switch (state.getValue(FACING)) {
			case SOUTH -> Block.box(2, 2, 0, 14, 14, .5);
			case EAST -> Block.box(0, 2, 2, .5, 14, 14);
			case WEST -> Block.box(15.5, 2, 2, 16, 14, 14);
			default -> Block.box(2, 2, 15.5, 14, 14, 16);
		};
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean chalk = stack.is(Props.CHALK);
		if (!chalk && !stack.is(Items.CHARCOAL) && !stack.is(Items.COAL)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (level instanceof ServerLevel server) {
			int next = state.getValue(COUNT) == 1 ? MOST : state.getValue(COUNT) - 1;
			level.setBlock(pos, state.setValue(COUNT, next), 3);
			boolean right = next == lodgers(server, pos);
			Roadbook.of(server).counted(server, pos, right);
			level.playSound(null, pos, SoundEvents.CALCITE_HIT, SoundSource.BLOCKS, .8f, 1.3f);
			if (right) {
				player.displayClientMessage(Component.translatable("hud.slavikihorror.chalk.right"), true);
			}
			if (chalk) {
				stack.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
			}
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server) {
			server.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 16, .2, .2, .2, .01);
			level.playSound(null, pos, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, .7f, 1.2f);
			level.removeBlock(pos, false);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	/** Стёрли - исправленного числа больше нет */
	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moving) {
		if (!now.is(this) && level instanceof ServerLevel server) {
			Roadbook.of(server).counted(server, pos, false);
		}
		super.onRemove(state, level, pos, now, moving);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos wall = pos.relative(state.getValue(FACING).getOpposite());
		return flush(level, wall, state.getValue(FACING)) || level.getBlockState(wall).getBlock() instanceof DoorBlock;
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
		if (!canSurvive(state, level, pos)) {
			return Blocks.AIR.defaultBlockState();
		}
		return state.setValue(SHOWN, flush(level, pos.relative(state.getValue(FACING).getOpposite()), state.getValue(FACING)));
	}
}
