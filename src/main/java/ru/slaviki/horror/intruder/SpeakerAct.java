package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.voice.Radios;

/**
 * Перекличка: громкоговоритель посёлка зовёт по именам тех, кто здесь, их же записанными голосами. Одного из названных здесь нет.
 * Кто подал голос на чужое имя, к тому он и придёт. Промолчали - вычёркивает и кладёт микрофон.
 * Приёмы: ненадёжное знакомое; правило, которое надо угадать.
 */
public final class SpeakerAct extends Act {
	public static final String ID = "speaker";
	/** Слышно на весь посёлок */
	private static final double HEARD = 110;
	private static final int PAUSE = 64, LISTENS = 20 * 7;
	private static final int STRANGERS = 3;

	/** who == null - того, кого здесь нет */
	private record Call(UUID who, Component name) {
	}

	private final BlockPos speaker;
	private final Vec3 cover;
	private final List<Call> list;
	private final Component absent;
	private int next, quiet;
	private long calledAt = -1;
	private boolean over;

	private SpeakerAct(Stage s, BlockPos speaker, Vec3 cover, List<Call> list, Component absent) {
		super(ID, s.level(), s.target());
		this.speaker = speaker;
		this.cover = cover;
		this.list = list;
		this.absent = absent;
	}

	static double weight(Stage s) {
		Place place = s.light() < .5 ? Ways.place(s.target().position()) : null;
		return (place == Place.YOLOCHKA || place == Place.KEDROVKA) && speaker(s, place) != null ? place == Place.YOLOCHKA ? 1.8 : 1.1 : 0;
	}

	private static BlockPos speaker(Stage s, Place place) {
		return place == null ? null : Ways.source.speakers(s.level(), place).stream().filter(s.level()::isLoaded)
				.min(Comparator.comparingDouble(pos -> pos.distSqr(s.target().blockPosition()))).filter(pos -> pos.closerThan(s.target().blockPosition(), HEARD)).orElse(null);
	}

	static SpeakerAct plan(Stage s) {
		BlockPos speaker = speaker(s, Ways.place(s.target().position()));
		if (speaker == null) {
			return null;
		}
		Vec3 foot = Vec3.atBottomCenterOf(s.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, speaker));
		// стоит в стороне от столба, не под ним: голос и тело в разных местах
		Vec3 cover = Stage.spot(s.level(), s.target().position(), s.force() ? 14 : 26, 46, p -> Sight.anyoneSees(s.level(), p) ? 0 : 1 + Math.min(20, p.distanceTo(foot)) * .03 + s.random().nextDouble());
		if (cover == null) {
			return null;
		}
		List<Call> list = new ArrayList<>();
		for (ServerPlayer player : s.level().players()) {
			if (player.isAlive() && !player.isSpectator() && player.distanceTo(s.target()) < HEARD) {
				list.add(new Call(player.getUUID(), player.getName()));
			}
		}
		java.util.Collections.shuffle(list, new java.util.Random(s.random().nextLong()));
		Component absent = stranger(s.level());
		list.add(Math.min(list.size(), 1 + s.random().nextInt(Math.max(1, list.size()))), new Call(null, absent));
		return new SpeakerAct(s, speaker, cover, list, absent);
	}

	/** Чужое имя: тот, кто играл здесь раньше, а сейчас не в игре. Таких нет - кто-то из списка жильцов */
	private static Component stranger(ServerLevel level) {
		List<String> gone = new ArrayList<>();
		for (UUID id : Memory.of(level).known()) {
			if (level.getServer().getPlayerList().getPlayer(id) == null && level.getServer().getProfileCache() != null) {
				level.getServer().getProfileCache().get(id).map(GameProfile::getName).ifPresent(gone::add);
			}
		}
		return gone.isEmpty() || level.random.nextInt(3) == 0 ? Component.translatable("hud.slavikihorror.roll.absent." + level.random.nextInt(STRANGERS)) : Component.literal(gone.get(level.random.nextInt(gone.size())));
	}

	@Override
	public Vec3 stage() {
		return cover;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	/** Для тестов: кого назвали, в порядке вызова */
	List<String> names() {
		return list.stream().map(call -> call.who == null ? "" : call.name.getString()).toList();
	}

	int called() {
		return next;
	}

	private void say(Component line) {
		level.players().stream().filter(p -> p.distanceToSqr(speaker.getCenter()) < HEARD * HEARD).forEach(p -> p.displayClientMessage(line, true));
	}

	private void hiss(net.minecraft.sounds.SoundEvent sound) {
		level.playSound(null, speaker, sound, SoundSource.RECORDS, 5, .7f);
	}

	@Override
	protected void run() {
		me.steps(Intruder.Steps.SILENT);
		if (cornered(6)) {
			scared(.4f);
			foiled("нашли, пока он говорил");
			hiss(Radios.SWITCH_OFF);
			leave(Intruder.RUN);
			return;
		}
		if (stared(18)) {
			return;
		}
		if (calledAt < 0) {
			if (!sneak(cover, Intruder.WALK, 1.5, true) && at < 20 * 20) {
				return;
			}
			hiss(Radios.SWITCH_ON);
			calledAt = level.getGameTime();
			quiet = PAUSE;
			next();
			return;
		}
		me.look(target.getEyePosition(), 5);
		if (--quiet > 0) {
			return;
		}
		if (over) {
			hiss(Radios.SWITCH_OFF);
			leave(Intruder.CREEP);
			return;
		}
		if (next > 0 && list.get(next - 1).who == null && awaits()) {
			return;
		}
		if (next >= list.size()) {
			end();
			return;
		}
		Call call = list.get(next++);
		say(Component.translatable("hud.slavikihorror.roll", call.name));
		hiss(Radios.KNOB);
		int length = 0;
		if (call.who != null) {
			// человека зовёт голос кого-то из своих, а если записей нет - его собственный
			for (ServerPlayer voice : level.players()) {
				if (length == 0 && !voice.getUUID().equals(call.who)) {
					length = voice(voice.getUUID());
				}
			}
			length = length == 0 ? voice(call.who) : length;
		}
		scared(call.who == null ? .3f : .08f);
		quiet = Math.max(PAUSE, length + 20);
		calledAt = level.getGameTime();
	}

	private int voice(UUID who) {
		return Voices.Bank.get().playRadio(level, who, EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME), speaker.getCenter(), target, 1.6f);
	}

	private boolean answered;

	/** После чужого имени ждёт ответа. true - ещё слушает */
	private boolean awaits() {
		if (answered) {
			return false;
		}
		for (ServerPlayer player : level.players()) {
			if (Memory.of(level).person(player).loudAt > calledAt + 10 && player.distanceToSqr(speaker.getCenter()) < HEARD * HEARD) {
				answered = true;
				prey = player;
				ends("отозвались на чужое имя");
				scared(.35f);
				say(Component.translatable("hud.slavikihorror.roll.here", absent));
				if (Memory.of(level).phase(level) >= 2) {
					follow(Memory.of(level).phase(level) >= 3 && !Memory.of(level).peaceful(level) ? HuntAct.ID : FollowAct.ID);
				}
				return false;
			}
		}
		if (level.getGameTime() - calledAt < LISTENS + PAUSE) {
			return true;
		}
		answered = true;
		say(Component.translatable("hud.slavikihorror.roll.none", absent));
		quiet = PAUSE;
		return true;
	}

	private void end() {
		ends("никто не отозвался");
		say(Component.translatable("hud.slavikihorror.roll.end"));
		quiet = PAUSE / 2;
		over = true;
	}
}
