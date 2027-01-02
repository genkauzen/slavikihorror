package ru.slaviki.horror.intruder;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Story;

/**
 * «Спор». Настоящий друг и двойник стоят рядом, и оба говорят, что настоящие. Порыв снега на секунду закрывает глаза, и кто где, уже не понять.
 * Решают люди: жетон, вопрос, след. Живым игроком сцена не управляет, она только показывает и слушает.
 */
public final class Trial extends Act {
	public static final String ID = "trial";
	private static final int LASTS = 20 * 45, MORE = 20 * 20;
	/** Снег закрывает глаза на столько, и в середине этого двойник меняет место */
	private static final int BLINK = 26, SWAP = 12;
	/** Передразнивает с таким опозданием */
	private static final int ECHO = 8;
	private static final int REST = 24000 * 3;
	private static final double AROUND = 24;

	private enum Part { BLINK, ARGUE, BREAKS }

	private final Tells tells = new Tells(this);
	private final UUID face;
	private final Vec3 entry;
	/** Перед кем играет: ушёл один - играет перед другим */
	private ServerPlayer viewer;
	private Part part = Part.BLINK;
	/** Сколько тиков люди спорят, пока он не уйдёт сам */
	int limit = LASTS;
	private int total, dead, hits, clues, lonely, apart, turnAt, speakAt, pointAt, clueAt;
	private final Set<UUID> fooled = new HashSet<>();
	private boolean jumped, ducked, swung, backing;
	private LivingEntity facing;
	private Vec3 goal;

	private Trial(ServerLevel level, ServerPlayer target, UUID face, Vec3 entry) {
		super(ID, level, target);
		this.face = face;
		this.entry = entry;
		viewer = target;
	}

