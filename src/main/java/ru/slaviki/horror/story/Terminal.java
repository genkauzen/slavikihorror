package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringUtil;
import ru.slaviki.horror.story.watch.NightWatch;
import ru.slaviki.horror.story.cases.Cases;

/** Что показывает терминал и что с него можно сделать */
public final class Terminal {
	public static final int LINE = 60;
	/** До скольких блоков округляются места на карте сети */
	public static final int SECTOR = 100;
	/** На экране умещаются последние строки со всей сети */
	private static final int SHOWN = 9;

	/** Тревога с терминала не чаще раза в полминуты на всю сеть */
	private static final int ALARM_PAUSE = 20 * 30;
	private static long alarmAt = -ALARM_PAUSE;

	private Terminal() {
	}

	/** Что будет к ночи: 0 - ясно, 1 - осадки, 2 - шторм, 3 - снежная гроза, 4 - оттепель. Прежняя смена вела журнал погоды и не ошибалась. */
	static int forecast(long seed, long dayTime) {
		long day = Math.floorDiv(dayTime, 24000L), t = Math.floorMod(dayTime, 24000L);
		var front = ru.slaviki.horror.night.Storm.front(seed, day);
		if (front == null || t >= front.to()) {
			return 0;
		}
		// 3 - снежная гроза, 4 - оттепель, а к ночи наст
		return front.storm() < front.to() ? ru.slaviki.horror.night.Storm.thunder(seed, day) ? 3 : 2 : ru.slaviki.horror.night.Storm.thaw(seed, day) ? 4 : 1;
	}

	/** Строка с '!' впереди: на каждом живом посту сети трижды бьёт звонок. Слышат его все, кто рядом, и он тоже. */
	static boolean alarm(ServerLevel level, Towers.Tower from, ServerPlayer by) {
		long now = level.getGameTime();
		if (now >= alarmAt && now < alarmAt + ALARM_PAUSE) {
			return false;
		}
		alarmAt = now;
		for (Towers.Tower tower : Towers.of(level).net(from)) {
			BlockPos at = tower.at();
			if (ru.slaviki.horror.park.Atlas.live(level, at)) {
				level.playSound(null, at, net.minecraft.sounds.SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 4, 1.3f);
				level.playSound(null, at, net.minecraft.sounds.SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 3, 1.3f);
				ru.slaviki.horror.api.Noise.make(level, at.getCenter(), by, 48);
			}
		}
		return true;
	}

	/** Вышка этого терминала, если до него можно дотянуться; иначе null */
	private static Towers.Tower reach(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		if (!ru.slaviki.horror.park.Atlas.live(level, pos) || !(level.getBlockState(pos).getBlock() instanceof TerminalBlock) || !player.canInteractWithBlock(pos, 2) || !player.isAlive()) {
			return null;
		}
		return Towers.of(level).byDevice(pos);
	}

	public static void open(ServerPlayer player, BlockPos pos) {
		Towers.Tower tower = reach(player, pos);
		if (tower == null) {
			return;
		}
		if (!tower.talks()) {
			player.displayClientMessage(Towers.why(player.serverLevel(), tower), true);
			return;
		}
		player.serverLevel().playSound(null, pos, StoryInit.SWITCH, SoundSource.BLOCKS, .5f, 1);
		Story.of(player.serverLevel()).terminalOpened(player, tower);
		StoryNet.send(player, new StoryNet.TerminalView(pos, true, view(player.serverLevel(), tower, player)));
	}

	public static void act(ServerPlayer player, BlockPos pos, int action, String text) {
		Towers.Tower tower = reach(player, pos);
		if (tower == null) {
			return;
		}
		if (!tower.talks()) {
			CompoundTag shut = new CompoundTag();
			shut.putBoolean("Close", true);
			StoryNet.send(player, new StoryNet.TerminalView(pos, false, shut));
			return;
		}
		ServerLevel level = player.serverLevel();
		Towers towers = Towers.of(level);
		if (action == StoryNet.WRITE && ru.slaviki.horror.two.Chapter.mute(level.getServer(), player.getUUID())) {
			player.displayClientMessage(net.minecraft.network.chat.Component.translatable("two.see.voice.mutewrite"), false);
		} else if (action == StoryNet.WRITE) {
			String line = clean(text);
			if (!line.isEmpty() && !Cases.of(level.getServer()).enter(player, line)) {
				towers.write(level, tower, player.getScoreboardName(), line);
				if (line.startsWith("!")) {
					alarm(level, tower, player);
				}
				level.playSound(null, pos, StoryInit.TAPE, SoundSource.BLOCKS, .7f, 1);
				Story.of(level).wrote(player, line, tower);
			}
		} else if (action != StoryNet.REFRESH) {
			NightWatch.of(level.getServer()).act(player, tower, action, text);
		}
		StoryNet.send(player, new StoryNet.TerminalView(pos, false, view(level, tower, player)));
	}

