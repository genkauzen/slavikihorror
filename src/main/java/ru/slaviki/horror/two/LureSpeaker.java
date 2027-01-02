package ru.slaviki.horror.two;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.intruder.Director;

/**
 * Громкоговоритель-приманка. ПКМ - три секунды записи: кто говорил рядом, тем голосом и заиграет. Красный камень - сыграть сейчас,
 * ПКМ с приседом - через десять секунд, чтобы успеть уйти. Если он уже на сцене, то пойдёт на звук. Потом блок три минуты остывает.
 */
public final class LureSpeaker extends BaseEntityBlock {
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty POWERED = BlockStateProperties.POWERED, LIT = BlockStateProperties.LIT;
	static final int RECORD = 60, FUSE = 200, PLAYS = 120, COOL = 20 * 180;
	private static final double HEARD = 72;
	private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 14, 13);

	public static final Block BLOCK = Registry.register(BuiltInRegistries.BLOCK, TwoInit.id("lure_speaker"),
			new LureSpeaker(BlockBehaviour.Properties.of().strength(1.5f).sound(SoundType.METAL).noOcclusion()));
	public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, TwoInit.id("lure_speaker"), new BlockItem(BLOCK, new Item.Properties().stacksTo(4)));
	public static final BlockEntityType<Reel> TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, TwoInit.id("lure_speaker"), FabricBlockEntityTypeBuilder.create(Reel::new, BLOCK).build());

	/** Кто сейчас пишет: сюда приходит голос из Noise */
	private static final Map<GlobalPos, Reel> OPEN = new HashMap<>();

	private LureSpeaker(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false).setValue(LIT, false));
	}

	static void init() {
		Noise.listen(new Noise.Listener() {
			@Override
			public void heard(ServerLevel level, Vec3 at, Player source, double loudness) {
			}

			@Override
			public void heard(ServerLevel level, Vec3 at, Player source, double loudness, Noise.Kind kind) {
				if (OPEN.isEmpty() || source == null || kind != Noise.Kind.VOICE) {
					return;
				}
				for (Reel reel : Set.copyOf(OPEN.values())) {
					if (reel.getLevel() == level && reel.getBlockPos().closerToCenterThan(at, 7)) {
						reel.owner = source.getUUID();
						reel.name = source.getScoreboardName();
						reel.setChanged();
					}
				}
			}
		});
	}

	static void clear() {
		OPEN.clear();
	}

	@Override
	protected MapCodec<? extends BaseEntityBlock> codec() {
		return simpleCodec(LureSpeaker::new);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED, LIT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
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
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, java.util.List<Component> lines, TooltipFlag flag) {
		lines.add(Component.translatable("block.slaviki_two.lure_speaker.tip").withStyle(ChatFormatting.GRAY));
		lines.add(Component.translatable("block.slaviki_two.lure_speaker.tip2").withStyle(ChatFormatting.DARK_GRAY));
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moved) {
		boolean signal = level.hasNeighborSignal(pos);
		if (level.isClientSide || signal == state.getValue(POWERED)) {
			return;
		}
		level.setBlockAndUpdate(pos, state.setValue(POWERED, signal));
		if (signal && level.getBlockEntity(pos) instanceof Reel reel) {
			reel.play((ServerLevel) level, null);
		}
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level.getBlockEntity(pos) instanceof Reel reel && player instanceof ServerPlayer user) {
			if (player.isSecondaryUseActive()) {
				reel.fuse(user);
			} else {
				reel.record(user);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Reel(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, TYPE, (world, pos, now, reel) -> reel.tick((ServerLevel) world));
	}

	/** Катушка: что записано и когда снова можно играть */
	public static final class Reel extends BlockEntity {
		private UUID owner;
		private String name = "";
		private boolean full;
		private long readyAt;
		private int writing, fuse, playing;

		Reel(BlockPos pos, BlockState state) {
			super(TYPE, pos, state);
		}

		private void say(ServerPlayer player, String key, Object... args) {
			player.displayClientMessage(Component.translatable("block.slaviki_two.lure_speaker." + key, args), true);
		}

		void record(ServerPlayer player) {
			if (writing > 0 || fuse > 0 || playing > 0) {
				say(player, "busy");
				return;
			}
			writing = RECORD;
			full = false;
			owner = null;
			name = "";
			OPEN.put(GlobalPos.of(level.dimension(), worldPosition), this);
			level.playSound(null, worldPosition, TwoInit.MIC, SoundSource.BLOCKS, .8f, 1.2f);
			lit(true);
			say(player, "record");
			setChanged();
		}

		void fuse(ServerPlayer player) {
			if (ready(player)) {
				fuse = FUSE;
				say(player, "fuse");
				level.playSound(null, worldPosition, TwoInit.MIC, SoundSource.BLOCKS, .6f, .8f);
			}
		}

		private boolean ready(ServerPlayer player) {
			String why = writing > 0 || fuse > 0 || playing > 0 ? "busy" : !full ? "empty" : level.getGameTime() < readyAt ? "cools" : null;
			if (why != null && player != null) {
				say(player, why, Math.max(1, (readyAt - level.getGameTime()) / 20));
			}
			return why == null;
		}

		/** true - заиграл */
		boolean play(ServerLevel level, ServerPlayer player) {
			if (!ready(player)) {
				return false;
			}
			playing = PLAYS;
			readyAt = level.getGameTime() + COOL;
			lit(true);
			setChanged();
			return true;
		}

		private void lit(boolean on) {
			if (getBlockState().getValue(LIT) != on) {
				level.setBlockAndUpdate(worldPosition, getBlockState().setValue(LIT, on));
			}
		}

		void tick(ServerLevel level) {
			if (writing > 0 && --writing == 0) {
				OPEN.remove(GlobalPos.of(level.dimension(), worldPosition));
				full = true;
				lit(false);
				setChanged();
				level.playSound(null, worldPosition, TwoInit.MIC, SoundSource.BLOCKS, .8f, .9f);
				level.players().stream().filter(p -> worldPosition.closerToCenterThan(p.position(), 7)).forEach(p -> say(p, owner == null ? "noise" : "voice", name));
			}
			if (fuse > 0 && --fuse == 0) {
				play(level, null);
			}
			if (playing > 0) {
				if (playing == PLAYS || playing == PLAYS / 2) {
					shout(level);
				}
				if (playing % 20 == 0) {
					lure(level);
				}
				if (--playing == 0) {
					lit(false);
				}
			}
		}

		private void shout(ServerLevel level) {
			Vec3 at = worldPosition.getCenter();
			level.playSound(null, worldPosition, TwoInit.LURE, SoundSource.BLOCKS, 4, 1);
			Noise.make(level, at, null, HEARD, Noise.Kind.RADIO);
			if (owner != null) {
				ServerPlayer near = level.players().stream().filter(p -> !p.getUUID().equals(owner) && !p.isSpectator()).min(java.util.Comparator.comparingDouble(p -> p.distanceToSqr(at))).orElse(null);
				if (near != null) {
					Voices.Bank.get().playBeside(level, owner, EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME, Voices.Mood.CALM), at, near, 1);
				}
			}
			Vec3 front = at.add(Vec3.atLowerCornerOf(getBlockState().getValue(FACING).getNormal()).scale(.7));
			level.sendParticles(ParticleTypes.NOTE, front.x, front.y + .2, front.z, 4, .2, .2, .2, .4);
		}

		/** Он не знает, где люди, зато слышит, где «люди» */
		private void lure(ServerLevel level) {
			Director director = Director.of(level.getServer());
			if (director == null || director.body() == null || director.body().level() != level || !worldPosition.closerToCenterThan(director.body().position(), HEARD)) {
				return;
			}
			for (ServerPlayer player : new HashSet<>(level.players())) {
				if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(worldPosition.getCenter()) < HEARD * HEARD) {
					director.rumor(player, worldPosition.getBottomCenter(), 1.5);
				}
			}
		}

		/** Для тестов */
		boolean full() {
			return full;
		}

		@Override
		public void setRemoved() {
			if (level != null) {
				OPEN.remove(GlobalPos.of(level.dimension(), worldPosition));
			}
			super.setRemoved();
		}

		@Override
		protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			super.saveAdditional(tag, registries);
			tag.putBoolean("Full", full);
			tag.putLong("Ready", readyAt);
			tag.putString("Name", name);
			if (owner != null) {
				tag.putUUID("Owner", owner);
			}
		}

		@Override
		protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			super.loadAdditional(tag, registries);
			full = tag.getBoolean("Full");
			readyAt = tag.getLong("Ready");
			name = tag.getString("Name");
			owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
		}
	}
}
