package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.build.PlacePiece;

/**
 * Вышка, где хозяйничает он. Сама по себе только заманивает и пугает: рация шипит, а стоит постоять внутри, она смолкает,
 * дверь закрывается дважды и гаснет свет. Никого не запирает и не ранит: дверь открывается рукой, спуск с мостика работает.
 * Что там делает он сам, решает его поведение; ему - at, place и sprung.
 */
public final class HisTower {
	/** Сколько тиков внутри спокойно, потом рация смолкает; ещё через столько же тиков - дверь */
	private static final int CALM = 100, HUSH = 50;
	private static final int HISS = 46, HEARD = 26;
	private static final Map<Long, Integer> INSIDE = new HashMap<>();
	/** На какой-то из вышек сейчас люди */
	private static boolean busy;

	private HisTower() {
	}

	/** Его вышка в мире: середина комнаты, дверь, люк на мостик, начало лестницы, верхняя опора спуска, место у нижней (null, если съехать некуда) */
	public record Place(PlacePiece piece, BlockPos room, BlockPos door, BlockPos hatch, BlockPos start, BlockPos zip, BlockPos landing) {
		/** Улики снизу вверх: пустая площадка генератора, обронённый сапог, сапоги в ряд, ведро у окон */
		public List<BlockPos> clues() {
			return List.of(piece.mark("plinth"), piece.mark("boot"), piece.mark("boots"), piece.mark("bucket"));
		}

		/** Внутри комнаты со столом */
		public boolean inside(BlockPos pos) {
			return Math.abs(pos.getX() - room.getX()) <= 3 && Math.abs(pos.getZ() - room.getZ()) <= 3 && pos.getY() >= room.getY() && pos.getY() <= room.getY() + 2;
		}
	}

	/** Точка на самой вышке: под ней, на лестнице, на мостике или внутри. Просека спуска не в счёт. */
	public static boolean at(ServerLevel level, BlockPos pos) {
		return place(level, pos) != null;
	}