	/** Текст от игрока: без управляющих знаков, одной строкой; '#' в начале - знак служебных строк */
	public static String clean(String text) {
		String line = StringUtil.filterText(text).replace('\n', ' ').strip();
		while (line.startsWith("#")) {
			line = line.substring(1).strip();
		}
		return line.length() > LINE ? line.substring(0, LINE) : line;
	}

	static CompoundTag view(ServerLevel level, Towers.Tower own, ServerPlayer reader) {
		CompoundTag tag = view(level, own);
		Shift shift = Story.of(level).shift();
		NightWatch.of(level.getServer()).view(level, own, reader, tag);
		tag.putBoolean("Shift", shift.any());
		tag.putBoolean("ShiftNew", shift.waiting(level.getServer().overworld(), reader));
		return tag;
	}

	public static CompoundTag view(ServerLevel level, Towers.Tower own) {
		Towers towers = Towers.of(level);
		List<Towers.Tower> net = towers.net(own);
		CompoundTag tag = new CompoundTag();
		tag.putLong("Day", Story.day(level));
		tag.putInt("Sky", forecast(level.getSeed(), level.getDayTime()));
		tag.putBoolean("Snow", ru.slaviki.horror.night.Winter.now() >= .5f || level.getBiome(own.at()).value().coldEnoughToSnow(own.at()));
		tag.putInt("Hour", (int) (Math.floorMod(level.getDayTime() + 6000, 24000L) / 1000));
		ListTag list = new ListTag();
		for (Towers.Tower tower : net) {
			list.add(row(level, own, tower, true));
		}
		for (Towers.Tower tower : towers.silent(own)) {
			list.add(row(level, own, tower, false));
		}
		tag.put("Towers", list);

		List<Towers.Line> lines = new ArrayList<>();
		net.forEach(tower -> lines.addAll(tower.tape));
		lines.sort(Comparator.comparingLong(Towers.Line::time));
		ListTag tape = new ListTag();
		for (Towers.Line line : lines.subList(Math.max(0, lines.size() - SHOWN), lines.size())) {
			CompoundTag l = Towers.line(line);
			l.putLong("Day", ru.slaviki.horror.night.Night.day(line.time()));
			tape.add(l);
		}
		tag.put("Tape", tape);
		sectors(level, own, tag);
		return tag;
	}

	private static CompoundTag row(ServerLevel level, Towers.Tower own, Towers.Tower tower, boolean live) {
		CompoundTag t = new CompoundTag();
		t.putInt("Name", tower.id % Towers.NAMES);
		t.putInt("Series", tower.id / Towers.NAMES);
		t.putBoolean("Own", tower == own);
		t.putBoolean("Live", live);
		if (live) {
			t.putInt("Charge", tower.charge());
			t.putInt("Reserve", tower.alive() ? 0 : tower.minutes());
			ListTag names = new ListTag();
			Towers.inside(level, tower).forEach(name -> names.add(StringTag.valueOf(name)));
			t.put("Inside", names);
		}
		return t;
	}

	/** С третьего акта: старые отметки на карте сети. Замок - всегда, остальные места - пока вещь оттуда не нашли. */
	private static void sectors(ServerLevel level, Towers.Tower own, CompoundTag tag) {
		Story story = Story.of(level);
		if (level != level.getServer().overworld() || !story.sector(level)) {
			return;
		}
		ListTag marks = new ListTag();
		mark(level, own, marks, Sites.CASTLE);
		if (!story.relics().contains(Relic.LEDGER)) {
			mark(level, own, marks, Sites.HUT);
		}
		if (!story.relics().contains(Relic.SOIL)) {
			mark(level, own, marks, Sites.CRYPT);
		}
		tag.put("Marks", marks);
	}

	private static void mark(ServerLevel level, Towers.Tower own, ListTag marks, String kind) {
		BlockPos at = Sites.find(level, kind);
		if (at != null) {
			CompoundTag m = new CompoundTag();
			m.putString("Kind", kind);
			m.putInt("X", Math.round(at.getX() / (float) SECTOR) * SECTOR);
			m.putInt("Z", Math.round(at.getZ() / (float) SECTOR) * SECTOR);
			m.putInt("Way", Sites.way(own.at(), at));
			m.putInt("Far", (int) Math.round(Math.sqrt(own.at().distSqr(at)) / SECTOR) * SECTOR);
			marks.add(m);
		}
	}
}
