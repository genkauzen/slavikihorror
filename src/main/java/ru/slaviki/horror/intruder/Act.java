package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.home.Sleep;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.intruder.path.Guide;
import ru.slaviki.horror.intruder.path.Search;
import ru.slaviki.horror.story.cases.Cases;

/** Один трюк от выхода из темноты до ухода в неё. У каждого есть отмена: вспугнули, подошли, цель пропала. */
public abstract class Act {
	public final String id;
	protected final ServerLevel level;
	protected final ServerPlayer target;
	protected final RandomSource random;
	protected Intruder me;
	/** Тиков в текущей стадии */
	protected int at;
	private int retries;
	private int retryAt;
	/** Где топчется по дороге к месту и сколько тиков */
	private Vec3 stuckAt = Vec3.ZERO;
	private int stuck, arriving = -10;
	/** Свалился в яму: край, за который из неё вылезает */
	private Ledge pull;
	private Vec3 pitAt = Vec3.ZERO;
	private int pit;
	/** Дорога есть, а не пройти: отходит в сторону и заходит заново */
	private Vec3 detour, jammedAt = Vec3.ZERO;
	private int jams, detouring;
	private Vec3 escapeTarget, leavePos = Vec3.ZERO;
	private int leaveStall, burnAt = -100;
	private boolean composedOnce;
	private int leaving = -1;
	private double leavePace = Intruder.WALK;
	private boolean failed;
	/** Место в коде, где сцена сорвалась: для дневника */
	private String why = "";
	/** Насколько это напугало цель, для режиссёра */
	private float fear;

	protected Act(String id, ServerLevel level, ServerPlayer target) {
		this.id = id;
		this.level = level;
		this.target = target;
		this.random = level.random;
	}

	/** Куда он идёт сначала: от этого места режиссёр ищет, откуда ему выйти */
	public abstract Vec3 stage();

	protected abstract void run();

	/** Откуда выйти, если обычный поиск на поверхности не годится. null - искать как обычно. */
	public Vec3 entry() {
		return null;
	}

	/** Несколько таких мест по порядку: из первого может не найтись дороги */
	public java.util.List<Vec3> entries() {
		Vec3 one = entry();
		return one == null ? java.util.List.of() : java.util.List.of(one);
	}

	/** Дело наверху: идёт и тогда, когда человек сидит глубоко в шахте */
	protected boolean upstairs() {
		return false;
	}

	/** Это нападение: режиссёр считает удачные и неудачные */
	public boolean attack() {
		return false;
	}

	/** Тронет ли человека и в тихую ночь */
	protected boolean dares() {
		return attack();
	}

	/** Прямо сейчас бросается или держит: от этого мерцают фонарики */
	boolean strikes() {
		return charge != null || held != null;
	}

	/** После ухода со сцены сразу начать другой трюк тем же телом */
	private String follow;

	protected void follow(String trick) {
		follow = trick;
	}

	public String followUp() {
		return follow;
	}

	private record Later(int when, Runnable run) {
	}

	private final java.util.List<Later> later = new java.util.ArrayList<>();
	private int age;
	/** Дольше этого не идёт ни одна сцена: он один на всех, и застрявшая отнимает вечер у остальных */
	private static final int LONGEST = 20 * 60 * 5;

	private int encore;

	/** Та же сцена вернётся через ticks к тому же человеку: он объявится снова, пока его не ждут. Счёт отдыха это не трогает */
	protected void encore(int ticks) {
		encore = ticks;
	}

	int encore() {
		return encore;
	}

	/** Ему протянули вещь. true - взял */
	boolean offered(ServerPlayer by, net.minecraft.world.item.ItemStack stack) {
		return false;
	}

	/** Сделать через ticks, если сцена ещё идёт */
	protected void later(int ticks, Runnable run) {
		later.add(new Later(age + ticks, run));
	}

	/** Стоять точно в месте и не топтаться */
	protected void hold(Vec3 place) {
		me.getNavigation().stop();
		me.shuffle(place, .1);
	}

	/** Идти к месту. true - дошёл. Нет дороги - не страшно, попробует ещё. */
	protected boolean arriveSoft(Vec3 to, double pace, double close) {
		if (me.position().distanceTo(to) < close) {
			me.getNavigation().stop();
			softLost = 0;
			return true;
		}
		if (softLost >= 2 && !me.climbs() && me.onGround() && !posing()) {
			Guide.State state = me.guide().toward(to, pace, close, Search.Style.RUSH);
			if (state == Guide.State.THERE) {
				softLost = 0;
				lost = 0;
				return true;
			}
			if (state == Guide.State.NO_WAY) {
				softLost = 0;
				retryAt = at + 20;
				if (++lost >= 6 && to.y - me.getY() > 6) {
					surfaces(to);
				}
			}
			return false;
		}
		if (me.getNavigation().isDone() && at >= retryAt || at % 20 == 19) {
			retryAt = at + 8;
			if (me.go(to, pace) || me.climbs()) {
				lost = 0;
				softLost = 0;
			} else {
				softLost++;
				if (++lost >= 6 && to.y - me.getY() > 6) {
					surfaces(to);
				}
			}
		}
		return false;
	}

	/** Сколько раз подряд дороги к месту не нашлось */
	private int lost, softLost;

	/** Провалился по дороге в пещеру, а его ждут наверху: выходит рядом с дырой, если этого никто не увидит. Искать дорогу со дна дорого, поэтому реже */
	private void surfaces(Vec3 to) {
		retryAt = at + 40;
		Vec3 up = Stage.spot(level, new Vec3(me.getX(), to.y, me.getZ()), 3, 12, p -> Sight.anyoneSees(level, p) ? 0 : 1 + random.nextDouble());
		if (up != null && !Sight.anyoneSees(level, me.position())) {
			LOG.info("Выбрался из провала: {} {} -> {}", id, me.blockPosition().toShortString(), BlockPos.containing(up).toShortString());
			me.getNavigation().stop();
			me.moveTo(up.x, up.y, up.z);
			retryAt = at + 4;
			lost = 0;
		}
	}

	/** Шум или чужой взгляд будит спящих */
	protected void wake() {
		if (Sleep.asleep(level)) {
			Sleep.wake(level, net.minecraft.network.chat.Component.translatable("hud.slavikihorror.woke.0"));
		} else if (target.isSleeping()) {
			target.stopSleepInBed(true, true);
		}
	}

	private ServerPlayer held;
	private int holding;

	protected boolean catchIfClose(ServerPlayer player) {
		if (Hiding.of(player) != null || me.distanceTo(player) > 2.1 || Math.abs(player.getY() - me.getY()) > 2.2 || player.getAbilities().invulnerable || held != null || shielded(player)) {
			return false;
		}
		grab(player);
		return true;
	}

	/** Между ними сплошная преграда: стена, закрытая дверь, створка шкафа. Сквозь неё он не хватает никогда */
	protected final boolean shielded(ServerPlayer player) {
		Vec3 from = me.position().add(0, Math.min(1.2, me.getBbHeight() * .6), 0);
		for (double part : new double[]{.85, .5, .15}) {
			if (level.clip(new net.minecraft.world.level.ClipContext(from, player.position().add(0, player.getBbHeight() * part, 0),
					net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, me)).getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
				return false;
			}
		}
		return true;
	}

	/** Чем спрятанный себя выдал: только для дневника, игроку об этом не говорят. null - поймал на виду */
	protected String proof;

	private Fate fate;
	private End end;
	/** Куда уволочёт и откуда начал */
	private Vec3 away;
	/** С какой стороны от схваченного он стоит */
	private Vec3 front = new Vec3(0, 0, 1);
	/** От рук на голове до крика почти нет времени: схватил - уже орёт. Крик кончается пастью и темнотой */
	private static final int HUSH = 2, SCREAM = 24;
	/** Сбил и не убивает: столько ещё над лежащим */
	private static final int STANDS = HUSH + SCREAM;
	/** Сбитый падает, и он тут же сверху */
	private static final int LOOMS = 4, CLOSE = 9;

	/** Поймал. Что дальше, решает {@link Fate}. В тихую ночь до человека не дотрагивается: мелькнул у лица и пропал */
	protected void grab(ServerPlayer player) {
		Memory memory = Memory.of(level);
		if (memory.peaceful(level) && !dares()) {
			sting(player);
			sound(IntruderSounds.LUNGE, me.eyes(), .9f, 1);
			scared(.5f);
			me.reach(false);
			leave(Intruder.RUN);
			leapAway(true);
			return;
		}
		Fate fate = Fate.pick(memory.person(player).pardoned);
		if (fate == Fate.KILL && Cases.of(level.getServer()).spare()) {
			fate = Fate.WOUND;
		}
		grab(player, fate);
	}

