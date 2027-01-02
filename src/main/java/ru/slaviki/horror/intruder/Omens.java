package ru.slaviki.horror.intruder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.home.SlowDoors;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.track.Tracks;
import ru.slaviki.horror.voice.Radios;

/**
 * Он был здесь: знаки без него самого, между сценами. Скрип, след, приоткрытый люк, сдвинутая вещь.
 * Всё происходит на сервере и там, куда никто не смотрит, поэтому видно и слышно всем одинаково. Ничего не ломает и не пропадает.
 */
final class Omens {
	enum Kind { DOOR, SHUTTER, HATCH, FRAME, CREAK, PORCH, TAP, PRINTS, TWIG, SNOW, CLAWS, GIFT, CALL, RING, STRIDE, CANDLE }

	/** Столько последних знаков не повторяются */
	private static final int REMEMBERS = 4;
	private final ArrayDeque<Kind> last = new ArrayDeque<>();

	/** Подаёт знак этому человеку. near 0..1 - насколько близко. null - здесь и сейчас нечему */
	Kind give(Stage s, double near) {
		List<Kind> kinds = new ArrayList<>(List.of(Kind.values()));
		Collections.shuffle(kinds, new java.util.Random(s.random().nextLong()));
		for (Kind kind : kinds) {
			if (!last.contains(kind) && one(kind, s, near)) {
				last.addLast(kind);
				if (last.size() > REMEMBERS) {
					last.removeFirst();
				}
				return kind;
			}
		}
		return null;
	}

	static boolean one(Kind kind, Stage s, double near) {
		boolean inside = s.inside();
		return switch (kind) {
			case DOOR -> inside && near > .5 && door(s);
			case SHUTTER -> inside && shutter(s);
			case HATCH -> inside && hatch(s);
			case FRAME -> s.house() != null && frame(s);
			case CREAK -> inside && creak(s);
			case PORCH -> inside && porch(s);
			case TAP -> inside && near > .3 && tap(s);
			case PRINTS -> s.house() != null && prints(s);
			case RING -> s.house() != null && ring(s);
			case STRIDE -> Tracks.of(s.level()).turns(s.level(), s.target(), at -> unseen(s.level(), BlockPos.containing(at))) > 0;
			case CANDLE -> s.phase() > 0 && s.house() != null && candle(s);
			case TWIG -> s.outside() && twig(s, near);
			case SNOW -> s.outside() && snow(s);
			// на своём доме - только уже знакомым с ним
			case CLAWS -> s.outside() ? Claws.tree(s.level(), s.target().position(), 8, 22) : s.phase() > 0 && s.house() != null && Claws.house(s.level(), s.house());
			case CALL -> call(s);
			case GIFT -> s.phase() > 0 && s.house() != null && Claws.gift(s.level(), s.house());
		};
	}

	private static boolean unseen(ServerLevel level, BlockPos pos) {
		Vec3 at = Vec3.atCenterOf(pos);
		return level.isPositionEntityTicking(pos) && Sight.nearest(level, at) > 2.5
				&& level.players().stream().noneMatch(p -> !p.isSpectator() && p.distanceToSqr(at) < 40 * 40 && Sight.looks(p, at, 50));
	}

	/** Закрытая дверь отходит сама. Железную он так не откроет */
	private static boolean door(Stage s) {
		return s.house().openings.stream().filter(o -> o.kind() == House.Kind.DOOR && unseen(s.level(), o.pos()) && s.level().getBlockState(o.pos()).getBlock() instanceof DoorBlock)
				.anyMatch(o -> SlowDoors.open(s.level(), o.pos(), null, 44));
	}

	private static boolean shutter(Stage s) {
		for (House.Opening one : s.house().openings) {
			if (one.kind() == House.Kind.WINDOW && unseen(s.level(), one.pos()) && ShutterBlock.slam(s.level(), one.pos().relative(one.out()))) {
				return true;
			}
		}
		return false;
	}