	/** Вышка, на которой стоит точка; null - обычное место */
	public static Place place(ServerLevel level, BlockPos pos) {
		if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
			return null;
		}
		PlacePiece piece = Sites.piece(level, pos, Sites.HIS);
		BlockPos o = piece == null ? null : piece.origin;
		if (o == null || Math.abs(pos.getX() - o.getX()) > 10 || Math.abs(pos.getZ() - o.getZ()) > 10) {
			return null;
		}
		return of(piece);
	}

	public static Place of(PlacePiece piece) {
		return new Place(piece, piece.mark("deck"), piece.mark("door"), piece.mark("hatch"), piece.mark("start"), piece.mark("zip"), piece.mark("landing"));
	}

	/** Сегодня ловушка уже захлопнулась: темно, рация молчит */
	public static boolean sprung(ServerLevel level, Place place) {
		return State.of(level).day.getOrDefault(place.room.asLong(), -1L) == Night.day(level.getDayTime());
	}

	static void init() {
		ServerTickEvents.END_WORLD_TICK.register(level -> {
			if (level.dimension() == Level.OVERWORLD && level.getGameTime() % 2 == 0) {
				tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> INSIDE.clear());
	}

	private static void tick(ServerLevel level) {
		if (level.getGameTime() % 100 == 0) {
			tidy(level);
		}
		// пока на вышках пусто, людей ищем раз в секунду
		if (level.getGameTime() % 20 == 0 || busy) {
			Map<Long, Place> places = new HashMap<>();
			Set<Long> occupied = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				Place place = player.isSpectator() ? null : place(level, player.blockPosition());
				if (place != null) {
					places.put(place.room.asLong(), place);
					if (place.inside(player.blockPosition())) {
						occupied.add(place.room.asLong());
					}
				}
			}
			busy = !places.isEmpty();
			INSIDE.keySet().removeIf(room -> !places.containsKey(room));
			places.forEach((room, place) -> step(level, place, occupied.contains(room)));
		}
	}

	/** Новый день: он прибрался, зажёг свет и снова ждёт гостей */
	private static void tidy(ServerLevel level) {
		State state = State.of(level);
		long today = Night.day(level.getDayTime());
		for (var entry : List.copyOf(state.day.entrySet())) {
			BlockPos room = BlockPos.of(entry.getKey());
			Place place = entry.getValue() != today && ru.slaviki.horror.park.Atlas.live(level, room) ? place(level, room) : null;
			if (place != null) {
				state.day.remove(entry.getKey());
				state.setDirty();
				lights(level, place, true);
			}
		}
	}

	/** Один шаг: шипит, пока никого, замолкает, когда вошли, и захлопывается */
	static void step(ServerLevel level, Place place, boolean occupied) {
		long key = place.room.asLong(), today = Night.day(level.getDayTime());
		State state = State.of(level);
		boolean waits = !state.day.containsKey(key);
		int time = INSIDE.getOrDefault(key, 0);
		if (waits && time < CALM && level.getGameTime() % HISS < 2) {
			BlockPos radio = place.piece.mark("radio");
			for (ServerPlayer player : level.players()) {
				if (player.blockPosition().closerThan(radio, HEARD)) {
					level.playSound(null, radio, StoryInit.HISS, SoundSource.BLOCKS, 4, 1);
					// треск слышно и с лестницы: на него и идут
					if (level.random.nextInt(3) == 0) {
						level.playSound(null, radio, StoryInit.STATIC, SoundSource.BLOCKS, 3, 1);
					}
					break;
				}
			}
		}
		if (time == 0 && !(waits && occupied)) {
			return;
		}
		// вышли, пока рация ещё шипела: ничего и не было
		if (time < CALM && !occupied) {
			INSIDE.remove(key);
			return;
		}
		INSIDE.put(key, time + 2);
		int act = time - CALM - HUSH;
		if (act == 0) {
			state.day.put(key, today);
			state.setDirty();
			door(level, place, false);
			Noise.make(level, place.room.getCenter(), null, 40);
			Director director = Director.of(level.getServer());
			for (ServerPlayer player : level.players()) {
				if (director != null && !player.isSpectator() && place.inside(player.blockPosition())) {
					director.rumor(player, player.position(), 4);
				}
			}
		} else if (act == 14) {
			door(level, place, true);
		} else if (act == 24) {
			door(level, place, false);
		} else if (act == 40) {
			lights(level, place, false);
			level.playSound(null, place.room, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, 1, .7f);
			INSIDE.remove(key);
		}
	}

	/** Закрыл, открыл и закрыл снова: так он закрывает все двери */
	private static void door(ServerLevel level, Place place, boolean open) {
		BlockState state = level.getBlockState(place.door);
		if (state.getBlock() instanceof DoorBlock door) {
			if (state.getValue(DoorBlock.OPEN) == open) {
				// уже закрыта: щёлкнет замком
				level.playSound(null, place.door, open ? door.type().doorOpen() : door.type().doorClose(), SoundSource.BLOCKS, 1, .9f);
			} else {
				door.setOpen(null, level, state, place.door, open);
			}
		}
	}

	private static void lights(ServerLevel level, Place place, boolean on) {
		List<BlockPos> lamps = new ArrayList<>();
		place.piece.plan().blocks.forEach((at, state) -> {
			if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)) {
				lamps.add(BlockPos.of(at).offset(place.piece.origin));
			}
		});
		Collections.sort(lamps);
		for (BlockPos pos : lamps) {
			BlockState state = ru.slaviki.horror.park.Atlas.live(level, pos) ? level.getBlockState(pos) : null;
			if (state != null && state.is(place.piece.plan().get(pos.getX() - place.piece.origin.getX(), pos.getY() - place.piece.origin.getY(), pos.getZ() - place.piece.origin.getZ()).getBlock())
					&& state.getValue(BlockStateProperties.LIT) != on) {
				level.setBlock(pos, state.setValue(BlockStateProperties.LIT, on), 3);
			}
		}
	}

	/** В какой день где захлопнулось. Лежит в мире: перезапуск ловушку не взводит */
	private static final class State extends SavedData {
		private final Map<Long, Long> day = new HashMap<>();

		static State of(ServerLevel level) {
			return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(State::new, State::load, null), "slaviki_his_tower");
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			tag.putLongArray("At", day.keySet().stream().toList());
			tag.putLongArray("Day", day.values().stream().toList());
			return tag;
		}

		private static State load(CompoundTag tag, HolderLookup.Provider registries) {
			State state = new State();
			long[] at = tag.getLongArray("At"), day = tag.getLongArray("Day");
			for (int i = 0; i < Math.min(at.length, day.length); i++) {
				state.day.put(at[i], day[i]);
			}
			return state;
		}
	}
}