	/** За спиной у человека обрыв глубже трёх блоков */
	private boolean edge(ServerPlayer player) {
		Vec3 away = player.position().subtract(me.position()).multiply(1, 0, 1);
		away = away.lengthSqr() < .01 ? Vec3.directionFromRotation(0, me.getYRot()) : away.normalize();
		for (int i = 1; i <= 4; i++) {
			Vec3 at = player.position().add(away.scale(i));
			if (level.noCollision(player, new net.minecraft.world.phys.AABB(at.x - .3, at.y - 3, at.z - .3, at.x + .3, at.y + .5, at.z + .3))) {
				return true;
			}
		}
		return false;
	}

	protected void grab(ServerPlayer player, Fate fate) {
		// считается сразу: выйти из игры в его руках - не способ забыть эту встречу
		Memory memory = Memory.of(level);
		Memory.Person person = memory.person(player);
		person.resetNight(level);
		// в первые сутки главы никто не гибнет; первый захват и так прощается (Fate)
		if (memory.firstDay(level)) fate = Fate.WOUND;
		memory.struck(level, player, false);
		held = player;
		holding = 0;
		peak();
		settled();
		this.fate = fate;
		front = me.position().subtract(player.position()).multiply(1, 0, 1);
		front = front.lengthSqr() < .01 ? Vec3.directionFromRotation(0, player.getYRot()) : front.normalize();
		me.getNavigation().stop();
		me.raiseHand(0);
		me.reach(false);
		scared(.8f);
		if (fate == Fate.KILL) {
			kills(player);
			return;
		}
		// удар: человека отбрасывает, он падает на спину. С края вышки не сбрасывает: это была бы та же смерть
		Vec3 push = front.reverse().scale(edge(player) ? 0 : .34);
		player.hurt(level.damageSources().source(IntruderInit.DAMAGE, me), Math.min(5, player.getHealth() - 1));
		player.setDeltaMovement(push.x, push.lengthSqr() > 0 ? .18 : 0, push.z);
		player.hurtMarked = true;
		ru.slaviki.horror.fall.Down.knock(player, me.getId(), CLOSE + STANDS + 6 + ru.slaviki.horror.fall.Down.RISE);
		sound(IntruderSounds.STEP_FLOOR, player.position(), 1, .75f);
		sound(IntruderSounds.RIP, player.position().add(0, .8, 0), .7f, 1.15f);
		gore(player.position().add(0, .9, 0), 14);
		bleeds(player);
		me.bend(.3f);
	}

	/** Сколько тиков рана хромает и капает на снег */
	private static final int LIMPS = 20 * 45;