	/** Закрытый люк приподнят на ладонь и так и остаётся */
	private static boolean hatch(Stage s) {
		AABB box = s.house().bounds;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX - 4, box.minY - 1, box.minZ - 4), BlockPos.containing(box.maxX + 4, box.minY, box.maxZ + 4))) {
			BlockState state = s.level().getBlockState(pos);
			if (state.getBlock() instanceof HatchBlock && !state.getValue(TrapDoorBlock.OPEN) && !state.getValue(HatchBlock.AJAR) && unseen(s.level(), pos)) {
				HatchBlock.setAjar(s.level(), pos.immutable(), true);
				return true;
			}
		}
		return false;
	}

	/** Картинка или карта в рамке перевёрнута */
	private static boolean frame(Stage s) {
		for (ItemFrame frame : s.level().getEntitiesOfClass(ItemFrame.class, s.house().bounds.inflate(1), f -> !f.getItem().isEmpty())) {
			if (unseen(s.level(), frame.blockPosition())) {
				frame.setRotation(frame.getRotation() + (frame.hasFramedMap() ? 2 : 4));
				return true;
			}
		}
		return false;
	}

	/** Вышка принимает чей-то вес, на земле скрипит крыльцо */
	private static boolean creak(Stage s) {
		boolean tower = StairsAct.tower(s);
		Vec3 at = s.house().bounds.getCenter().add(s.random().nextInt(9) - 4, tower ? -9 : -1, s.random().nextInt(9) - 4);
		play(s.level(), at, tower ? StoryInit.MAST : HomeInit.CREAK, tower ? 1.3f : .8f, .8f + s.random().nextFloat() * .15f);
		return true;
	}

	/** Четыре тяжёлых шага к двери или по мостику, и дальше ничего */
	private static boolean porch(Stage s) {
		House.Opening to = s.house().openings.stream().filter(o -> unseen(s.level(), BlockPos.containing(o.stand(1.2)))).findAny().orElse(null);
		if (to == null) {
			return false;
		}
		Vec3 along = Vec3.atLowerCornerOf(to.out().getClockWise().getNormal());
		for (int i = 0; i < 4; i++) {
			Vec3 at = to.stand(1.2).add(along.scale((3 - i) * 1.1));
			Later.in(s.level(), 1 + i * 13, () -> play(s.level(), at, IntruderSounds.STEP_FLOOR, .9f, .92f));
		}
		return true;
	}

	/** Один стук ногтем в стекло, за которым никого */
	private static boolean tap(Stage s) {
		Intruder body = Director.of(s.level().getServer()).body();
		if (body != null) {
			return false;     // у живого Intruder свой стук с проверкой видимости и досягаемости
		}
		House.Opening one = s.house().openings.stream().filter(o -> o.kind() == House.Kind.WINDOW && unseen(s.level(), o.pos())).findAny().orElse(null);
		if (one == null) {
			return false;
		}
		play(s.level(), one.center(), IntruderSounds.KNOCK_GLASS, .55f, 1.15f);
		return true;
	}

	/** Следы от леса под самое окно, а обратных нет */
	private static boolean prints(Stage s) {
		if (StairsAct.tower(s) || !Tracks.readable(s.level(), BlockPos.containing(s.house().bounds.getCenter()))) {
			return false;
		}
		for (House.Opening one : s.house().openings) {
			Vec3 end = one.stand(1.1), way = Vec3.atLowerCornerOf(one.out().getNormal());
			List<Vec3> path = new ArrayList<>();
			for (int i = 9; i >= 0; i--) {
				Vec3 at = end.add(way.scale(i * Tracks.HIS));
				BlockPos top = s.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
				if (Math.abs(top.getY() - end.y) > 3 || !unseen(s.level(), top)) {
					path.clear();
					break;
				}
				path.add(new Vec3(at.x, top.getY(), at.z));
			}
			if (path.size() > 6 && Tracks.of(s.level()).lay(s.level(), path) > 5) {
				return true;
			}
		}
		return false;
	}

	/** Босая цепочка вокруг всей вышки. Обошёл, подошёл к нижней ступени, и дальше следов нет */
	private static boolean ring(Stage s) {
		if (!StairsAct.tower(s)) {
			return false;
		}
		StairsAct stairs = StairsAct.plan(s);
		if (stairs == null || !Tracks.readable(s.level(), stairs.steps().getFirst())) {
			return false;
		}
		Vec3 middle = s.house().bounds.getCenter(), foot = stairs.stage();
		double radius = Math.max(7, foot.subtract(middle).multiply(1, 0, 1).length()), start = Math.atan2(foot.z - middle.z, foot.x - middle.x);
		int steps = (int) (Math.PI * 2 * radius / Tracks.HIS);
		List<Vec3> path = new ArrayList<>();
		for (int i = 1; i <= steps; i++) {
			double angle = start + Math.PI * 2 * i / steps;
			BlockPos top = s.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(middle.x + Math.cos(angle) * radius, 0, middle.z + Math.sin(angle) * radius));
			if (Math.abs(top.getY() - foot.y) > 3) {
				continue;       // ствол или опора: обошёл
			}
			if (!unseen(s.level(), top)) {
				return false;
			}
			path.add(new Vec3(middle.x + Math.cos(angle) * radius, top.getY(), middle.z + Math.sin(angle) * radius));
		}
		path.add(foot);
		return path.size() > 9 && Tracks.of(s.level()).lay(s.level(), path) > 7;
	}

	/** На полу горит свеча, которую никто не ставил. Одна на дом: вторую не зажжёт, пока стоит эта */
	private static boolean candle(Stage s) {
		List<BlockPos> floor = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(s.house().bounds.getMinPosition()), BlockPos.containing(s.house().bounds.getMaxPosition()))) {
			BlockState state = s.level().getBlockState(pos);
			if (state.getBlock() instanceof net.minecraft.world.level.block.CandleBlock) {
				return false;
			}
			if (state.isAir() && s.house().contains(pos) && s.level().getBlockState(pos.above()).isAir()
					&& s.level().getBlockState(pos.below()).isFaceSturdy(s.level(), pos.below(), net.minecraft.core.Direction.UP)) {
				floor.add(pos.immutable());
			}
		}
		Collections.shuffle(floor, new java.util.Random(s.random().nextLong()));
		for (BlockPos pos : floor.subList(0, Math.min(12, floor.size()))) {
			if (unseen(s.level(), pos)) {
				s.level().setBlock(pos, Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.LIT, true), 3);
				return true;
			}
		}
		return false;
	}

	/** Друг вызывает по станции, по ручной рации (на улице / до вышки) или редким шёпотом из-за листвы в сумерках/ночью */
	private static boolean call(Stage s) {
		if (s.inside() && s.night() && s.phase() > 0 && callStation(s)) {
			return true;
		}
		boolean canHandheld = s.phase() >= 1 && Radios.listens(s.target()) && (s.outside() || !StairsAct.tower(s));
		boolean canFoliage = s.outside() && s.light() < .45f && s.phase() >= 0;
		if (canHandheld && canFoliage) {
			return s.random().nextBoolean() ? callHandheld(s) || callFoliage(s) : callFoliage(s) || callHandheld(s);
		}
		if (canHandheld) {
			return callHandheld(s);
		}
		return canFoliage && callFoliage(s);
	}

	/** Друг вызывает по станции: голос его, а на терминале все вышки пустые. Ответ - посмотреть на экран или окликнуть друга */
	private static boolean callStation(Stage s) {
		BlockPos station = Towers.of(s.level()).all().stream().flatMap(t -> t.radios.stream()).filter(p -> p.distSqr(s.target().blockPosition()) < 9 * 9 && ru.slaviki.horror.park.Atlas.live(s.level(), p) && RadioBlock.hears(s.level().getBlockState(p)))
				.findFirst().orElse(null);
		if (station == null) {
			return false;
		}
		var calls = java.util.EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME);
		for (ServerPlayer friend : s.level().players()) {
			boolean tower = Towers.of(s.level()).all().stream().anyMatch(t -> Towers.inside(s.level(), t).contains(friend.getScoreboardName()));
			if (friend == s.target() || friend.isSpectator() || tower || !Voices.Bank.get().has(friend.getUUID(), calls, s.target().getUUID())) {
				continue;       // друг и правда на вышке - улики не будет, а без улики это просто обман
			}
			Vec3 at = Vec3.atCenterOf(station);
			int length = Voices.Bank.get().playRadio(s.level(), friend.getUUID(), calls, at, s.target(), .4f);
			if (length > 0) {
				s.level().playSound(null, at.x, at.y, at.z, StoryInit.RADIO_KEY, SoundSource.BLOCKS, .6f, 1);
				Later.in(s.level(), length + 4, () -> s.level().playSound(null, at.x, at.y, at.z, StoryInit.RADIO_TAIL, SoundSource.BLOCKS, .6f, 1));
				return true;
			}
		}
		return false;
	}

	/** Зов друга по ручной рации, с намерением по обстановке (вышка / шахта / рядом) */
	private static boolean callHandheld(Stage s) {
		String intent;
		if (s.underground() || (s.depth() > 3 && !StairsAct.tower(s))) {
			intent = "mine";
		} else if (s.night() && Towers.of(s.level()).near(s.target().blockPosition(), 48) == null) {
			intent = "tower";
		} else {
			intent = s.random().nextBoolean() ? "here" : "come";
		}
		for (ServerPlayer friend : s.level().players()) {
			if (friend == s.target() || friend.isSpectator()) {
				continue;
			}
			if ("tower".equals(intent) && Towers.of(s.level()).all().stream().anyMatch(t -> Towers.inside(s.level(), t).contains(friend.getScoreboardName()))) {
				continue;
			}
			if (Voices.Bank.get().playIntent(s.level(), friend.getUUID(), s.target(), s.target().getEyePosition(), .45f, true, intent) > 0) {
				return true;
			}
		}
		return false;
	}

	/** Редкий далёкий оклик/шёпот из-за листвы деревьев позади игрока в сумерках и ночью */
	private static boolean callFoliage(Stage s) {
		if (s.random().nextInt(3) != 0) {
			return false;
		}
		Vec3 back = s.target().getLookAngle().multiply(-1, 0, -1);
		back = back.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : back.normalize();
		Vec3 at = null;
		for (int i = 0; i < 24; i++) {
			float angle = (s.random().nextFloat() - .5f) * 1.4f;
			double dist = 12 + s.random().nextInt(15);
			Vec3 dir = back.yRot(angle);
			BlockPos column = BlockPos.containing(s.target().position().add(dir.scale(dist)));
			if (!s.level().isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos top = s.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below();
			if (!(s.level().getBlockState(top).getBlock() instanceof LeavesBlock) && !(s.level().getBlockState(top.below()).getBlock() instanceof LeavesBlock)) {
				continue;
			}
			Vec3 candidate = new Vec3(top.getX() + .5, Math.min(top.getY(), s.target().getY() + 3), top.getZ() + .5);
			if (candidate.distanceToSqr(s.target().getEyePosition()) < 10 * 10 || Sight.looks(s.target(), candidate, 55)) {
				continue;
			}
			at = candidate;
			break;
		}
		if (at == null) {
			return false;
		}
		String[] intents = {"here", "come", "hello"};
		String intent = intents[s.random().nextInt(intents.length)];
		for (ServerPlayer friend : s.level().players()) {
			if (friend == s.target() || friend.isSpectator()) {
				continue;
			}
			if (Voices.Bank.get().playIntent(s.level(), friend.getUUID(), s.target(), at, .38f, false, intent) > 0) {
				return true;
			}
		}
		return false;
	}

	/** Хрустнуло за спиной */
	private static boolean twig(Stage s, double near) {
		Vec3 back = s.target().getLookAngle().multiply(-1, 0, -1).normalize();
		Vec3 at = s.target().position().add(back.scale(18 - 8 * near)).add(s.random().nextInt(5) - 2, 0, s.random().nextInt(5) - 2);
		play(s.level(), at, SoundEvents.WOOD_BREAK, .7f, 1.25f);
		Later.in(s.level(), 16, () -> play(s.level(), at, SoundEvents.SNOW_STEP, .8f, .7f));
		return true;
	}

	/** С ветки над тропой съезжает снег: видно, но не объяснить */
	private static boolean snow(Stage s) {
		Vec3 look = s.target().getLookAngle().multiply(1, 0, 1).normalize();
		for (int i = 0; i < 24; i++) {
			BlockPos column = BlockPos.containing(s.target().position().add(look.scale(9 + s.random().nextInt(9))).add(s.random().nextInt(11) - 5, 0, s.random().nextInt(11) - 5));
			BlockPos top = s.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column).below();
			if (!(s.level().getBlockState(top).getBlock() instanceof LeavesBlock) && !(s.level().getBlockState(top.below()).getBlock() instanceof LeavesBlock) || top.getY() - s.target().getY() < 3 || top.getY() - s.target().getY() > 14) {
				continue;
			}
			for (int k = 0; k < 6; k++) {
				double drop = k * .7;
				Later.in(s.level(), 1 + k * 2, () -> s.level().sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()),
						top.getX() + .5, top.getY() - drop, top.getZ() + .5, 22, .5, .25, .5, .02));
			}
			play(s.level(), Vec3.atCenterOf(top), SoundEvents.SNOW_BREAK, 1.2f, .6f);
			return true;
		}
		return false;
	}

	private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
	}

	/** Шаги знака, растянутого на секунду-другую. Живёт на сервере, при остановке забывается */
	static final class Later {
		private record Task(long when, Runnable run) {
		}

		private static final List<Task> TASKS = new ArrayList<>();

		private Later() {
		}

		static void in(ServerLevel level, int ticks, Runnable run) {
			TASKS.add(new Task(level.getGameTime() + ticks, run));
		}

		static void tick(ServerLevel level) {
			if (TASKS.isEmpty()) {
				return;
			}
			List<Task> due = TASKS.stream().filter(t -> t.when <= level.getGameTime()).toList();
			TASKS.removeAll(due);
			due.forEach(t -> t.run.run());
		}

		static void clear() {
			TASKS.clear();
		}
	}
}
