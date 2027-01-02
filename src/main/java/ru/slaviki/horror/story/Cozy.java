package ru.slaviki.horror.story;

import java.util.List;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.story.yule.Yule;
import ru.slaviki.horror.voice.Radios;

/**
 * Уют, который один раз становится странным. Вечером станция читает сводку, на столе стоят кружки, на ёлке висят ваши игрушки.
 * Однажды кружек на одну больше, в сводке лишнее имя, а игрушку не вешал никто. Каждое бывает один раз и не повторяется.
 */
public final class Cozy extends SavedData {
	/** С какого дня может случиться: порознь, чтобы не приелось */
	static final int MUG = 9, TOY = 11, NAME = 17;
	private static final int READS = 12200;
	private static final int SHIFT_DUSK_FROM = 11800, SHIFT_DUSK_TO = 12400;
	private static final int SHIFT_DAWN_FROM = 23000, SHIFT_DAWN_TO = 23600;
	private boolean mug, toy, name;
	private long read = -1;
	private long lastShiftBeatDay = -1;
	private long lastShiftRoll = -1;

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 40 == 11) {
				of(server).tick(server.overworld());
			}
		});
	}

	public static Cozy of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Cozy::new, Cozy::load, null), "slaviki_cozy");
	}

	private void tick(ServerLevel level) {
		if (level.players().isEmpty()) {
			return;
		}
		long day = Story.day(level);
		int time = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (read != day && time > READS && time < READS + 1500 && day > 1) {
			read(level, day, false);
		}
		boolean dusk = time >= SHIFT_DUSK_FROM && time <= SHIFT_DUSK_TO;
		boolean dawn = time >= SHIFT_DAWN_FROM && time <= SHIFT_DAWN_TO;
		if ((dusk || dawn) && day > 2 && day != lastShiftBeatDay) {
			shiftBeat(level, day, dawn);
		}
		if (time < 6000 && Vigil.of(level.getServer()).speaks(day)) {
			read(level, day, true);
		}
		if (time > 17000 && time < 23500) {
			if (!mug && day >= MUG) {
				mug = night(level);
			}
			if (!toy && day >= TOY) {
				toy = Yule.of(level.getServer()).stranger(level);
			}
			if (mug || toy) {
				setDirty();
			}
		}
	}

	/** Кружка прибавляется там, где люди рядом, но не смотрят */
	private static boolean night(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-10, -4, -10), player.blockPosition().offset(10, 4, 10))) {
				if (level.getBlockState(pos).getBlock() instanceof MugsBlock && !Sight.anyoneSees(level, pos.getCenter()) && Sight.nearest(level, pos.getCenter()) > 2.5 && MugsBlock.strange(level, pos.immutable())) {
					return true;
				}
			}
		}
		return false;
	}

	/** Вечерняя сводка из включённой станции: погода на завтра и кто на постах. morning - утренняя, она бывает только при госте, см. Vigil */
	private void read(ServerLevel level, long day, boolean morning) {
		for (Towers.Tower tower : Towers.of(level).all()) {
			for (BlockPos pos : tower.radios) {
				if (!ru.slaviki.horror.park.Atlas.live(level, pos) || !RadioBlock.hears(level.getBlockState(pos))) {
					continue;
				}
				List<ServerPlayer> hear = level.players().stream().filter(p -> p.distanceToSqr(pos.getCenter()) < 12 * 12).toList();
				if (hear.isEmpty()) {
					continue;
				}
				Vigil vigil = Vigil.of(level.getServer());
				if (morning) {
					vigil.spoke();
				} else {
					read = day;
					setDirty();
				}
				List<Component> names = new java.util.ArrayList<>(level.getServer().getPlayerList().getPlayers().stream().<Component>map(p -> Component.literal(p.getScoreboardName())).toList());
				boolean guest = vigil.guest(day);
				if (guest) {
					names.add(level.random.nextInt(names.size() + 1), Component.translatable("message.slaviki_story.gushchin"));
				}
				String ends = day == 24 || day == 31 ? "bulletin_eve" : "bulletin";
				if (!name && day >= NAME && !guest && !morning) {
					name = true;
					names.add(level.random.nextInt(names.size() + 1), Component.translatable("message.slaviki_story.klimov"));
				}
				Component all = net.minecraft.network.chat.ComponentUtils.formatList(names, Component.literal(", "));
				int sky = Terminal.forecast(level.getSeed(), Math.floorDiv(level.getDayTime(), 24000L) * 24000 + 24000);
				MutableComponent line = morning ? Component.translatable("message.slaviki_story.bulletin_morning", all, names.size()) : Component.translatable("message.slaviki_story." + ends, Component.translatable("terminal.slaviki_story.sky." + (sky == 0 ? "clear" : (ru.slaviki.horror.night.Winter.now() >= .5f ? "snow" : "rain") + sky)),
						all);
				level.playSound(null, pos, StoryInit.HISS, SoundSource.BLOCKS, .5f, 1);
				hear.forEach(p -> p.displayClientMessage(line, false));
				return;
			}
		}
	}

	/** Тихий сигнал начала или конца смены: короткие помехи на работающих рациях и строка на ленте ближайшей живой вышки */
	private void shiftBeat(ServerLevel level, long day, boolean dawn) {
		long window = day * 2 + (dawn ? 1 : 0);
		if (window == lastShiftRoll || Story.won(level) || Finale.active(level)) {
			return;
		}
		Director director = Director.of(level.getServer());
		if (director != null && director.body() != null) {
			return;
		}
		Towers towers = Towers.of(level);
		long living = towers.living();
		if (living <= 0) {
			return;
		}
		lastShiftRoll = window;
		setDirty();
		if (level.random.nextInt(100) >= 35) {
			return;
		}
		Towers.Tower nearest = null;
		double best = Double.MAX_VALUE;
		boolean heard = false;
		for (Towers.Tower tower : towers.all()) {
			if (!tower.alive()) {
				continue;
			}
			for (BlockPos pos : tower.radios) {
				if (ru.slaviki.horror.park.Atlas.live(level, pos) && RadioBlock.hears(level.getBlockState(pos))) {
					level.playSound(null, pos, dawn ? Radios.KEY_UP : Radios.KEY_DOWN, SoundSource.BLOCKS, .22f, dawn ? 1.05f : .95f);
					level.playSound(null, pos, Things.STATIC, SoundSource.BLOCKS, .18f, .95f + level.random.nextFloat() * .1f);
					heard = true;
				}
			}
			if (!tower.terminals.isEmpty()) {
				BlockPos at = tower.terminals.iterator().next();
				for (ServerPlayer player : level.players()) {
					if (!player.isAlive() || player.isSpectator()) {
						continue;
					}
					double dist = player.distanceToSqr(at.getCenter());
					if (dist < best) {
						best = dist;
						nearest = tower;
					}
				}
			}
		}
		if (nearest == null) {
			if (heard) {
				lastShiftBeatDay = day;
				setDirty();
			}
			return;
		}
		towers.write(level, nearest, "", (dawn ? "#shift_open " : "#shift_end ") + living);
		BlockPos terminal = nearest.terminals.iterator().next();
		if (ru.slaviki.horror.park.Atlas.live(level, terminal)) {
			level.playSound(null, terminal, StoryInit.TAPE, SoundSource.BLOCKS, .6f, 1);
		}
		lastShiftBeatDay = day;
		setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putBoolean("Mug", mug);
		tag.putBoolean("Toy", toy);
		tag.putBoolean("Name", name);
		tag.putLong("Read", read);
		tag.putLong("ShiftBeat", lastShiftBeatDay);
		tag.putLong("ShiftRoll", lastShiftRoll);
		return tag;
	}

	private static Cozy load(CompoundTag tag, HolderLookup.Provider registries) {
		Cozy cozy = new Cozy();
		cozy.mug = tag.getBoolean("Mug");
		cozy.toy = tag.getBoolean("Toy");
		cozy.name = tag.getBoolean("Name");
		cozy.read = tag.getLong("Read");
		cozy.lastShiftBeatDay = tag.contains("ShiftBeat") ? tag.getLong("ShiftBeat") : -1;
		cozy.lastShiftRoll = tag.contains("ShiftRoll") ? tag.getLong("ShiftRoll") : -1;
		return cozy;
	}
}
