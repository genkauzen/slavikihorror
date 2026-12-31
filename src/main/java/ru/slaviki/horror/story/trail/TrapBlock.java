package ru.slaviki.horror.story.trail;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import com.mojang.serialization.MapCodec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Forecast;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Sleigh;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.StoryNet;

/**
 * Фотоловушка у кормушки: один кадр за ночь, сама, ничего не просит. Обычно пустая поляна или зверь.
 * Если в кадре он, снимок не врёт: по тому, как он стоит, видно, чем он займётся следующей ночью.
 */
public class TrapBlock extends PropBlock implements EntityBlock {
	/** Что попало в кадр. Последние шесть - он. */
	public enum Shot {
		EMPTY, HARE, FOX, SNOW, PERSON, SLEIGH, AWAY, WATCH, HOUSE, FRIENDS, HUNT;

		boolean his() {
			return ordinal() >= AWAY.ordinal();
		}
	}

	public record Frame(int night, int time, int shot) {
		static final StreamCodec<ByteBuf, Frame> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Frame::night, ByteBufCodecs.VAR_INT, Frame::time, ByteBufCodecs.VAR_INT, Frame::shot, Frame::new);

		public Shot what() {
			return Shot.values()[Math.floorMod(shot, Shot.values().length)];
		}
	}

	/** Последний кадр первым */
	public record View(List<Frame> frames) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(StoryInit.id("photos"));
		public static final StreamCodec<ByteBuf, View> CODEC = Frame.CODEC.apply(ByteBufCodecs.list(8)).map(View::new, View::frames);

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	private static final int KEEPS = 4;
	/** В какой доле ночей в кадре он */
	private static final float HIS = .25f;
	private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 22, 11);
	private static final Map<ServerLevel, Set<BlockPos>> LOADED = new WeakHashMap<>();

	public TrapBlock(Properties properties) {
		super(properties, false);
	}

	public static void init() {
		ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Card) {
				LOADED.computeIfAbsent(level, l -> new HashSet<>()).add(entity.getBlockPos().immutable());
			}
		});
		ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Card) {
				LOADED.getOrDefault(level, Set.of()).remove(entity.getBlockPos());
			}
		});
	}

	public static Set<BlockPos> known(ServerLevel level) {
		return LOADED.getOrDefault(level, Set.of());
	}

	/** Раз в две секунды: пора ли какой-то из ловушек щёлкнуть */
	public static void tick(ServerLevel level) {
		if (level.getGameTime() % 40 != 17) {
			return;
		}
		for (BlockPos pos : List.copyOf(known(level))) {
			if (level.getBlockEntity(pos) instanceof Card card) {
				card.watch(level);
			}
		}
	}

	@Override
	protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
		return simpleCodec(TrapBlock::new);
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
		if (player instanceof ServerPlayer who && level.getBlockEntity(pos) instanceof Card card) {
			StoryNet.send(who, new View(card.look(who.serverLevel())));
			level.playSound(null, pos, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .4f, 1.7f);
			Story.of(who.serverLevel()).photo(who.serverLevel());
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Card(pos, state);
	}

	/** Карта памяти: последние кадры */
	public static class Card extends BlockEntity {
		private final List<Frame> frames = new ArrayList<>();
		/** Первая ночь, которую ловушка застала; -1 - ещё не знает */
		private long since = -1;
		/** Ночь, когда он и правда прошёл перед объективом */
		private long caught = -1;

		public Card(BlockPos pos, BlockState state) {
			super(StoryInit.CARD, pos, state);
		}

		private static long night(ServerLevel level) {
			return Math.floorDiv(level.getDayTime() - 12000, 24000L);
		}

		private RandomSource roll(ServerLevel level, long night) {
			RandomSource random = RandomSource.create(level.getSeed() ^ getBlockPos().asLong() * 31 ^ night * 0x5851F42D4C957F2DL);
			random.nextInt();
			return random;
		}

		/** Во сколько щёлкнет: от 21:00 до 4:30 */
		private int hour(ServerLevel level, long night) {
			return 15000 + roll(level, night).nextInt(7500);
		}

		private boolean has(long night) {
			return frames.stream().anyMatch(frame -> frame.night == night);
		}

		public boolean hasFrames() {
			return !frames.isEmpty();
		}

		/** Кадр при живых людях рядом: снимает то, что есть на самом деле */
		public void watch(ServerLevel level) {
			long night = night(level);
			if (since < 0) {
				since = night;
				setChanged();
			}
			long time = level.getDayTime() - night * 24000;
			if (has(night) || time < hour(level, night) || time > 23500) {
				return;
			}
			Vec3 front = getBlockPos().getCenter().add(Vec3.atLowerCornerOf(getBlockState().getValue(FACING).getNormal()).scale(5));
			if (time >= hour(level, night) + 40) {
				return;         // момент прошёл, остальное решится, когда посмотрят
			}
			Shot shot = null;
			Director director = Director.of(level.getServer());
			if (director != null && director.body() != null && director.body().position().closerThan(front, 9)) {
				caught = night;
			} else if (level.players().stream().anyMatch(p -> !p.isSpectator() && p.position().closerThan(front, 5.5))) {
				shot = Shot.PERSON;
			} else if (level.isRaining()) {
				shot = Shot.SNOW;
			}
			if (shot != null) {
				add(night, (int) time, shot);
			}
			setChanged();
			level.playSound(null, getBlockPos(), StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .5f, 1.9f);
		}

		private Shot guess(ServerLevel level, long night) {
			RandomSource random = roll(level, night);
			random.nextInt();
			Sleigh.Flight flight = Sleigh.flight(level.getSeed(), night);
			if (flight != null && random.nextInt(3) > 0) {
				return Shot.SLEIGH;
			}
			boolean last = night >= night(level) - 1;
			// он в кадре: как стоит, решает то, что он задумал на ближайшую ночь
			if (last && (random.nextFloat() < HIS && Forecast.shows(level) || caught == night)) {
				return Shot.valueOf(Forecast.next(level));
			}
			if (caught == night) {
				return Shot.AWAY;
			}
			if (Storm.at(level.getSeed(), night * 24000 + hour(level, night)) != Storm.Sky.CLEAR) {
				return Shot.SNOW;
			}
			int beast = random.nextInt(10);
			return beast < 5 ? Shot.EMPTY : beast < 8 ? Shot.HARE : Shot.FOX;
		}

		private void add(long night, int time, Shot shot) {
			frames.addFirst(new Frame((int) night, time, shot.ordinal()));
			while (frames.size() > KEEPS) {
				frames.removeLast();
			}
			setChanged();
		}

		/** Ночи, когда участок спал, досчитываются сейчас */
		public List<Frame> look(ServerLevel level) {
			long now = night(level), time = level.getDayTime() - now * 24000;
			long done = time > hour(level, now) ? now : now - 1;
			if (since < 0) {
				since = done;           // стоит с тех пор, как смена ушла: за прошлую ночь кадр есть
			}
			for (long night = Math.max(Math.max(0, since), done - 2); night <= done; night++) {
				if (!has(night)) {
					add(night, hour(level, night), guess(level, night));
				}
			}
			setChanged();
			return List.copyOf(frames);
		}

		@Override
		protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			tag.putLong("Since", since);
			tag.putLong("Caught", caught);
			ListTag list = new ListTag();
			for (Frame frame : frames) {
				CompoundTag one = new CompoundTag();
				one.putInt("Night", frame.night);
				one.putInt("Time", frame.time);
				one.putString("Shot", frame.what().name());
				list.add(one);
			}
			tag.put("Frames", list);
		}

		@Override
		protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
			since = tag.contains("Since") ? tag.getLong("Since") : -1;
			caught = tag.contains("Caught") ? tag.getLong("Caught") : -1;
			frames.clear();
			for (Tag each : tag.getList("Frames", Tag.TAG_COMPOUND)) {
				CompoundTag one = (CompoundTag) each;
				for (Shot shot : Shot.values()) {
					if (shot.name().equals(one.getString("Shot"))) {
						frames.add(new Frame(one.getInt("Night"), one.getInt("Time"), shot.ordinal()));
					}
				}
			}
		}
	}
}
