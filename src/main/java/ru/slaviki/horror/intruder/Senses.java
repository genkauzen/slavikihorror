package ru.slaviki.horror.intruder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.GameEventListener;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;

/** Всё, что Intruder знает о людях рядом. Только увиденное и услышанное: координат игроков трюки у сервера не берут. */
public final class Senses implements GameEventListener {
	private static final int RADIUS = 64;

	/** Что известно об одном игроке */
	public static final class Trace {
		/** 0 - не замечал, 1 - уверен */
		public float notice;
		public boolean visible;
		public Vec3 where;
		public long when = Long.MIN_VALUE;
		/** Когда в последний раз правда услышал: подсказки режиссёра не в счёт */
		public long heard = -1000;
		/** Последний звук шёл изнутри мебели: глухо, но понятно, что из шкафа или из-под кровати. volume - каким громким он был для него */
		public boolean muffled;
		public double volume;
		public Noise.Kind kind = Noise.Kind.OTHER;
		/** Насколько ошибается точка, в блоках */
		public double error;
		/** Когда в последний раз видел своими глазами */
		public long seen = -1000;
		/** Видел, как человек сюда залез: прятаться уже бесполезно. null - не видел */
		public Hiding.Spot hid;
		/** Где человек прятался на прошлой проверке */
		private BlockPos nook;
	}

	/** Столько тиков после последнего взгляда он ещё понимает, куда человек делся */
	private static final int GLIMPSE = 14, GUESS = 50;

	private final Intruder me;
	private final PositionSource source;
	private final Map<UUID, Trace> traces = new HashMap<>();

	Senses(Intruder me) {
		this.me = me;
		this.source = new EntityPositionSource(me, 1.6f);
	}

	public Trace of(Player player) {
		return traces.computeIfAbsent(player.getUUID(), id -> new Trace());
	}

	/** Режиссёр подсказывает район, а не точку */
	public void hint(Player player, double error) {
		Vec3 where = player.position();
		for (int i = 0; error > 4 && i < 12; i++) {
			// ошибается местом, где можно стоять: иначе ломал бы стену ради точки в камне
			double angle = me.getRandom().nextDouble() * Math.PI * 2, far = me.getRandom().nextDouble() * error;
			BlockPos feet = BlockPos.containing(where.add(Math.cos(angle) * far, 0, Math.sin(angle) * far));
			for (int dy : new int[]{0, 1, -1}) {
				if (Sight.standable(me.level(), feet.above(dy))) {
					note(of(player), Vec3.atBottomCenterOf(feet.above(dy)), error);
					return;
				}
			}
		}
		note(of(player), where, error);
	}

	public boolean sees(Player player) {
		Trace trace = of(player);
		return trace.visible && trace.notice >= 1;
	}

