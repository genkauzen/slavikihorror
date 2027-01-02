package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.api.Threats;
import ru.slaviki.horror.voice.Air;
import ru.slaviki.horror.voice.Voice;

/** Станция на столе: тумблер, кнопка эфира, стрелка и пустой эфир. Решает только сервер. */
public final class RadioStation {
	/** TALK - нажатие: эфир на пять минут или его конец. Номер 1 был у выбора канала. */
	public static final int POWER = 0, TALK = 2, CLOSE = 3;
	public static final int NOISE_BURST = 0, FAR_MORSE = 1, KNOCKS = 2;
	/** Кто смотрит на экран */
	private static final Map<UUID, BlockPos> VIEWERS = new HashMap<>();
	private static final List<Echo> LATER = new ArrayList<>();

	private record Echo(long time, ServerLevel level, BlockPos pos, SoundEvent sound, float volume, float pitch) {
	}

	private RadioStation() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(RadioStation::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			VIEWERS.clear();
			LATER.clear();
		});
	}

	/** Станция под рукой у живого человека; иначе null */
	private static BlockState reach(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		if (!player.isAlive() || player.isSpectator() || !ru.slaviki.horror.park.Atlas.live(level, pos) || !player.canInteractWithBlock(pos, 2)) {
			return null;
		}
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof RadioBlock ? state : null;
	}

	public static void open(ServerPlayer player, BlockPos pos) {
		BlockState state = reach(player, pos);
		if (state == null) {
			return;
		}
		ServerLevel level = player.serverLevel();
		if (!state.getValue(DeviceBlock.LIT)) {
			player.displayClientMessage(Towers.why(level, Towers.of(level).byDevice(pos)), true);
			return;
		}
		VIEWERS.put(player.getUUID(), pos.immutable());
		StoryNet.send(player, new StoryNet.RadioView(pos, true, view(level, pos)));
	}

	public static boolean watching(UUID player) {
		return VIEWERS.containsKey(player);
	}

	public static void act(ServerPlayer player, BlockPos pos, int action, int value) {
		if (action == CLOSE) {
			VIEWERS.remove(player.getUUID());      // эфир идёт и с закрытым экраном
			return;
		}
		BlockState state = reach(player, pos);
		if (state == null || !state.getValue(DeviceBlock.LIT)) {
			return;
		}
		ServerLevel level = player.serverLevel();
		VIEWERS.put(player.getUUID(), pos.immutable());
		if (action == POWER) {
			boolean on = value != 0;
			if (on == state.getValue(RadioBlock.ON)) {
				return;
			}
			level.setBlock(pos, state.setValue(RadioBlock.ON, on).setValue(RadioBlock.METER, 0), 3);
			level.playSound(null, pos, StoryInit.TUMBLER, SoundSource.BLOCKS, .8f, on ? 1.1f : .9f);
			if (on) {
				level.playSound(null, pos, StoryInit.WARMUP, SoundSource.BLOCKS, .6f, 1);
			} else if (Voice.current() != null) {
				Voice.current().air.stop(level, pos);
			}
		} else if (action == TALK && Voice.current() != null) {
			Voice.current().air.toggle(player, pos);
		} else {
			return;
		}
		update(level.getServer(), pos);
	}

	// ---------- пустой эфир ----------

	/** Из включённой станции что-то доносится само */
	public static void ghost(ServerLevel level, BlockPos pos, int kind) {
		long now = level.getGameTime();
		if (kind == NOISE_BURST) {
			level.playSound(null, pos, StoryInit.STATIC, SoundSource.BLOCKS, .5f, .7f);
		} else if (kind == KNOCKS) {
			for (int i = 0; i < 3; i++) {
				LATER.add(new Echo(now + 1 + i * 12, level, pos, StoryInit.KNOCK, .5f, 1));
			}
		} else {
			// три коротких, три длинных, три коротких - только тише и ниже нашей
			int at = 1;
			for (int i = 0; i < 9; i++) {
				LATER.add(new Echo(now + at, level, pos, StoryInit.FAR_MORSE, .35f, 1));
				at += i >= 3 && i < 6 ? 11 : 5;
			}
		}
	}

	// ---------- тик ----------

	private static void tick(MinecraftServer server) {
		long time = server.getTickCount();
		LATER.removeIf(echo -> {
			if (echo.level().getGameTime() < echo.time()) {
				return false;
			}
			if (ru.slaviki.horror.park.Atlas.live(echo.level(), echo.pos()) && RadioBlock.hears(echo.level().getBlockState(echo.pos()))) {
				echo.level().playSound(null, echo.pos(), echo.sound(), SoundSource.BLOCKS, echo.volume(), echo.pitch());
			}
			return true;
		});
		if (time % 4 != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			for (Towers.Tower tower : Towers.of(level).all()) {
				for (BlockPos pos : tower.radios) {
					live(level, pos, time);
				}
			}
		}
		for (var entry : List.copyOf(VIEWERS.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			BlockPos pos = entry.getValue();
			BlockState state = player == null ? null : reach(player, pos);
			if (state != null && state.getValue(DeviceBlock.LIT)) {
				StoryNet.send(player, new StoryNet.RadioView(pos, false, view(player.serverLevel(), pos)));
				continue;
			}
			VIEWERS.remove(entry.getKey());
			if (player != null) {
				CompoundTag shut = new CompoundTag();
				shut.putBoolean("Close", true);
				StoryNet.send(player, new StoryNet.RadioView(pos, false, shut));
			}
		}
	}

	/** Стрелка на самом блоке, треск помех и пустой эфир */
	private static void live(ServerLevel level, BlockPos pos, long time) {
		if (!ru.slaviki.horror.park.Atlas.live(level, pos) || !(level.getBlockState(pos).getBlock() instanceof RadioBlock)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		boolean hears = RadioBlock.hears(state);
		boolean near = hears && level.players().stream().anyMatch(player -> player.distanceToSqr(pos.getCenter()) < Air.ROOM * Air.ROOM);
		float jam = near ? Threats.interference(level, pos.getCenter()) * Threats.SHOWN : 0;
		int meter = hears ? (int) Math.ceil(Math.max(signal(level, pos), jam) * 3) : 0;
		if (meter != state.getValue(RadioBlock.METER)) {
			level.setBlock(pos, state.setValue(RadioBlock.METER, meter), 3);
		}
		if (!near || time % 40 != 0) {
			return;
		}
		if (jam > .35f && level.random.nextFloat() < jam) {
			level.playSound(null, pos, StoryInit.STATIC, SoundSource.BLOCKS, jam, .8f + level.random.nextFloat() * .4f);
		}
		// раз в двадцать минут днём, раз в семь ночью
		if (time % 200 == 0 && level.random.nextInt(level.isNight() ? 40 : 120) == 0) {
			ghost(level, pos, level.random.nextInt(3));
		}
	}

	/** Уровень передачи на этой станции, 0..1 */
	public static float signal(ServerLevel level, BlockPos pos) {
		Voice voice = Voice.current();
		return voice == null ? 0 : voice.air.signal(pos);
	}

	// ---------- что видно на экране ----------

	private static void update(MinecraftServer server, BlockPos pos) {
		VIEWERS.forEach((id, at) -> {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null && at.equals(pos)) {
				StoryNet.send(player, new StoryNet.RadioView(pos, false, view(player.serverLevel(), pos)));
			}
		});
	}

	public static CompoundTag view(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("On", state.getValue(RadioBlock.ON));
		Voice voice = Voice.current();
		ServerPlayer talker = voice == null ? null : voice.air.onAir(level, pos);
		if (talker != null) {
			tag.putInt("Air", voice.air.left(level, pos));
			tag.putString("Who", talker.getScoreboardName());
		}
		tag.putFloat("Signal", state.getValue(RadioBlock.ON) ? signal(level, pos) : 0);
		tag.putFloat("Jam", Air.jamAt(level, pos.getCenter()));
		ListTag list = new ListTag();
		Towers towers = Towers.of(level);
		Towers.Tower own = towers.byDevice(pos);
		if (own != null) {
			for (Towers.Tower tower : towers.net(own)) {
				if (tower != own && tower.station()) {
					list.add(row(level, own, tower, true));
				}
			}
			for (Towers.Tower tower : towers.silent(own)) {
				list.add(row(level, own, tower, false));
			}
		}
		tag.put("Towers", list);
		return tag;
	}

	/** alive - есть ли у той вышки ток */
	private static CompoundTag row(ServerLevel level, Towers.Tower own, Towers.Tower tower, boolean alive) {
		CompoundTag t = new CompoundTag();
		t.putInt("Name", tower.id % Towers.NAMES);
		t.putInt("Series", tower.id / Towers.NAMES);
		t.putInt("Way", Sites.way(own.at(), tower.at()));
		t.putInt("Far", (int) Math.round(Math.hypot(tower.at().getX() - own.at().getX(), tower.at().getZ() - own.at().getZ())));
		String state = alive ? "empty" : "dead";
		if (alive && ru.slaviki.horror.park.Atlas.live(level, tower.at())) {
			List<BlockState> radios = tower.radios.stream().filter(level::isLoaded).map(level::getBlockState).filter(RadioBlock::hears).toList();
			List<String> people = Towers.inside(level, tower);
			if (radios.isEmpty()) {
				state = "off";
			} else if (!people.isEmpty()) {
				state = "hears";
				t.putString("Who", String.join(", ", people));
			}
		}
		t.putString("State", state);
		return t;
	}
}