	static void init() {
		// удар друга в споре не ранит: иначе проверкой стала бы полоска здоровья
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			Intruder body = Director.current() == null ? null : Director.current().body();
			if (body != null && body.act() instanceof Trial trial && entity.getUUID().equals(trial.face) && source.getEntity() instanceof ServerPlayer && trial.part != Part.BREAKS && !trial.leaves()) {
				flinch(entity);
				trial.struck();
				return false;
			}
			return true;
		});
	}

	/** Сколько способов проверить есть у людей прямо сейчас. Меньше двух - спорить нечестно. */
	static int checks(ServerPlayer friend) {
		int ways = 1;      // попросить кинуть вещь или ответить на вопрос можно всегда
		return ways + (Badges.of(friend.server).proves(friend) ? 1 : 0) + (ru.slaviki.horror.track.Tracks.readable(friend.serverLevel(), friend.blockPosition()) ? 1 : 0);
	}

	/** Можно ли сейчас начать спор вокруг этого человека */
	static boolean ready(ServerLevel level, ServerPlayer target, ServerPlayer friend) {
		return friend.isAlive() && friend.level() == level && friend != target && friend.distanceTo(target) < AROUND && checks(friend) > 1 && rested(level);
	}

	private static boolean rested(ServerLevel level) {
		long now = level.getGameTime();
		return level.players().stream().allMatch(p -> now - Memory.of(level).person(p).shown.getOrDefault(ID, Long.MIN_VALUE / 2) > REST);
	}

	private static ServerPlayer friend(Stage s) {
		return s.friends(12).stream().filter(f -> ru.slaviki.horror.two.Chapter.copies(s.level().getServer(), f.getUUID())).filter(f -> s.force() || ready(s.level(), s.target(), f)).filter(f -> f.isAlive() && !f.isSpectator())
				.max(Comparator.comparingInt(f -> Memory.of(s.level()).person(f).manner.watched)).orElse(null);
	}

	/** Без «Попутчика»: двое шли рядом, налетел снег, и друзей стало двое */
	static double weight(Stage s) {
		if (!s.night() || !s.outside() || friend(s) == null) {
			return 0;
		}
		return .7 + ru.slaviki.horror.night.Storm.force(s.level(), 1);
	}

	static Trial plan(Stage s) {
		Intruder body = Director.current() == null ? null : Director.current().body();
		UUID face = body == null ? null : body.mimic();
		if (face != null) {
			return new Trial(s.level(), s.target(), face, null);
		}
		ServerPlayer friend = friend(s);
		if (friend == null) {
			return null;
		}
		Vec3 from = Stage.spot(s.level(), s.target().position(), 8, 20, p -> Sight.anyoneSees(s.level(), p) ? 0 : 30 - p.distanceTo(s.target().position()));
		return from == null ? null : new Trial(s.level(), s.target(), friend.getUUID(), from);
	}

	String state() {
		return part + " " + at + ", всего " + total + ", ударов " + hits + ", улик " + clues + (leaves() ? ", уходит" : "");
	}

	boolean arguing() {
		return part == Part.ARGUE && !leaves();
	}

	int clues() {
		return clues;
	}

	@Override
	public Vec3 stage() {
		return target.position();
	}

	@Override
	public Vec3 entry() {
		return entry;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	@Override
	protected boolean shared() {
		return true;
	}

	private ServerPlayer real() {
		return level.getServer().getPlayerList().getPlayer(face);
	}

	@Override
	public void begin(Intruder body) {
		super.begin(body);
		ServerPlayer real = real();
		if (real == null) {
			leave(Intruder.RUN);
			return;
		}
		me.disguise(real);
		me.steps(Intruder.Steps.PLAYER);
		for (ServerPlayer player : level.players()) {
			if (player.distanceTo(viewer) < 20) {
				Veils.show(player, Veils.Kind.SNOW, null, BLINK);
			}
		}
	}

	@Override
	protected void run() {
		total++;
		if (part == Part.BREAKS) {
			breaks();
			return;
		}
		ServerPlayer real = real();
		if (real == null || real.level() != level) {
			slip();      // того, о ком спорят, больше нет: изображать его нечестно
			return;
		}
		if (!real.isAlive() || dead > 0) {
			if (++dead > 20 * 20) {
				slip();
			}
			return;
		}
		if (!audience(real)) {
			slip();
			return;
		}
		if (part == Part.BLINK) {
			if (at == SWAP) {
				swap(real);
			} else if (at > BLINK) {
				part = Part.ARGUE;
				next();
				turnAt = speakAt = 0;
				speakAt = 20 * (2 + random.nextInt(4));
				pointAt = 20 * (5 + random.nextInt(4));
				clueAt = 20 * (6 + random.nextInt(6));
			}
			return;
		}
		if (Accusation.running()) {
			limit = Math.max(limit, LASTS + MORE);
		}
		if (at > limit && !Accusation.running()) {
			Story.of(level).extra(level);
			scared(.4f);
			later(34, () -> me.look(viewer.getEyePosition(), 20));      // уходит последним и оглядывается
			slip();
			return;
		}
		if (Night.daylight(level.getDayTime()) > .6f && level.canSeeSky(me.blockPosition())) {
			slip();
			return;
		}
		if (at % 20 == 0 && checks(real) < 2) {
			// проверить его больше нечем: ошибается сам, машет не тому и отстаёт
			me.turnTo(me.position().subtract(viewer.position().subtract(me.position())), 60);
			me.swing(InteractionHand.MAIN_HAND);
			slip();
			return;
		}
		if (snatches(real)) {
			return;
		}
		if (tells.tick()) {
			return;       // привычка сильнее роли
		}
		echoes(real);
		stands(real);
		speaks(real);
		clue(real);
	}

	/** Кто-то из живых ещё рядом: зритель вышел - играет перед ближайшим из оставшихся */
	private boolean audience(ServerPlayer real) {
		if (viewer.isRemoved() || !viewer.isAlive() || viewer.level() != level || viewer.distanceTo(me) > 40) {
			viewer = level.players().stream().filter(p -> p != real && Party.plays(p) && p.distanceTo(me) < 32).min(Comparator.comparingDouble(me::distanceTo)).orElse(viewer);
			return !viewer.isRemoved() && viewer.isAlive() && viewer.level() == level && viewer.distanceTo(me) <= 40;
		}
		return true;
	}

	/** Пока ничего не видно, встаёт вплотную к настоящему и на том же расстоянии от зрителя: кто где стоял, уже не важно */
	private void swap(ServerPlayer real) {
		double far = real.distanceTo(viewer);
		Vec3 place = Stage.spot(level, real.position(), 1.6, 4, p -> Math.abs(p.y - real.getY()) > 1.2 || p.distanceTo(viewer.position()) < 1.6
				|| !Sight.clear(level, p.add(0, 1.4, 0), real.getEyePosition()) ? 0 : 20 - Math.abs(p.distanceTo(viewer.position()) - far) * 3 - p.distanceTo(real.position()) + random.nextDouble());
		me.getNavigation().stop();
		if (place != null) {
			me.teleportTo(place.x, place.y, place.z);
		}
		Vec3 to = viewer.position().subtract(me.position());
		me.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
		me.setYHeadRot(me.getYRot());
		me.setYBodyRot(me.getYRot());
	}

	/** Повторяет за настоящим, но на долю секунды позже: этим его и ловят */
	private void echoes(ServerPlayer real) {
		boolean jumps = real.getKnownMovement().y > .2 && !real.onGround();
		if (jumps && !jumped) {
			later(ECHO, () -> {
				if (me.onGround()) {
					me.getJumpControl().jump();
				}
			});
		}
		jumped = jumps;
		boolean ducks = real.isShiftKeyDown();
		if (ducks != ducked) {
			later(ECHO, () -> me.setShiftKeyDown(ducks && !leaves()));
		}
		ducked = ducks;
		if (real.swinging && !swung) {
			later(ECHO, () -> me.swing(InteractionHand.MAIN_HAND));
		}
		swung = real.swinging;
	}

	/** Держится рядом, как обиженный: смотрит на того, кто говорит, от настоящего пятится */
	private void stands(ServerPlayer real) {
		LivingEntity speaker = null;
		long latest = level.getGameTime() - 30;
		for (ServerPlayer player : level.players()) {
			long heard = me.senses().of(player).heard;
			if (heard > latest && player.distanceTo(me) < 16) {
				latest = heard;
				speaker = player;
			}
		}
		if (speaker != null && at % 10 == 0) {
			facing = speaker;
			turnAt = at + 24;
		} else if (at >= turnAt || facing == null || facing.isRemoved()) {
			facing = random.nextInt(5) < 3 ? viewer : real;
			turnAt = at + 24 + random.nextInt(50);
		}
		me.look(facing.getEyePosition(), 11);
		boolean walks = me.getNavigation().isInProgress();
		if (!walks) {
			me.turnTo(facing.position(), 9);
		}
		double toReal = me.distanceTo(real), toViewer = me.distanceTo(viewer);
		if (toReal < 1.7 && !backing) {
			backing = true;
			goal = Stage.spot(level, me.position(), 1, 3.4, p -> p.distanceTo(real.position()) < 2.6 ? 0 : 10 - Math.abs(p.distanceTo(viewer.position()) - 3.2) + random.nextDouble());
		} else if (toViewer > 6.5) {
			backing = false;
			goal = viewer.position();
		} else if (toReal > 2.4 && toViewer < 4) {
			backing = false;
			goal = null;
			me.getNavigation().stop();
		}
		if (goal != null && at % 8 == 0) {
			me.go(goal, toViewer > 11 ? DoubleAct.SPRINT : DoubleAct.PACE);
		}
		if (at >= pointAt) {
			pointAt = at + 20 * (6 + random.nextInt(6));
			facing = real;      // «это он!»
			turnAt = at + 30;
			later(8, () -> me.swing(InteractionHand.MAIN_HAND));
		}
	}

	private void speaks(ServerPlayer real) {
		// вставляет слово только в разговор: первым и в тишину не говорит
		boolean asked = level.players().stream().anyMatch(p -> p != real && level.getGameTime() - me.senses().of(p).heard < 20 * 4);
		if (at >= speakAt && asked) {
			int length = Voices.Bank.get().playBeside(level, face, EnumSet.of(Voices.Mood.CALM, Voices.Mood.CALL, Voices.Mood.SCARED), me.eyes(), viewer, .95f);
			// пока говорит настоящий, молчит и вставляет слово, как только тот замолчал
			speakAt = at + (length > 0 ? length + 20 * (8 + random.nextInt(7)) : 10);
		}
	}

	/** Ложная улика на настоящего: пару секунд один человек видит его без имени или бледным */
	private void clue(ServerPlayer real) {
		if (clues >= 2 || at < clueAt || at % 5 != 0) {
			return;
		}
		List<ServerPlayer> watchers = level.players().stream().filter(p -> p != real && Party.plays(p) && !fooled.contains(p.getUUID()) && p.distanceTo(real) < 16
				&& Sight.looks(p, real.position().add(0, 1.4, 0), 40)).toList();
		if (watchers.isEmpty()) {
			return;
		}
		ServerPlayer who = watchers.get(random.nextInt(watchers.size()));
		fooled.add(who.getUUID());
		Veils.show(who, random.nextBoolean() ? Veils.Kind.NAMELESS : Veils.Kind.PALE, real, 40 + random.nextInt(41));
		clues++;
		clueAt = at + 20 * (12 + random.nextInt(8));
	}

	/** Поверили не тому и остались с ним вдвоём */
	private boolean snatches(ServerPlayer real) {
		ServerPlayer near = level.players().stream().filter(p -> p != real && Party.plays(p) && p.distanceTo(me) < 7).findFirst().orElse(null);
		boolean alone = near != null && level.players().stream().noneMatch(p -> p != near && !p.isSpectator() && p.isAlive() && p.distanceTo(near) < 16);
		lonely = alone ? lonely + 1 : 0;
		if (alone && lonely > 50) {
			me.go(near.position(), DoubleAct.PACE);
			me.look(near.getEyePosition(), 14);
			if (me.distanceTo(near) < 2.4 || lonely > 50 + 80) {
				unmask();
				if (Memory.of(level).peaceful(level)) {
					scared(.6f);
					jumpscare(near, 0);      // ночь без нападений: только лицо
					leave(Intruder.RUN);
					return true;
				}
				if (me.distanceTo(near) < 3.4) {
					grab(near);
				} else {
					prey = near;
					follow(HuntAct.ID);
				}
			}
			return true;
		}
		// разошлись, а спорить не с кем: он остался между двумя далеко друг от друга
		apart = near == null && real.distanceTo(me) > 16 ? apart + 1 : 0;
		if (apart > 100) {
			slip();
			return true;
		}
		return false;
	}

	@Override
	protected void touched() {
		if (me.mimic() == null) {
			super.touched();
		} else if (part != Part.BREAKS) {
			flinch(me);
			struck();
		}
	}

	/** Ударили любого из двоих. Один удар ничего не доказывает, а третий срывает спор: дальше охота до рассвета */
	private void struck() {
		if (++hits < 3 || leaves()) {
			return;
		}
		part = Part.BREAKS;
		next();
	}

	private void breaks() {
		me.getNavigation().stop();
		me.look(viewer.getEyePosition(), 12);
		me.turnTo(viewer.position(), 14);
		if (at == 8) {
			scared(.8f);
			unmask();
			Memory.of(level).provoke(level, Evening.HUNT);
		} else if (at > 26) {
			prey = viewer;      // тот, с кем спор начался, мог уже выйти
			follow(HuntAct.ID);
		}
	}

	/** Обвинили невиновного: своё он получил и уходит в его лице */
	void fooled() {
		scared(.6f);
		slip();
	}

	private void slip() {
		if (leaves()) {
			return;
		}
		part = part == Part.BLINK ? Part.ARGUE : part;
		me.setShiftKeyDown(false);
		leave(DoubleAct.PACE);
		me.steps(Intruder.Steps.PLAYER);
	}

	/** Вздрогнул от удара: одинаково и человек, и он */
	private static void flinch(LivingEntity who) {
		DoubleAct.flinch(who);
		if (who instanceof ServerPlayer player) {
			player.hurtMarked = true;
		}
	}
}