	void tick(ServerLevel level) {
		Pets.tick(level, me);
		traces.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive() || player.distanceToSqr(me) > RADIUS * RADIUS) {
				Trace trace = traces.get(player.getUUID());
				if (trace != null) {
					trace.visible = false;
				}
				continue;
			}
			Trace trace = of(player);
			hides(trace, player);
			float seen = visibility(level, player);
			trace.visible = seen > 0;
			if (seen > 0) {
				trace.notice = Math.min(1, trace.notice + seen);
				if (trace.notice >= 1) {
					note(trace, player.position(), 0);
					trace.seen = level.getGameTime();
				} else if (trace.notice >= .40f && trace.notice <= .94f
						&& player.distanceToSqr(me) > 4.5 * 4.5
						&& !glows(player.getMainHandItem()) && !glows(player.getOffhandItem()) && !player.isOnFire()
						&& !player.isSprinting()
						&& obscured(level, player)
						&& (trace.where == null || trace.error <= 0 || level.getGameTime() - trace.when >= 20)) {
					double error = 3.5 + level.random.nextDouble() * 2.5;
					double angle = level.random.nextDouble() * Math.PI * 2;
					Vec3 blur = player.position().add(Math.cos(angle) * error, 0, Math.sin(angle) * error);
					if (trace.where != null && trace.error < error && level.getGameTime() - trace.when < 20 * 30 && blur.distanceTo(trace.where) <= error + trace.error + .5) {
						trace.when = level.getGameTime();      // мелькнуло там же, где он его и ждал: точное знание смутным не затирает
					} else {
						note(trace, blur, error);
					}
				}
			} else {
				trace.notice = Math.max(0, trace.notice - .02f);
				reads(level, trace, player);
			}
			// ползком почти не слышно, но вплотную шорох выдаёт
			if (player.isVisuallyCrawling() && player.getKnownMovement().horizontalDistanceSqr() > .0004 && player.distanceToSqr(me) < 5 * 5) {
				hear(player, 5, Noise.Kind.STEP);
			}
		}
	}

	/** Потерял из виду и не слышит, а на снегу у ног свежая цепочка: идёт по ней. Лёд, тропа и метель её обрывают. */
	private void reads(ServerLevel level, Trace trace, ServerPlayer player) {
		long now = level.getGameTime();
		if (now % 20 != 0 || now - trace.when < 40 || Hiding.of(player) != null) {
			return;
		}
		Vec3 print = ru.slaviki.horror.track.Tracks.of(level).trail(me.position(), player instanceof ServerPlayer hurt && Memory.of(level).bleeds(hurt) ? 11 : 6, player.getUUID(), Math.max(Math.max(trace.heard, trace.seen), now - 20 * 120));
		if (print != null) {
			note(trace, print, 3);
		}
	}

	/** Человек только что спрятался. Видел это сам или потерял его из виду у самой дверцы - знает, где искать */
	private void hides(Trace trace, ServerPlayer player) {
		Hiding.Spot spot = Hiding.of(player);
		if (spot == null) {
			trace.nook = null;
			trace.hid = null;
		} else if (!spot.block().equals(trace.nook)) {
			trace.nook = spot.block();
			long ago = me.level().getGameTime() - trace.seen;
			trace.hid = ago <= GLIMPSE || ago <= GUESS && trace.where != null && trace.where.distanceTo(spot.front()) < 2.5 ? spot : null;
		}
	}

	/** Прямо перед собой видит всё, краем глаза - только движение и только рядом, за спиной - ничего */
	private static final double FOCUS = .80, CORNER = -.10;

	/** 0 - не видит, иначе как быстро замечает */
	private float visibility(ServerLevel level, ServerPlayer player) {
		if (Hiding.of(player) != null) {
			if (ru.slaviki.horror.hide.HideInit.pose(player) == ru.slaviki.horror.hide.HideInit.TABLE && me.distanceTo(player) < 4) {
				var spot = Hiding.of(player);
				Vec3 out = spot.front().subtract(player.position());
				if (out.dot(me.position().subtract(player.position())) > .5 && Sight.clear(level, me.eyes(), spot.front().add(0, .4, 0))) of(player).hid = spot;
			}
			return 0;       // в шкафу и под кроватью не видно, выдаёт только шум
		}
		Vec3 eyes = me.eyes();
		Vec3 to = player.getEyePosition().subtract(eyes);
		double distance = to.length();
		double range = range(level, player) * ru.slaviki.horror.night.Storm.air(level, player.blockPosition().above()).sight(), rate = 1;
		if (distance > 1.5) {
			double ahead = me.gaze().dot(to) / distance;
			if (ahead < CORNER) {
				return 0;
			}
			if (ahead < FOCUS) {
				boolean moves = player.getKnownMovement().horizontalDistanceSqr() > .0004;
				rate = moves ? .45 : .2;
				range *= moves ? .7 : .4;
			}
		}
		if (distance > range) {
			return 0;
		}
		int hits = 0;
		int foliage = Integer.MAX_VALUE;
		for (double part : new double[]{.95, .55, .1}) {
			Vec3 sample = player.position().add(0, player.getBbHeight() * part, 0);
			if (Sight.clear(level, eyes, sample)) {
				hits++;
				foliage = Math.min(foliage, Sight.foliage(level, eyes, sample));
			}
		}
		if (hits == 0) {
			return 0;
		}
		int crossed = Math.min(4, foliage == Integer.MAX_VALUE ? 0 : foliage);
		double foliageScale = Math.pow(.62, crossed);
		range *= foliageScale;
		rate *= foliageScale;
		if (distance > range) {
			return 0;
		}
		return hits / 3f * (float) (rate * (.12 + .5 * (1 - distance / range)));
	}

	/** Неподвижный, ползущий в листве или темноте без света: нельзя сверхъестественно среагировать в упор */
	boolean concealed(ServerLevel level, Player player) {
		if (glows(player.getMainHandItem()) || glows(player.getOffhandItem()) || player.isOnFire()) {
			return false;
		}
		boolean crawling = player.isVisuallyCrawling() || player.getPose() == Pose.SWIMMING;
		boolean moving = player.getKnownMovement().horizontalDistanceSqr() > .0004 || player.getDeltaMovement().horizontalDistanceSqr() > .0004;
		if (!crawling || moving) {
			return false;
		}
		BlockPos head = BlockPos.containing(player.getEyePosition());
		BlockPos feet = player.blockPosition();
		return Sight.isFoliage(level.getBlockState(feet))
				|| Sight.isFoliage(level.getBlockState(head))
				|| level.getMaxLocalRawBrightness(head) < 8;
	}

	/** Частично скрыт листвой, ползанием или темнотой — повод для неточной догадки вместо мгновенного наведения */
	private boolean obscured(ServerLevel level, ServerPlayer player) {
		BlockPos head = BlockPos.containing(player.getEyePosition());
		BlockPos feet = player.blockPosition();
		return player.isVisuallyCrawling()
				|| player.getPose() == Pose.SWIMMING
				|| level.getMaxLocalRawBrightness(head) < 8
				|| Sight.isFoliage(level.getBlockState(feet))
				|| Sight.isFoliage(level.getBlockState(head))
				|| Sight.foliage(level, me.eyes(), player.getEyePosition()) > 0;
	}

	/** Видит как человек: свет выдаёт издалека, в темноте и листве заметен только рядом */
	static double range(ServerLevel level, Player player) {
		BlockPos head = BlockPos.containing(player.getEyePosition());
		if (glows(player.getMainHandItem()) || glows(player.getOffhandItem()) || player.isOnFire()) {
			return RADIUS;
		}
		if (player.isUnderWater()) {
			return 5;      // под водой почти не видно, пока он не склонился над самой водой
		}
		int light = level.getMaxLocalRawBrightness(head);
		double range = light >= 8 ? RADIUS : 9 + light * 2.5;
		boolean crawling = player.isVisuallyCrawling() || player.getPose() == Pose.SWIMMING;
		boolean crouching = player.isShiftKeyDown();
		boolean moving = player.getKnownMovement().horizontalDistanceSqr() > .0004 || player.getDeltaMovement().horizontalDistanceSqr() > .0004;
		BlockPos feet = player.blockPosition();
		var feetState = level.getBlockState(feet);
		var headState = level.getBlockState(head);
		boolean inFoliage = Sight.isFoliage(feetState) || Sight.isFoliage(headState);
		boolean inLeaves = feetState.getBlock() instanceof LeavesBlock || headState.getBlock() instanceof LeavesBlock;
		boolean besideLeaves = false;
		if (!inFoliage && (crawling || crouching)) {
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				if (level.getBlockState(feet.relative(dir)).getBlock() instanceof LeavesBlock
						|| level.getBlockState(head.relative(dir)).getBlock() instanceof LeavesBlock) {
					besideLeaves = true;
					break;
				}
			}
		}
		if (crawling) {
			range *= moving ? .55 : (light < 8 ? .38 : .45);
		} else if (crouching) {
			range *= .7;
		}
		if (inFoliage) {
			range *= moving ? (inLeaves ? .72 : .80) : (inLeaves ? .45 : .55);
		} else if (besideLeaves) {
			range *= moving ? .85 : .68;
		}
		if (!moving && !(crawling && light < 8) && !inFoliage) {
			range *= .8;
		}
		if (crawling && !moving && inFoliage && light < 8) {
			return Math.clamp(range, 3.5, 5.0);
		}
		return range;
	}

	public static boolean glows(ItemStack stack) {
		return ru.slaviki.horror.gear.Flashlight.on(stack) || stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().getLightEmission() > 6;
	}

	/** Внутри шкафа тесно: переступил или толкнули плечом - это не шаги. В блоках за тик */
	private static final double SHUFFLE = .07;

	private void hear(Player player, double loudness, Noise.Kind kind) {
		Vec3 from = player.position();
		double distance = from.distanceTo(me.position());
		loudness *= ru.slaviki.horror.night.Cold.loud(player);      // зубы стучат
		if (tune != null && me.level().getGameTime() - tuneAt < 40 && from.distanceToSqr(Vec3.atCenterOf(tune)) < 10 * 10) {
			loudness *= .45;      // музыка рядом с человеком заглушает его самого
		}
		Hiding.Spot hidden = Hiding.of(player);
		if (hidden != null) {
			if (kind == Noise.Kind.STEP && player.getKnownMovement().horizontalDistanceSqr() < SHUFFLE * SHUFFLE) {
				return;
			}
			if (Hiding.holdingBreath(player) && kind == Noise.Kind.STEP) return;
			loudness *= hidden.muffle();
		}
		// спрятанного глушит само укрытие, стены считаем до места перед ним
		if (!Sight.clear(player.level(), me.eyes(), hidden == null ? player.getEyePosition() : hidden.front().add(0, 1.5, 0))) {
			loudness *= .7;     // стены глушат
		}
		// ветер глушит шаги на улице, а стены дома ветра не пускают
		loudness *= ru.slaviki.horror.night.Storm.air(player.level(), player.blockPosition().above()).hearing();
		if (ru.slaviki.horror.hide.HideInit.gasping(player)) loudness = 6;
		Trace trace = of(player);
		if (distance > loudness || trace.visible && trace.notice >= 1) {
			return;
		}
		double error = distance * .18;
		note(trace, from.add(me.getRandom().nextGaussian() * error * .5, 0, me.getRandom().nextGaussian() * error * .5), error);
		trace.heard = me.level().getGameTime();
		trace.muffled = hidden != null;
		trace.volume = loudness;
		trace.kind = kind;
	}

	/** Музыка или нота, на которую ещё не ходил, и когда она звучала в последний раз */
	private BlockPos tune;
	private long tuneAt = -1000;
	private final java.util.Set<BlockPos> dull = new java.util.HashSet<>();
	private static final double TUNE = 40;

	private boolean plays(BlockPos at) {
		if (at.distToCenterSqr(me.position()) > TUNE * TUNE) {
			return false;
		}
		tune = at.immutable();
		tuneAt = me.level().getGameTime();
		return true;
	}

	/** Что играет прямо сейчас и ещё не проверено. null - тихо */
	BlockPos tune() {
		return tune != null && me.level().getGameTime() - tuneAt < 20 * 6 && !dull.contains(tune) ? tune : null;
	}

	/** Сходил и никого не нашёл: на эту музыку больше не купится */
	void bored(BlockPos at) {
		dull.add(at);
	}

	private static final double THUD = 20;
	private static final int FOOLED = 2;
	/** Сколько раз каждый уже отвлекал его броском */
	private final Map<UUID, Integer> thrown = new HashMap<>();

	/** Снежок, яйцо или стрела упали в стороне: идёт на звук. С третьего раза понимает, что бросали, и смотрит, откуда */
	private boolean lands(ServerPlayer owner, Vec3 at) {
		Trace trace = of(owner);
		if (at.distanceTo(me.position()) > THUD || trace.visible && trace.notice >= 1 || me.level().getGameTime() - trace.heard < 10) {
			return false;
		}
		int times = thrown.merge(owner.getUUID(), 1, Integer::sum);
		if (times > FOOLED) {
			Vec3 back = owner.position().subtract(at);
			note(trace, at.add(back.scale(.6)), 6);
		} else {
			note(trace, at, 1.5);
		}
		trace.heard = me.level().getGameTime();
		trace.muffled = false;
		return true;
	}

	void heard(Vec3 at, Player source, double loudness) {
		heard(at, source, loudness, Noise.Kind.OTHER);
	}

	/** Шум от наших модов: голос, рация, скрип шкафа */
	void heard(Vec3 at, Player source, double loudness, Noise.Kind kind) {
		if (source != null && !source.isSpectator() && source.level() == me.level()) {
			hear(source, loudness, kind);
		}
	}

	/** Узнал не сам: место с ошибкой, и только если своих глаз на этом человеке нет */
	void rumor(Player player, Vec3 at, double error) {
		Trace trace = of(player);
		if (!trace.visible) {
			note(trace, at.add((me.getRandom().nextDouble() - .5) * error * 2, 0, (me.getRandom().nextDouble() - .5) * error * 2), error);
		}
	}

	private void note(Trace trace, Vec3 where, double error) {
		trace.where = where;
		trace.error = error;
		trace.when = me.level().getGameTime();
	}

	@Override
	public PositionSource getListenerSource() {
		return source;
	}

	@Override
	public int getListenerRadius() {
		return RADIUS;
	}

	@Override
	public boolean handleGameEvent(ServerLevel level, Holder<GameEvent> event, GameEvent.Context context, Vec3 pos) {
		if (context.sourceEntity() instanceof net.minecraft.world.entity.projectile.Projectile thrown) {
			return event.is(GameEvent.PROJECTILE_LAND.key()) && thrown.getOwner() instanceof ServerPlayer owner && !owner.isSpectator() && lands(owner, thrown.position());
		}
		if (event.is(GameEvent.JUKEBOX_PLAY.key()) || event.is(GameEvent.NOTE_BLOCK_PLAY.key())) {
			return plays(BlockPos.containing(pos));
		}
		if (!(context.sourceEntity() instanceof Player player) || player.isSpectator()) {
			return false;
		}
		double loudness = loudness(event);
		if (loudness == 0) {
			return false;
		}
		if (event.is(GameEvent.STEP.key())) {
			if (player.getBlockStateOn().is(net.minecraft.tags.BlockTags.DAMPENS_VIBRATIONS) || player.getInBlockState().is(net.minecraft.tags.BlockTags.DAMPENS_VIBRATIONS)) {
				return false;       // по шерсти и ковру ходят неслышно
			}
			loudness *= player.isSprinting() ? 1.5 : 1;
			loudness *= player.getBlockStateOn().is(net.minecraft.tags.BlockTags.SNOW) || player.getInBlockState().is(net.minecraft.tags.BlockTags.SNOW)
					? ru.slaviki.horror.night.Storm.air(level, player.blockPosition().above()).crisp() ? 1.3 * ru.slaviki.horror.night.Weather.crunch() : 1 : 1;
		}
		hear(player, loudness, event.is(GameEvent.STEP.key()) ? Noise.Kind.STEP
				: event.is(GameEvent.BLOCK_OPEN.key()) || event.is(GameEvent.BLOCK_CLOSE.key()) ? Noise.Kind.DOOR : Noise.Kind.OTHER);
		return true;
	}

	/** На сколько блоков слышно. Приседающий игрок шагов не издаёт, это делает сама игра. */
	private static double loudness(Holder<GameEvent> event) {
		if (event.is(GameEvent.EXPLODE.key())) {
			return RADIUS;
		}
		if (event.is(GameEvent.BLOCK_DESTROY.key()) || event.is(GameEvent.BLOCK_PLACE.key()) || event.is(GameEvent.ENTITY_DAMAGE.key())) {
			return 24;
		}
		if (event.is(GameEvent.BLOCK_OPEN.key()) || event.is(GameEvent.BLOCK_CLOSE.key()) || event.is(GameEvent.HIT_GROUND.key())
				|| event.is(GameEvent.SPLASH.key())) {
			return 18;
		}
		if (event.is(GameEvent.STEP.key()) || event.is(GameEvent.CONTAINER_OPEN.key()) || event.is(GameEvent.SWIM.key())) {
			return 13;
		}
		if (event.is(GameEvent.INSTRUMENT_PLAY.key())) {
			return RADIUS;      // рог слышно на весь лес
		}
		return event.is(GameEvent.EAT.key()) || event.is(GameEvent.DRINK.key()) ? 7 : 0;
	}
}