	protected void bleeds(ServerPlayer player) {
		Memory memory = Memory.of(level);
		memory.person(player).bleedsUntil = level.getGameTime() + LIMPS;
		memory.setDirty();
		if (player.getHealth() > 7) {
			player.setHealth(7);      // броня от него не спасает
		}
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, LIMPS, 0, false, false, false));
		ru.slaviki.horror.track.Tracks.of(level).pool(level, player.position(), .7, 4);
	}

	/** Убивает. Как - зависит от места: поднять можно не под всяким потолком, а тащить - только если есть куда */
	private void kills(ServerPlayer player) {
		Memory.Person person = Memory.of(level).person(player);
		away = haul();
		java.util.List<End> ways = new java.util.ArrayList<>();
		ways.add(End.EAT);
		if (level.noCollision(player, player.getBoundingBox().expandTowards(0, 1.5, 0)) && level.noCollision(me, me.getBoundingBox().setMaxY(me.getY() + 3.3))) {
			ways.add(End.TEAR);
			ways.add(End.TEAR);
		}
		if (away != null) {
			ways.add(End.DRAG);
			ways.add(End.DRAG);
		}
		if (ways.stream().anyMatch(one -> !one.name().equals(person.end))) {
			ways.removeIf(one -> one.name().equals(person.end));
		}
		end = forcedEnd != null ? forcedEnd : ways.get(random.nextInt(ways.size()));
		if (end == End.DRAG && away == null) {
			end = End.EAT;
		}
		person.end = end.name();
		Memory.of(level).setDirty();
		switch (end) {
			case EAT -> {
				// начинается так же, как испуг: до последнего не знаешь, отпустит ли
				scream(player, HUSH);
				devours(player, HUSH + end.hit - 1);
			}
			case TEAR -> {
				catches(player);
				Memory.of(level).person(player).screamedAt = level.getGameTime();
				Grab.send(player, me, end.all, 0, end);
				me.hold(true);
				me.steps(Intruder.Steps.SILENT);
				later(end.hit, () -> {
					sound(IntruderSounds.RIP, player.getEyePosition(), 1.4f, 1);
					sound(IntruderSounds.BITE, player.getEyePosition(), 1, .85f);
					jams(player);
					gore(player.position().add(0, 1, 0), 70);
					ru.slaviki.horror.track.Tracks.of(level).pool(level, player.position(), 1.5, 12);
					me.hold(false);
					ru.slaviki.horror.fall.Down.knock(player, -1, end.all - end.hit + ru.slaviki.horror.fall.Down.RISE + 20);
				});
				later(end.hit + 16, () -> sound(IntruderSounds.CHEW, player.position(), .8f, .9f));
			}
			case DRAG -> {
				catches(player);
				Memory.of(level).person(player).screamedAt = level.getGameTime();
				ru.slaviki.horror.fall.Down.knock(player, me.getId(), end.all + ru.slaviki.horror.fall.Down.RISE + 20);
				Grab.send(player, me, end.all, 0, end);
				me.steps(Intruder.Steps.SILENT);
				sound(IntruderSounds.STEP_FLOOR, player.position(), 1.4f, .6f);
				later(4, () -> me.hold(true));
				devours(player, end.hit);
				later(end.hit, () -> {
					ru.slaviki.horror.track.Tracks.of(level).pool(level, player.position(), 1.3, 10);
					jams(player);
				});
			}
		}
	}

	/** Для съёмки и тестов: убивать только так, null - как обычно */
	public static End forcedEnd;

	/** Куда уволочь: ровная прямая за его спиной, чем темнее в конце, тем лучше. null - некуда */
	private Vec3 haul() {
		Vec3 best = null;
		double top = 0;
		for (int i = 0; i < 16; i++) {
			double angle = Math.PI * i / 8;
			Vec3 way = new Vec3(Math.cos(angle), 0, Math.sin(angle));
			if (way.dot(front) < .35) {
				continue;
			}
			int far = 0;
			while (far < 9 && Sight.standable(level, BlockPos.containing(me.position().add(way.scale(far + 1)).add(0, .1, 0)))) {
				far++;
			}
			Vec3 to = me.position().add(way.scale(far));
			double value = far + (15 - level.getMaxLocalRawBrightness(BlockPos.containing(to))) * .25 + random.nextDouble();
			if (far >= 5 && value > top) {
				top = value;
				best = to;
			}
		}
		return best;
	}

	/** Так согнут, что глаза на полголовы выше глаз стоящего человека */
	private static final float FACE = .72f;

	/** Встать на расстоянии far от схваченного с той стороны, где стоит */
	private void approach(double far, double pace) {
		me.shuffle(held.position().add(front.scale(far)), pace);
	}

	/** Лицо вплотную, рот открыт */
	private void scream(ServerPlayer player, int hush) {
		me.face(0, 0);
		later(hush, () -> {
			me.face(1, .15f);
			Vec3 eyes = player.getEyePosition();
			level.playSound(player, eyes.x, eyes.y, eyes.z, IntruderSounds.GRAB, SoundSource.HOSTILE, 1, 1);
		});
		catches(player);
		jumpscare(player, hush);
		me.hold(true);
		if (fate == Fate.KILL) {
			me.bend(FACE);
		}
	}

	/** Обе ладони на голове */
	private void catches(ServerPlayer player) {
		sound(IntruderSounds.CATCH, player.getEyePosition(), 1, 1);
	}

	/** Пасть сомкнулась: слышат и видят все рядом, а сам человек - изнутри */
	private void devours(ServerPlayer player, int when) {
		later(when, () -> {
			sound(IntruderSounds.BITE, player.getEyePosition(), 1, .9f);
			sound(IntruderSounds.DEVOUR, player.position(), 1, 1);
			gore(player.getEyePosition(), 50);
		});
	}

	private void gore(Vec3 at, int count) {
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
				net.minecraft.world.level.block.Blocks.NETHER_WART_BLOCK.defaultBlockState()), at.x, at.y, at.z, count, .16, .12, .16, .12);
	}

	/** Крик только этому человеку, и его взгляд на секунду прикован к лицу */
	protected void jumpscare(ServerPlayer player, int hush) {
		Memory.of(level).person(player).screamedAt = level.getGameTime();
		if (hush == 0) {
			cry(player, IntruderSounds.SCREAMER);
		} else {
			later(hush, () -> cry(player, IntruderSounds.SCREAMER));
		}
		boolean kill = held == player && fate == Fate.KILL;
		Grab.send(player, me, kill ? end.all : hush + SCREAM, -hush, kill ? end : null);
	}

	/** Плёнка в камере на голове заела: это слышит только тот, на ком она */
	private static void jams(ServerPlayer player) {
		if (filmed(player)) {
			player.playNotifySound(IntruderSounds.TAPE_SCREAM, SoundSource.HOSTILE, .8f, 1);
		}
	}

	private static boolean filmed(ServerPlayer player) {
		var head = ru.slaviki.horror.wear.Worn.device(player);
		return head.is(ru.slaviki.horror.gear.Things.HEADCAM) && ru.slaviki.horror.gear.Battery.works(head);
	}

	/** Крик: жертве прямо в уши, друзьям рядом - из того места, где он кричит. Рация ловит его через ServerPlayerMixin */
	protected static void cry(ServerPlayer player, SoundEvent sound) {
		// Заедание слышит только тот, на ком работает камера. Рядом слышен голос из комнаты.
		boolean tape = sound == IntruderSounds.SCREAMER && filmed(player);
		player.playNotifySound(tape ? IntruderSounds.TAPE_SCREAM : sound, SoundSource.HOSTILE, 1, 1);
		var packet = new net.minecraft.network.protocol.game.ClientboundSoundPacket(net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.HOSTILE,
				player.getX(), player.getEyeY(), player.getZ(), 1.6f, 1, player.getRandom().nextLong());
		for (ServerPlayer near : player.serverLevel().players()) {
			if (near != player && near.distanceToSqr(player) < 26 * 26) {
				near.connection.send(packet);
			}
		}
	}

	/** Пугал недавно - не повторяется: привычный скример не страшен */
	protected boolean fresh(ServerPlayer player) {
		return level.getGameTime() - Memory.of(level).person(player).screamedAt > 20 * 60 * 9;
	}

	private boolean peaked;

	/** Самое страшное за вечер уже было здесь: поймал, гнался или показал, кто под чужим лицом */
	final boolean peaked() {
		return peaked || attack() && fear >= .6f;
	}

	protected void peak() {
		peaked = true;
	}

	final boolean holding() {
		return held != null;
	}

	/** true - сейчас держит человека, трюк ждёт */
	private boolean holds() {
		if (held == null) {
			return false;
		}
		holding++;
		if (held.isRemoved() || !held.isAlive() || held.level() != level) {
			release();
			return true;
		}
		me.turnTo(held.position(), 40);
		if (fate == Fate.KILL) {
			if (holding < end.all) {
				murders();
				return true;
			}
			ServerPlayer victim = held;
			victim.hurt(level.damageSources().source(IntruderInit.DAMAGE, me), Float.MAX_VALUE);
			killed = !victim.isAlive();
			ends("убил: " + end.name().toLowerCase(java.util.Locale.ROOT));
			release();
			if (killed) {
				eaten = victim.getUUID();
				eatenAt = age;
			}
			return true;
		}
		me.look(held.position().add(0, holding < 5 ? 1.2 : .25, 0), 60);
		if (holding > 7) {
			held.setDeltaMovement(0, Math.min(0, held.getDeltaMovement().y), 0);
			held.hurtMarked = true;
		}
		approach(holding < LOOMS ? 2.3 : 1.7, .35);
		if (holding >= LOOMS) {
			me.bend(1);      // рухнул сверху
		}
		if (holding == CLOSE) {
			scream(held, HUSH);
		}
		if (holding >= CLOSE + STANDS) {
			release();
		}
		return true;
	}

	/** Тело во время убийства. Человека ведёт его собственная игра (GrabView): сервер дёргал бы его с опозданием */
	private void murders() {
		switch (end) {
			case EAT -> {
				me.look(held.getEyePosition(), 60);
				held.setDeltaMovement(0, Math.min(0, held.getDeltaMovement().y), 0);
				held.hurtMarked = true;
				approach(2.1, .6);      // остаток пути до глаз делает вытянутая шея
			}
			case TEAR -> {
				boolean whole = holding < end.hit;
				me.look(whole ? held.getEyePosition() : held.position().add(0, .2, 0), whole ? 60 : 12);
				approach(whole ? 1.9 : 2.4, .4);
				me.bend(holding < 4 ? .5f : whole ? 0 : holding > end.hit + 8 ? .8f : .2f);
				me.face(whole ? 0 : .5f, whole ? Math.min(.4f, holding * .012f) : 0);
			}
			case DRAG -> {
				me.look(held.getEyePosition(), 60);
				me.bend(holding < 4 ? .5f : .85f);
				me.face(0, holding < End.FALLS ? 0 : .2f);
				if (End.pulls(holding)) {
					me.shuffle(away, .24);
					if ((holding - End.FALLS) % (End.PULL * 2) == 0) {
						sound(ru.slaviki.horror.home.HomeInit.DRAG, held.position(), 1, .9f + random.nextFloat() * .15f);
					}
					if (holding % 4 == 0) {
						ru.slaviki.horror.track.Tracks.of(level).smear(level, held.position(), away);
					}
				} else if (holding < end.hit - 8) {
					me.setDeltaMovement(0, Math.min(0, me.getDeltaMovement().y), 0);
				} else {
					approach(1.9, .3);
				}
			}
		}
	}

	private void release() {
		ServerPlayer who = held;
		held = null;
		me.hold(false);
		me.face(0, 0);
		if (fate == Fate.WOUND && !who.isRemoved() && who.isAlive()) {
			ends("ранил и отпустил");
			spared(who);
			return;
		}
		ends("поймал и отпустил");
		leave(Intruder.RUN);
	}

	/** Ранил и отпустил. Охота после этого не кончается, остальные сцены - да */
	protected void spared(ServerPlayer who) {
		leave(Intruder.RUN);
	}

	private boolean killed;

	public boolean killed() {
		return killed;
	}

	/** Кого только что съел, и когда. null - уже ушёл от места или уходить незачем */
	private java.util.UUID eaten;
	private int eatenAt;

	/**
	 * Человек часто приходит в себя там же, где умер, и ещё стоящий рядом убийца оказался бы вторым в его видении. Пока у него темно и
	 * никого больше рядом нет, переносится вместе с телом в лес. При друзьях уходит ногами, а очнувшийся его не видит (HomeClient.dreams).
	 */
	private void slipsAway() {
		if (eaten == null || age - eatenAt < 5) {
			return;
		}
		ServerPlayer woken = level.getServer().getPlayerList().getPlayer(eaten);
		if (woken == null || age - eatenAt > 40) {
			eaten = null;
			return;
		}
		if (!ru.slaviki.horror.home.Comeback.playing(woken)) {
			return;
		}
		eaten = null;
		if (woken.level() != level || woken.distanceTo(me) > 40) {
			return;
		}
		for (Player other : level.players()) {
			if (other != woken && !other.isSpectator() && other.distanceTo(me) < 64) {
				return;
			}
		}
		for (int i = 0; i < 60; i++) {
			double angle = random.nextDouble() * Math.PI * 2, far = 26 + random.nextInt(14);
			BlockPos column = BlockPos.containing(woken.getX() + Math.cos(angle) * far, me.getY(), woken.getZ() + Math.sin(angle) * far);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			// с вышки земля далеко внизу, поэтому высота любая
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Sight.standable(level, feet)) {
				me.getNavigation().stop();
				me.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
				return;
			}
		}
	}

	/** На сколько блоков он в начале ошибается в том, где человек: знает район, а не точку. До 4 - сцена поставлена на это место */
	protected double rough() {
		return 4;
	}

	public void begin(Intruder body) {
		me = body;
		me.perform(this);
		// к дому иногда приходит в чужих ботинках: след человечий, выдаёт только шаг длиной 2.4 блока
		if (!Sight.anyoneSees(level, me.position())) {
			me.shoes(Evening.HOUSE.has(id) && random.nextInt(3) == 0);
		}
		me.mimic(null);      // чужое лицо трюк надевает сам, прошлое не остаётся
		me.senses().hint(target, rough());
		calm();
		me.steps(Intruder.Steps.SILENT);
	}

	/** Обычная поза: ничего от прошлого трюка или стадии */
	private void calm() {
		me.letGo();
		me.manner(null);
		me.mood(null);
		me.reach(false);
		me.hide(false);
		me.peek(0);
		me.raiseHand(0);
		me.gesture(Gesture.NONE);
		me.press(0);
		me.cross(false);
		me.hang(false);
		me.hold(false);
		me.face(0, 0);
		me.bend(0);
		me.setShiftKeyDown(false);
	}

	/** Трюки у дома: услышав заговорившего в шкафу вплотную, бросают своё дело */
	protected boolean listens() {
		return false;
	}

	/** Сцена на нескольких: первая цель вышла, а играть ещё есть перед кем. Тогда за уходом следит сам трюк. */
	protected boolean shared() {
		return false;
	}

	private int opening;
	private boolean resisted;

	protected boolean opens(Hiding.Spot spot, int beat) {
		Vec3 at = Vec3.atCenterOf(spot.block());
		if (beat == 1) {
			sound(IntruderSounds.STEP_FLOOR, me.position(), 1, .85f);
			opening = 30 + random.nextInt(21);
			resisted = false;
		}
		if (beat == 8) {
			me.tap();
			sound(IntruderSounds.KNOCK_WARDROBE, at, 1, .9f);
		}
		if (beat >= 8 && !resisted && level.getBlockState(spot.block()).getBlock() instanceof WardrobeBlock && ru.slaviki.horror.hide.Ties.held(target)) {
			resisted = true;
			opening *= 2;
		}
		return beat >= 8 + opening;
	}

	/** Сидит в машине или кресле. Полка вагона не в счёт: с неё он стаскивает, как из любого укрытия */
	protected static boolean carried(ServerPlayer who) {
		return who.isPassenger() && ru.slaviki.horror.hide.HideInit.pose(who) != ru.slaviki.horror.hide.HideInit.BUNK;
	}

	/** Первый раз за ночь отпускает. true, если захват продолжается. */
	protected boolean dragOut(ServerPlayer who) {
		Hiding.Spot spot = Hiding.of(who);
		Memory.of(level).person(who).hid(spot == null ? who.blockPosition() : spot.block());
		Hiding.expel(who);
		sound(IntruderSounds.KNOCK_WOOD, who.position().add(0, 1, 0), 2, .6f);
		scared(.8f);
		Memory memory = Memory.of(level);
		Memory.Person person = memory.person(who);
		person.resetNight(level);
		if (person.pulled) return true;
		person.pulled = true;
		memory.setDirty();
		peak();
		ends("вытащил и отпустил");
		leave(Intruder.WALK);
		return false;
	}

	/** Где встать, чтобы вытащенный оказался перед лицом, а не внутри него */
	protected Vec3 outside(Hiding.Spot spot) {
		Vec3 out = spot.front().subtract(Vec3.atCenterOf(spot.block())).multiply(1, 0, 1);
		if (out.lengthSqr() < .01) {
			return spot.front();
		}
		// не дальше вытянутой руки: с двух блоков это выглядело убийством сквозь дверцу
		for (double far = .9; far > .2; far -= .3) {
			Vec3 to = spot.front().add(out.normalize().scale(far));
			if (Sight.standable(level, BlockPos.containing(to))) {
				return to;
			}
		}
		return spot.front();
	}

	/** Тише этого - шорох: место он поймёт, а что там человек, ещё нет */
	private static final double VOICE = 5;

	/** Спрятанный в шкафу только что подал голос в шести блоках. Шорох и стук зубов голосом не считаются */
	protected boolean talking(Hiding.Spot spot) {
		Senses.Trace trace = me.senses().of(target);
		return (trace.kind == ru.slaviki.horror.api.Noise.Kind.VOICE || trace.kind == ru.slaviki.horror.api.Noise.Kind.RADIO) && level.getBlockState(spot.block()).getBlock() instanceof WardrobeBlock && level.getGameTime() - trace.heard < 10 && trace.muffled && trace.volume >= VOICE
				&& me.position().distanceTo(spot.front()) <= 6;
	}

	/** Второй звук у самой дверцы: человек внутри. Тихий шорох может быть и мышью */
	protected static boolean betrays(Senses.Trace trace) {
		return trace.muffled && (trace.kind == ru.slaviki.horror.api.Noise.Kind.VOICE || trace.kind == ru.slaviki.horror.api.Noise.Kind.RADIO || trace.volume >= VOICE);
	}

	protected static String proof(Senses.Trace trace) {
		return trace.kind.name().toLowerCase(java.util.Locale.ROOT);
	}

	/** На каком тике у шкафа начинает стучать */
	private static final int KNOCKS = 45;
	private Hiding.Spot overheard;
	private int listened;

	/** true - стоит у шкафа или уже переходит в охоту */
	private boolean wardrobe() {
		if (overheard == null) {
			Hiding.Spot spot = Hiding.of(target);
			if (spot == null || !talking(spot)) {
				return false;
			}
			if (Memory.of(level).phase(level) >= 3) {
				follow(HuntAct.ID);
				return true;
			}
			overheard = spot;
			me.raiseHand(0);
			scared(.4f);
			next();
		}
		// пока не охотится: постоял у самой дверцы, послушал и ушёл
		if (arriveSoft(overheard.front(), Intruder.CREEP, 1.8)) {
			hold(overheard.front());
			listened++;
		}
		Vec3 inside = Vec3.atCenterOf(overheard.block());
		me.look(inside.add(0, .6, 0), 10);
		me.bend(.55f);
		me.face(0, .35f);
		if (listened == KNOCKS) {
			// он знает, что там кто-то есть: стучит костяшками, рука бьёт вместе со звуком
			me.raiseHand((float) (overheard.block().getY() + 1.4 - me.getY()));
			sound(IntruderSounds.KNOCK_WARDROBE, inside, 1, 1);
		} else if (listened == KNOCKS + 10 || listened == KNOCKS + 18 || listened == KNOCKS + 37) {
			me.tap();
		} else if (listened == KNOCKS + 50) {
			me.raiseHand(0);
		}
		if (listened > KNOCKS + 80 || at > 260) {
			leave(Intruder.CREEP);
		}
		return true;
	}

	/** true - закончил, тело можно убрать */
	final boolean step() {
		at++;
		age++;
		for (int i = later.size() - 1; i >= 0; i--) {
			if (later.get(i).when <= age) {
				later.remove(i).run.run();
			}
		}
		if (!level.isPositionEntityTicking(me.blockPosition())) {
			return true;
		}
		slipsAway();
		if (me.mimic() != null && orphaned()) {
			return false;
		}
		if (leaving < 0 && !shared() && (target.isRemoved() || !target.isAlive() || target.level() != level || target.isSpectator())) {
			leave(Intruder.WALK);
		}
		if (holds()) {
			return false;
		}
		if (leaving < 0 && age > LONGEST && !attack() && me.feasts() == null && !me.isVehicle()) {
			ends("засиделся");
			leave(Intruder.WALK);
		}
		if (follow != null && leaving < 0) {
			return true;
		}
		if (leaping || me.leaps()) {
			leaping = me.leaping();
			at--;
			return false;
		}
		if (charge != null) {
			charge();
			return false;
		}
		if (leaving < 0 && pinned()) {
			run();
			return false;
		}
		if (composes() || climbsOut()) {
			at--;
			return false;
		}
		if (faced() || exposed() || flinches()) {
			return false;
		}
		if (leaving < 0) {
			if (!listens() || !wardrobe()) {
				run();
			}
			return false;
		}
		if (leaving == 0 && leavePace < Intruder.RUN && !me.isVehicle()) {
			Smash.passing(level, me);
			if (me.act() != this) {
				return false;      // увидел камеру и занялся ею: уходить будет уже SmashAct
			}
		}
		if (me.isVehicle() && (leaving > 20 * 9 || Sight.nearest(level, me.position()) > 45)) {
			me.ejectPassengers();        // бросил тело в чаще
		}
		return !me.isVehicle() && walkAway() || me.isVehicle() && walkAway() && drop();
	}

	/** Заперт нарочно, и трюк сам знает, что с этим делать: не обходит и не выскакивает */
	protected boolean pinned() {
		return false;
	}

	/** Идёт, а с места не сдвигается: яма или уступ выше шага. Берётся за край и вылезает. true - занят этим */
	private boolean climbsOut() {
		if (pull != null) {
			if (me.haul(pull) || ++pit > 140) {
				me.letGo();
				pull = null;
				pit = 0;
				retries = 0;
			}
			return pull != null;
		}
		if (detour != null) {
			if (++detouring > 45 || me.position().distanceTo(detour) < .9 || me.getNavigation().isDone()) {
				detour = null;
				me.getNavigation().stop();
				retryAt = 0;
			}
			return detour != null;
		}
		if (me.waitsDoor()) {
			pit = 0;
			return false;
		}
		boolean walks = me.getNavigation().isInProgress() || age - arriving <= 1 || leaving > 0;
		if (!walks || me.isVehicle() || me.climbs() || me.position().subtract(pitAt).horizontalDistanceSqr() > .5) {
			pitAt = me.position();
			pit = 0;
			return false;
		}
		if (pit > 18 && me.onGround()) {
			me.shuffle(Vec3.atBottomCenterOf(me.blockPosition()), .1);      // зацепился за угол: сперва на середину клетки
		}
		// на глазах у людей топтаться нельзя: решает за полсекунды
		boolean seen = pit > 9 && Sight.anyoneSees(level, me.position());
		if (++pit < (seen ? attack() ? 24 : 16 : 35) || !me.onGround() && pit < 60) {
			return false;
		}
		pit = seen ? 4 : 15;
		if (me.mimic() != null) {
			return detour();      // под чужим лицом не лезет и не скачет: отходит и обходит, как человек
		}
		BlockPos goal = me.getNavigation().getTargetPos();
		Vec3 way = goal == null ? me.getLookAngle() : Vec3.atCenterOf(goal).subtract(me.position());
		pull = net.minecraft.core.Direction.Plane.HORIZONTAL.stream()
				.sorted(java.util.Comparator.comparingDouble(in -> -way.x * in.getStepX() - way.z * in.getStepZ()))
				.map(in -> Ledge.find(level, me.blockPosition(), in, 2)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
		if (pull != null) {
			pit = 0;
			return true;
		}
		if (!attack() && (seen || jams > 1 || !me.onGround()) && leapAway(false)) {
			return true;
		}
		if (detour()) {
			return true;
		}
		if (seen && !attack() && leaving < 0 && !composedOnce) {
			LOG.info("Застрял на глазах: {} в {}, цель {}", id, me.blockPosition().toShortString(), goal == null ? "нет" : goal.toShortString());
			composedOnce = true;
			composed = COMPOSED;
			return true;
		}
		return false;
	}

	private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
	/** Застрял, и его видят: замирает, смотрит в ответ и медленно оседает, будто так и хотел. Потом уходит */
	private static final int COMPOSED = 70;
	private int composed;

	private boolean composes() {
		if (composed <= 0) {
			return false;
		}
		composed--;
		Player who = watcher(40);
		hold(me.position());
		if (who != null) {
			me.look(who.getEyePosition(), 6);
			me.turnTo(who.position(), 5);
		}
		me.bend(Math.min(.55f, (COMPOSED - composed) / 90f));
		if (composed == 0 || who == null) {
			composed = 0;
			me.bend(0);
			leave(who == null ? Intruder.WALK : Intruder.RUN);
		}
		return true;
	}

	private boolean leaping;
	/** Когда снова можно прыгать прочь: два прыжка подряд на глазах - это уже блоха, а не ужас */
	private int leapAt;
	private int exposure, walked;
	private double road;
	private Vec3 roadFrom = Vec3.ZERO, roadLast = Vec3.ZERO;
	private ServerPlayer charge;
	private int charging, windup = 9;

	/** Открывает ли он по пути закрытые двери. Нет - там, где створка сама часть сцены */
	protected boolean opensDoors() {
		return true;
	}

	/** Можно ли людям спокойно его разглядывать: только в сценах, поставленных ради взгляда */
	protected boolean posing() {
		return false;
	}

	/** Прыгает туда, где его не увидят, или хотя бы туда, где есть дорога. true - прыгнул */
	protected boolean leapAway(boolean hide) {
		if (me.isVehicle() || me.climbs() || me.mimic() != null || hide && age < leapAt) {
			return false;
		}
		leapAt = age + 20 * 8;
		double now = Sight.nearest(level, me.position());
		BlockPos goal = me.getNavigation().getTargetPos();
		Vec3 to = goal == null ? null : Vec3.atCenterOf(goal);
		Vec3 best = nearbySpot(me.position(), 3, hide ? 10 : 7, p -> {
			if (Math.abs(p.y - me.getY()) > 4 || hide && Sight.nearest(level, p) < Math.min(now + 2, 12) || Sight.nearest(level, p) < 4 || !me.clearArc(p)) {
				return 0;
			}
			boolean seen = Sight.anyoneSees(level, p);
			return 5 + random.nextDouble() + (seen ? 0 : hide ? 6 : 2) - (to == null || hide ? 0 : p.distanceTo(to) * .1);
		});
		if (best == null) {
			return false;
		}
		me.leap(best);
		leaping = true;
		sound(IntruderSounds.RUSH, me.position(), .9f, 1.15f);
		pit = jams = 0;
		return true;
	}

	/** Один раз за сцену: дальше он уже убегает или держит */
	private boolean faced;

	/** Своё он уже сделал: больше ни на кого не бросается, только уходит */
	protected void settled() {
		faced = true;
	}

	private boolean grabs;

	/**
	 * К нему подошли вплотную или выбежали навстречу. Пройти мимо, будто человека нет, нельзя: разворот рывком, лицо, бросок.
	 * В первые дни только пугает и срывается прочь, позже хватает.
	 */
	private boolean faced() {
		if (faced || attack() && leaving < 0 || posing() && leaving < 0 || me.isVehicle() || me.climbs() || me.mimic() != null || me.holdsVictim()) {
			return false;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive() || player.isSleeping() || me.distanceTo(player) > 6 || Hiding.of(player) != null
					|| me.senses().concealed(level, player) && !me.senses().sees(player)
					|| !Sight.looks(player, me.eyes(), 75) && !Sight.looks(player, me.position().add(0, 1.4, 0), 75) || walled(player)) {
				continue;
			}
			faced = true;
			scared(.6f);
			sting(player);
			rush(player, Memory.of(level).phase(level) > 0 && !player.getAbilities().invulnerable);
			return true;
		}
		return false;
	}

	/** Между ними стекло, стена или закрытая дверь: видеть можно, броситься нельзя */
	protected final boolean walled(ServerPlayer player) {
		return level.clip(new net.minecraft.world.level.ClipContext(me.position().add(0, 1.2, 0), player.position().add(0, 1.2, 0),
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, me)).getType() != net.minecraft.world.phys.HitResult.Type.MISS;
	}

	/** grab - бросок может закончиться захватом, иначе в последний миг уходит вбок */
	private void rush(ServerPlayer who, boolean grab) {
		charge = who;
		charging = 0;
		grabs = grab && (attack() || Memory.of(level).phase(level) > 2 && !Memory.of(level).peaceful(level));      // в первые дни и в тихую ночь только пугает
		detour = null;
		pull = null;
		me.letGo();
		me.raiseHand(0);
		me.press(0);
	}

	/** Топчется, кружит или его слишком долго разглядывают: зритель получает не тупящего моба, а рывок. true - занят этим */
	private boolean exposed() {
		if (me.isVehicle() || me.climbs() || me.mimic() != null) {
			return false;
		}
		// много прошёл, а никуда не ушёл
		road += me.position().distanceTo(roadLast);
		roadLast = me.position();
		if (++walked >= 80) {
			boolean circles = road > 7 && me.position().distanceTo(roadFrom) < 1.6 && !attack();
			walked = 0;
			road = 0;
			roadFrom = me.position();
			if (circles && Sight.anyoneSees(level, me.position())) {
				if (leaving < 0) {
					leave(Intruder.RUN);
				}
				if (leapAway(true)) {
					return true;
				}
			}
		}
		if (posing() && leaving < 0 || attack() && leaving < 0) {
			exposure = 0;
			return false;
		}
		Player who = age % 4 == 0 ? watcher(30) : null;
		if (age % 4 == 0) {
			exposure = who != null && who.distanceTo(me) < 40 ? exposure + 4 : Math.max(0, exposure - 8);
		}
		if (who == null || exposure < 20 * 5 || leavePace >= Intruder.RUN && leaving >= 0 && exposure < 20 * 9) {
			return false;
		}
		exposure = -20 * 20;
		scared(.5f);
		if (who instanceof ServerPlayer seer && seer.distanceTo(me) < 24 && !faced && Memory.of(level).phase(level) > 0 && random.nextInt(5) < 3) {
			rush(seer, random.nextInt(3) == 0);      // насмотрелся - бросается прямо на того, кто смотрит
			return true;
		}
		if (leaving < 0) {
			leave(Intruder.RUN);
		}
		return leapAway(true);
	}

	/** Столько закрывается от луча, прежде чем бежать */
	private static final int FLINCHES = 15;
	private int flinch;

	/**
	 * Застали светом: отшатывается и закрывает лицо, и только потом бежит. Видно, что свет ему неприятен, значит, фонарик - ответ.
	 * Раз за сцену и только если правда светят в упор.
	 */
	private boolean flinches() {
		if (flinch < 0 || attack() || faced || me.isVehicle() || me.climbs() || me.mimic() != null || me.hangs()) {
			return false;
		}
		if (flinch == 0) {
			if (leaving != 0 || leavePace < Intruder.RUN || !(watcher(26) instanceof ServerPlayer seer) || seer.distanceTo(me) > 18 || !Flicker.lit(seer)) {
				return false;
			}
			me.getNavigation().stop();
			me.gesture(Gesture.FLINCH);
			me.face(.35f, .2f);
			me.look(seer.getEyePosition(), 40);
			me.turnTo(seer.position(), 40);
			scared(.2f);
		}
		if (++flinch < FLINCHES) {
			if (watcher(60) instanceof ServerPlayer seer) {
				me.shuffle(me.position().add(me.position().subtract(seer.position()).multiply(1, 0, 1).normalize()), .05);
			}
			return true;
		}
		flinch = -1;
		me.gesture(Gesture.NONE);
		me.face(0, 0);
		me.look(null, 20);
		return false;
	}

	private void charge() {
		charging++;
		me.look(charge.getEyePosition(), 40);
		boolean close = me.distanceTo(charge) < 5;
		if (charging == 1) {
			windup = close ? 9 : 17;      // издалека есть время вырасти и показать когти: это и видно, и это секунда, чтобы бежать
		}
		if (charging < windup) {
			me.getNavigation().stop();      // замер, голова дёрнулась к нему
			if (!close && charging == 4 && level.getBlockState(me.blockPosition().above(4)).isAir()) {
				me.gesture(Gesture.REAR);
				me.face(.8f, .3f);
			}
			me.turnTo(charge.position(), close ? 60 : 30);
			if (charging < 4) {
				me.face(0, .45f);
			}
			if (close && charging == 6) {
				sound(IntruderSounds.LUNGE, me.eyes(), 1, 1);
				me.face(1, .1f);
			}
			return;
		}
		if (grabs && !charge.isRemoved() && charge.isAlive() && !shielded(charge) && me.distanceTo(charge) < 2.3 && Math.abs(charge.getY() - me.getY()) < 2.2 && !charge.getAbilities().invulnerable) {
			ServerPlayer caught = charge;
			charge = null;
			grab(caught);
			return;
		}
		if (charging == windup) {
			me.gesture(Gesture.NONE);
			me.steps(Intruder.Steps.HEAVY);
			me.reach(true);
			me.face(1, 0);
			sound(IntruderSounds.RUSH, me.position(), 1.4f, .85f);
		}
		boolean way = charging % 4 != 1 || me.go(charge.position(), Intruder.RUN * 1.15);
		if (!way || charging > (grabs ? 60 : 40) + windup - 9 || charge.isRemoved() || !grabs && me.distanceTo(charge) < 4.2) {
			if (way && !charge.isRemoved() && !grabs) {
				sting(charge);
				sound(IntruderSounds.LUNGE, me.eyes(), .9f, 1);
			}
			charge = null;
			me.reach(false);
			me.face(0, 0);
			leave(Intruder.RUN);
			leapAway(true);
		}
	}

	private boolean detour() {
		jams = me.position().distanceTo(jammedAt) < 5 ? jams + 1 : 1;
		jammedAt = me.position();
		me.getNavigation().stop();
		Vec3 aside = nearbySpot(me.position(), 2, 3 + jams * 1.5, p -> Math.abs(p.y - me.getY()) > 3 ? 0 : 1 + random.nextDouble());
		if (aside == null) {
			double far = 0;
			for (var spot : ru.slaviki.horror.intruder.path.Reach.around(level, me.blockPosition(), 10)) {
				double d = spot.at().distanceTo(me.position());
				if (d >= 2 && d > far) {
					far = d;
					aside = spot.at();
				}
			}
		}
		if (jams > 4 && aside != null && !Sight.anyoneSees(level, me.position()) && !Sight.anyoneSees(level, aside)) {
			me.moveTo(aside.x, aside.y, aside.z);       // крайний случай, и только когда этого никто не увидит
			jams = 0;
		} else if (aside != null && me.go(aside, Intruder.WALK)) {
			detour = aside;
			detouring = 0;
		}
		pit = 0;
		return detour != null;
	}

	public boolean leaves() {
		return leaving >= 0;
	}

	public boolean failed() {
		return failed;
	}

	String why() {
		return why;
	}

	/** Чем кончилось, словами: для дневника и прогонов. Считается первое */
	private String ending = "";

	private boolean foiled;

	/** Дали отпор: сцена напугала, но в следующий раз он этого человека так пугать не станет */
	protected void foiled(String how) {
		foiled = true;
		ends(how);
	}

	boolean foiled() {
		return foiled;
	}

	protected void ends(String how) {
		if (ending.isEmpty()) {
			ending = how;
		}
	}

	String ending() {
		return ending;
	}

	public float fear() {
		return fear;
	}

	/** Кому достанется продолжение: к месту мог прийти не тот, кого пугали */
	protected ServerPlayer prey;

	public ServerPlayer prey() {
		return prey != null ? prey : target;
	}

	public ServerPlayer target() {
		return target;
	}

	/** Удар в ушах у того, кто вдруг его увидел. Не чаще раза в пять минут: частый перестаёт пугать. */
	protected void sting(Player who) {
		me.pleased();
		if (!(who instanceof ServerPlayer player)) {
			return;
		}
		Memory.Person person = Memory.of(level).person(player);
		if (level.getGameTime() - person.stung > 20 * 60 * 5) {
			person.stung = level.getGameTime();
			player.playNotifySound(IntruderSounds.SEEN, SoundSource.HOSTILE, 1, 1);
		}
	}

	/** Сбрасывает чужое лицо на глазах */
	protected void unmask() {
		me.setShiftKeyDown(false);
		me.mimic(null);
		me.face(.8f, 0);
		sound(IntruderSounds.RUSH, me.position(), 1.6f, .7f);
	}

	/** Лицо сходит, и он бежит прочь. Гримаса держится и на бегу: её должны успеть увидеть */
	protected void sheds() {
		unmask();
		leave(Intruder.RUN);
		me.face(.8f, 0);
		later(30, () -> me.face(0, 0));
	}

	/** Хозяин лица погиб или вышел из игры: мёртвого и ушедшего он не изображает ни секунды. true - сорвался */
	private boolean orphaned() {
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(me.mimic());
		if (owner != null && owner.isAlive() && !owner.isSpectator()) {
			return false;
		}
		ends(owner == null ? "друг вышел" : "друг погиб");
		settled();
		scared(.4f);
		sheds();
		return true;
	}

	/** Его обвинили верно: лицо осыпается, он кричит и бежит. До рассвета только смотрит, а на снегу остаётся лоскут. */
	void unveiled() {
		if (me.mimic() == null) {
			return;
		}
		foiled("обвинили верно");
		Memory.of(level).person(target).sharper();
		unmask();
		scared(.8f);
		settled();
		sound(IntruderSounds.LUNGE, me.eyes(), 2, .8f);
		level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, me.getX(), me.getY() + 1, me.getZ(), new net.minecraft.world.item.ItemStack(ru.slaviki.horror.badge.Badges.SCRAP)));
		Memory.of(level).provoke(level, Evening.WATCH);
		follow = null;
		leave(Intruder.RUN);
	}

	/** Вернуть в мире всё, что тронул ради сцены. Зовут при любом конце: спугнули, цель вышла, тело убрали, сервер закрывают. Можно звать дважды */
	protected void undo() {
	}

	protected void scared(float amount) {
		fear = Math.min(.8f, fear + amount);
	}

	/** Ничего не вышло и никто ничего не видел */
	private static String caller(String method) {
		return StackWalker.getInstance().walk(steps -> steps.dropWhile(s -> s.getMethodName().equals("caller") || s.getMethodName().equals(method)).limit(3)
				.map(s -> s.getClassName().substring(s.getClassName().lastIndexOf('.') + 1) + ":" + s.getLineNumber()).collect(java.util.stream.Collectors.joining(" < ")));
	}

	protected void fail() {
		if (!failed) {
			why = caller("fail");
		}
		failed = true;
		leave(Intruder.WALK);
	}

	protected void leave(double pace) {
		if (leaving < 0) {
			leaving = 0;
			if (why.isEmpty()) {
				why = caller("leave");      // кто решил уйти: без этого по дневнику не понять, почему сцена кончилась раньше
			}
			// стоял вплотную к стволу или двери, и его заметили: потом там найдут борозды
			if (fear > 0 && me.mimic() == null && !me.isInvisible() && random.nextInt(3) == 0) {
				Vec3 from = me.position();
				Omens.Later.in(level, 60, () -> Claws.parting(level, from));
			}
		}
		leavePace = pace;
		escapeTarget = null;
		leavePos = me.position();
		leaveStall = 0;
		calm();
		me.getNavigation().stop();
		me.steps(pace == Intruder.RUN ? Intruder.Steps.PLAYER : Intruder.Steps.SILENT);
	}

	/** Его ударили или подошли вплотную */
	protected void touched() {
		boolean alreadyLeaving = leaves();
		foiled("ударили");
		scared(.4f);
		leave(Intruder.RUN);
		if (alreadyLeaving) {
			composed = 0;
			if (!leapAway(true)) {
				detour();
			}
		}
		me.wound(25);
	}

	/** Обожгли огнём (например, зажигалкой): не стоит столбом и не даёт запереть себя */
	protected void burned() {
		if (age - burnAt < 15) {
			return;
		}
		burnAt = age;
		composed = 0;
		me.setRemainingFireTicks(Math.min(me.getRemainingFireTicks(), 40));
		if (!leaves()) {
			scared(.3f);
			leave(Intruder.RUN);
		}
		if (!leapAway(true)) {
			detour();
		}
	}

	/** Над ним загорелась ракета: бежит. Двойник не бежит, иначе ракета разоблачала бы его даром. */
	void dazzled() {
		if (me.mimic() == null && !leaves()) {
			foiled("ракета");
			scared(.2f);
			settled();
			leave(Intruder.WALK * 1.25);
			me.wound(20 * 6);
		}
	}

	private boolean drop() {
		me.ejectPassengers();
		return true;
	}

	private int chased, waits;
	private Vec3 corner;
	private boolean trapped;

	/** За ним гонятся. Забежал за угол и ждёт там, пока погоня сама не выбежит на него. true - занят этим */
	private boolean ambush() {
		if (corner != null) {
			waits++;
			boolean there = arriveSoft(corner, Intruder.RUN, 1);
			if (there) {
				hold(corner);
				me.turnTo(target.position(), 12);
				me.look(target.getEyePosition(), 14);
			}
			if (there && me.distanceTo(target) < 5.5 && Sight.clear(level, me.eyes(), target.getEyePosition())) {
				corner = null;
				scared(.8f);
				sting(target);
				if (Memory.of(level).phase(level) > 2) {
					follow = HuntAct.ID;       // теперь его очередь
					leaving = -1;
				} else {
					me.face(1, .2f);
					sound(IntruderSounds.LUNGE, me.eyes(), 1, 1);
					later(16, () -> me.face(0, 0));
				}
				return follow != null;
			}
			if (waits > 130) {
				corner = null;
			}
			return corner != null;
		}
		boolean behind = leavePace >= Intruder.RUN && !me.isVehicle() && me.distanceTo(target) < 18
				&& target.getKnownMovement().multiply(1, 0, 1).dot(me.position().subtract(target.position()).normalize()) > .12;
		chased = behind ? chased + 1 : Math.max(0, chased - 1);
		if (chased < 40 || trapped || attack()) {
			return false;
		}
		trapped = true;
		waits = 0;
		Vec3 eye = target.getEyePosition();
		Vec3 ahead = me.position().add(me.position().subtract(target.position()).multiply(1, 0, 1).normalize().scale(6));
		corner = nearbySpot(ahead, 0, 8, p -> p.distanceTo(target.position()) < me.distanceTo(target) + 1 || Sight.figure(level, eye, p) ? 0
				: 10 - p.distanceTo(me.position()) * .5 + random.nextDouble());
		return corner != null;
	}

	private boolean walkAway() {
		leaving++;
		if (ambush()) {
			return false;
		}
		if (me.position().distanceToSqr(leavePos) > .64) {
			leavePos = me.position();
			leaveStall = 0;
		} else {
			leaveStall++;
		}
		double near = Sight.nearest(level, me.position());
		// исчезает, только когда этого никто не может увидеть
		if (leaving > 40 && near > (leaving > 20 * 40 ? 12 : 26) && !Sight.anyoneSees(level, me.position())) {
			return true;
		}
		// в чужом лице он не прыгает и из ямы не вылезает: не дали уйти человеком - уходит собой
		if (me.mimic() != null && leaving > 20 * 25) {
			if (near > 8 && !Sight.anyoneSees(level, me.position())) {
				return true;
			}
			scared(.4f);
			unmask();
			leave(Intruder.RUN);
			later(20, () -> me.face(0, 0));
		}
		if (escapeTarget != null) {
			Guide.State state = me.guide().toward(escapeTarget, leavePace, 1.8, Search.Style.RUSH);
			if (state == Guide.State.THERE || state == Guide.State.NO_WAY) {
				escapeTarget = null;
			}
		} else if (leaveStall > 40 && leaveStall % 25 == 0) {
			Vec3 best = null;
			double far = 0;
			for (var spot : ru.slaviki.horror.intruder.path.Reach.around(level, me.blockPosition(), 22)) {
				double d = Sight.nearest(level, spot.at());
				if (spot.steps() >= 4 && !Sight.anyoneSees(level, spot.at()) && d > far) {
					far = d;
					best = spot.at();
				}
			}
			escapeTarget = best;
		}
		if (leaveStall > 20 * 6 && !Sight.anyoneSees(level, me.position())) {
			return true;
		}
		if (leaveStall > 20 * 10) {
			if (me.mimic() != null) {
				unmask();
				leavePace = Intruder.RUN;
			}
			leapAway(true);
		}
		if (leaveStall > 20 * 16) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, me.getX(), me.getY() + 1.4, me.getZ(), 18, .4, .8, .4, .02);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.ASH, me.getX(), me.getY() + 1.4, me.getZ(), 24, .5, .9, .5, .02);
			sound(IntruderSounds.RUSH, me.position(), 1.1f, .7f);
			return true;
		}
		// заперли или не сводят глаз: вечно стоять здесь он не будет, иначе у всех остальных не случится ничего
		if (leaving > 20 * 60 && near > 5 && !Sight.anyoneSees(level, me.position())) {
			return true;
		}
		if (leaving > 20 * 50) {
			// с него не сводят глаз: на виду не исчезает никогда, сперва прыжок с глаз долой
			if (leaving > 20 * 75 || leaving % 40 == 0 && !leapAway(true)) {
				return leaving > 20 * 75;
			}
		}
		glance();
		if (leavePace < Intruder.RUN && near < 7 && me.mimic() == null) {
			leave(Intruder.RUN);
		}
		if (leavePace == Intruder.RUN && near < 12 && me.getNavigation().isInProgress()) {
			me.getNavigation().setSpeedModifier(Intruder.RUN * 1.6);       // догнать его бегом нельзя
		}
		if (leavePace == Intruder.CREEP) {
			// крадётся, один раз оглядывается, дальше идёт обычным шагом
			Vec3 back = me.senses().of(target).where;
			me.look(leaving > 45 && leaving < 75 && back != null ? back.add(0, 1.5, 0) : null, 7);
			if (near > 18 && leaving > 80) {
				leavePace = Intruder.WALK;
				me.getNavigation().setSpeedModifier(Intruder.WALK);
			}
		}
		if (escapeTarget == null && me.getNavigation().isDone() && leaving % 10 == 1) {
			Vec3 from = me.senses().of(target).where;
			Vec3 away = from == null ? new Vec3(random.nextGaussian(), 0, random.nextGaussian()) : me.position().subtract(from).multiply(1, 0, 1);
			escape(away.lengthSqr() < .01 ? new Vec3(1, 0, 0) : away.normalize());
			if (leavePace != Intruder.CREEP && !me.wounded()) {
				me.look(null, 10);
			}
		}
		return false;
	}

	/** Уходит туда, где его скорее потеряют из виду: подальше от всех людей, за деревья и склоны, а не просто по прямой */
	private void escape(Vec3 away) {
		record Way(Vec3 to, double worth) {
		}
		java.util.List<Way> ways = new java.util.ArrayList<>();
		// под землёй поверхность не поможет: уходит дальше по пещере
		boolean deep = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, me.blockPosition()).getY() - me.getY() > 6;
		if (deep) {
			double now = Sight.nearest(level, me.position());
			Vec3 bestReach = null;
			double bestWorth = Double.NEGATIVE_INFINITY;
			for (var spot : ru.slaviki.horror.intruder.path.Reach.around(level, me.blockPosition(), 26)) {
				if (spot.steps() < 6) {
					continue;
				}
				double worth = Math.max(0, Sight.nearest(level, spot.at()) - now) + (Sight.anyoneSees(level, spot.at()) ? 0 : 18) + random.nextDouble();
				if (worth > bestWorth) {
					bestWorth = worth;
					bestReach = spot.at();
				}
			}
			if (bestReach != null) {
				ways.add(new Way(bestReach, 10));
			}
			for (int i = 0; i < 3; i++) {
				Vec3 to = Stage.cave(level, me.position(), 8, 26, p -> Math.max(0, Sight.nearest(level, p) - now) + (Sight.anyoneSees(level, p) ? 0 : 12) + random.nextDouble());
				if (to != null) {
					ways.add(new Way(to, -i));
				}
			}
		}
		for (int i = 0; i < 14; i++) {
			float turn = (random.nextFloat() - .5f) * 2.6f;
			Vec3 to = deep ? null : ground(me.position().add(away.yRot(turn).scale(16 + random.nextInt(18))));
			if (to == null) {
				continue;
			}
			double worth = Math.min(40, Sight.nearest(level, to)) * .05 - Math.abs(turn) * .35;
			Vec3 half = me.position().lerp(to, .5);
			worth += Math.min(0, Sight.nearest(level, half) - 6) * .4;       // не мимо людей
			if (!Sight.anyoneSees(level, to)) {
				worth += 1.4;
			}
			ways.add(new Way(to, worth));
		}
		ways.sort(java.util.Comparator.comparingDouble(way -> -way.worth));
		for (Way way : ways.subList(0, Math.min(4, ways.size()))) {
			if (me.go(way.to, leavePace)) {
				return;
			}
		}
		if (!ways.isEmpty()) {
			escapeTarget = ways.getFirst().to;
		}
	}

	/** На бегу изредка оглядывается: гонятся ли. Любопытный чаще, осторожный коротко. */
	private void glance() {
		if (leavePace == Intruder.CREEP || me.isVehicle()) {
			return;
		}
		Vec3 back = me.senses().of(target).where;
		if (me.wounded()) {
			me.look(back == null ? null : back.add(0, 1.5, 0), 12);      // уходит боком и не сводит глаз
			return;
		}
		int slot = leaving % 55;
		if (back != null && slot == 24 && random.nextFloat() < Memory.of(level).temper().curious()) {
			me.look(back.add(0, 1.4, 0), 22);
		} else if (slot == 36) {
			me.look(null, 16);
		}
	}

	/** Дойти до места. true - пришёл. Не вышло три раза - уходит. */
	protected boolean arrive(Vec3 to, double pace, double close) {
		if (me.position().multiply(1, 0, 1).distanceTo(to.multiply(1, 0, 1)) < close && Math.abs(me.getY() - to.y) < 1.5) {
			me.getNavigation().stop();
			return true;
		}
		if (guided) {
			Guide.State state = me.guide().toward(to, pace, close, Search.Style.RUSH);
			if (state == Guide.State.NO_WAY) {
				fail();
			}
			return state == Guide.State.THERE;
		}
		// дорога кончается в шаге от места: дотягивается напрямик, а если топчется пять секунд, бросает
		if (age - arriving > 1 || me.position().subtract(stuckAt).horizontalDistanceSqr() > 1) {
			stuckAt = me.position();
			stuck = 0;
		}
		arriving = age;
		stuck++;
		if (stuck > 30 && me.position().distanceTo(to) < 2.4 && me.onGround()) {
			me.shuffle(to, .1);
		}
		if (stuck > 100) {
			fail();
			return false;
		}
		// застрял или дорогу перекрыли: пробует снова раз в полсекунды, а не каждый тик
		if (me.getNavigation().isDone() && at >= retryAt) {
			retryAt = at + 10;
			if (!me.go(to, pace) && ++retries > 1) {
				guided = true;      // пешком не дойти: калитка, лестница, стена, провал
			}
		}
		return false;
	}

	private boolean guided;

	/** То же, что arrive, но крадучись: от укрытия к укрытию, просветы перебегает, пока не смотрят */
	protected boolean sneak(Vec3 to, double pace, double close) {
		return sneak(to, pace, close, false);
	}

	/** soft - нет дороги, не страшно: попробует ещё */
	protected boolean sneak(Vec3 to, double pace, double close, boolean soft) {
		Guide.State state = me.guide().toward(to, pace, close, Search.Style.SHADOW);
		if (state == Guide.State.WAITS) {
			count(null);
		}
		if (state == Guide.State.NO_WAY) {
			return soft ? arriveSoft(to, pace, close) : arrive(to, pace, close);
		}
		return state == Guide.State.THERE;
	}

	private Vec3 guess, went = Vec3.ZERO;
	private long guessed;
	private boolean strides;

	/** Потерял из виду: сперва туда, где видел, потом туда, куда человек шёл и куда обычно отсюда ходит. Свернул - не нашёл */
	protected Vec3 trail(Senses.Trace trace) {
		Vec3 moves = target.getKnownMovement().multiply(1, 0, 1);
		if (trace.visible) {
			strides = moves.lengthSqr() > .0025;
			went = strides ? moves.normalize() : went;
			guess = null;
			return trace.where;
		}
		if (guess != null && guessed == trace.when) {
			return guess;
		}
		guess = null;
		long since = level.getGameTime() - trace.when;
		if (strides && trace.seen >= trace.when - 2 && since < 50) {
			// тот шёл и скрылся за стволом: ведёт его взглядом дальше, а не к месту, где он уже не стоит
			Vec3 on = trace.where.add(went.scale(Math.min(10, since * .2)));
			Vec3 land = Stage.under(level, me.blockPosition()) ? on : ground(on);
			return land == null ? trace.where : land;
		}
		if (since > 20 && me.position().distanceTo(trace.where) < 3.5 && empty(trace.where, since)) {
			Vec3 to = trace.where.add(Memory.of(level).person(target).heading(trace.where, went.lengthSqr() > 0 ? went : me.getViewVector(1).multiply(1, 0, 1).normalize()).scale(9));
			Vec3 land = Stage.under(level, me.blockPosition()) ? to : ground(to);
			guess = land == null ? trace.where : land;
			guessed = trace.when;
		}
		return guess == null ? trace.where : guess;
	}

	/** «Здесь его нет» решает, посмотрев на само место: за дверью или за спиной человек может стоять в трёх шагах */
	private boolean empty(Vec3 where, long since) {
		Vec3 body = where.add(0, 1, 0), to = body.subtract(me.eyes());
		return Sight.clear(level, me.eyes(), body) && (since > 70 || to.length() < 1 || me.gaze().dot(to.normalize()) > .8);
	}

	/** Стоит и пересчитывает людей: долгий взгляд на одного, потом на другого. Один человек - смотрит на него или на место. */
	protected void count(Vec3 otherwise) {
		java.util.List<Vec3> known = new java.util.ArrayList<>();
		for (ServerPlayer player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (trace.where != null && level.getGameTime() - trace.when < 200 && !player.isSpectator()) {
				known.add(trace.where.add(0, 1.5, 0));
			}
		}
		Vec3 to = known.size() > 1 || otherwise == null && !known.isEmpty() ? known.get(age / 34 % known.size()) : otherwise;
		if (to != null) {
			me.look(to, 7);
		}
	}

	/** Внимание к чужому взгляду: копится, пока смотрят, и уходит вдвое быстрее. Отвечает не сразу, а как живой. */
	private int attention, gazed, dared, contacts;
	private Vec3 dodge;
	private double met;

	/**
	 * На него смотрят. true - занят этим, трюк ждёт. На каждую встречу взглядов одно решение: смотреть в ответ, шагнуть за укрытие
	 * или исчезнуть. Отвернулись, пока он смотрел в ответ, - продолжает своё, уже ближе.
	 */
	protected boolean stared(double angle) {
		if (dodge != null) {
			if (arriveSoft(dodge, Intruder.RUN, 1.1) || ++gazed > 60) {
				hold(me.position());
				count(null);
				if (gazed++ > 90) {      // постоял за укрытием и взялся за своё
					dodge = null;
					attention = gazed = 0;
					next();
				}
			}
			return true;
		}
		Player who = watcher(angle);
		attention = who != null ? Math.min(24, attention + 1) : Math.max(0, attention - 2);
		if (attention == 0 && gazed > 0) {
			gazed = 0;
			me.face(0, 0);
		}
		if (gazed == 0 && attention < 6) {
			return false;
		}
		me.getNavigation().stop();
		if (who == null) {
			return attention > 0;
		}
		double far = me.distanceTo(who);
		if (gazed++ == 0) {
			met = far;
			dared = 20 + random.nextInt(36);
			int eyes = 0;
			for (Player player : level.players()) {
				eyes += Sight.looks(player, me.eyes(), 30) ? 1 : 0;
			}
			scared(.2f);
			sting(who);
			if (++contacts > 3 || eyes > 1 || far < 7) {
				scared(.3f);
				leave(Intruder.RUN);
				return true;
			}
		}
		me.turnTo(who.position(), 5);
		me.look(who.getEyePosition(), 9);
		if (gazed > 14) {
			me.face(0, contacts % 2 == 0 ? -.28f : .28f);       // медленно склоняет голову, не отводя глаз
		}
		if (gazed > dared || far < met - 3) {
			scared(.25f);
			me.face(0, 0);
			// идут к нему или насмотрелся: шаг за ближайшее укрытие, и там, куда смотрят, уже пусто
			dodge = nearbySpot(me.position(), 2, 8, p -> p.distanceTo(who.position()) < 6 || Sight.figure(level, who.getEyePosition(), p) ? 0
					: 10 - p.distanceTo(me.position()) + random.nextDouble());
			gazed = 1;
			if (dodge == null || !me.go(dodge, Intruder.RUN)) {
				dodge = null;
				leave(random.nextBoolean() ? Intruder.RUN : Intruder.CREEP);
			}
		}
		return true;
	}

	protected void next() {
		guided = false;
		at = 0;
		retries = 0;
		retryAt = 0;
		softLost = 0;
		escapeTarget = null;
	}

	/** Под землёй берёт пол пещеры, а не поверхность над ней */
	protected Vec3 nearbySpot(Vec3 around, double min, double max, java.util.function.ToDoubleFunction<Vec3> score) {
		return Stage.under(level, BlockPos.containing(around))
				? Stage.cave(level, around, min, max, score)
				: Stage.spot(level, around, min, max, score);
	}

	protected Vec3 ground(Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
			return null;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
		return Math.abs(top.getY() - at.y) < 14 && Sight.standable(level, top) ? Vec3.atBottomCenterOf(top) : null;
	}

	/** Кто-то смотрит на него: на лицо или на грудь */
	protected Player watcher(double angle) {
		Vec3 chest = me.position().add(0, 2.4 - 1.4 * me.bend(), 0);
		for (Player player : level.players()) {
			if (Sight.looks(player, me.eyes(), angle) || Sight.looks(player, chest, angle)) {
				return player;
			}
		}
		return null;
	}

	/** Человек рядом, и он об этом знает по глазам или ушам */
	protected boolean cornered(double distance) {
		for (Player player : level.players()) {
			Senses.Trace trace = me.senses().of(player);
			if (!player.isSpectator() && trace.where != null && level.getGameTime() - trace.when < 40
					&& trace.where.distanceTo(me.position()) < distance) {
				return true;
			}
		}
		return false;
	}

	protected void sound(SoundEvent sound, Vec3 at, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
	}
}
