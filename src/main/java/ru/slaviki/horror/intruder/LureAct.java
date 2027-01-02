package ru.slaviki.horror.intruder;

import java.util.EnumSet;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;

/**
 * Т62: зовёт голосом друга из листвы и кромки леса или стучит киркой из глубины.
 * Подошёл или всмотрелся - либо молча уходит в листву, оставив мелочь или хруст ветки, либо уводит глубже и оборачивается встречей.
 */
public final class LureAct extends Act {
	public static final String ID = "lure";
	private static final String[] FOREST_INTENTS = {"come", "here", "look", "hello"};

	private final Vec3 first;
	private final List<ServerPlayer> voices;
	private final double triggerDist;
	private Vec3 spot;
	private int calls;
	private int deeper;
	private double startDistance;
	private int quiet, calledAt, nextRustle;
	private boolean there, retreatedEarly;

	private LureAct(Stage s, Vec3 at) {
		super(ID, s.level(), s.target());
		first = at;
		spot = at;
		triggerDist = 10 + random.nextDouble() * 4;
		List<ServerPlayer> matched = s.level().players().stream().filter(p -> p != s.target() && p.isAlive() && !p.isSpectator()
				&& Voices.Bank.get().has(p.getUUID(), EnumSet.of(Voices.Mood.CALL, Voices.Mood.COME, Voices.Mood.HELP), s.target().getUUID())).toList();
		voices = matched.isEmpty()
				? s.level().players().stream().filter(p -> p != s.target() && p.isAlive() && !p.isSpectator()).toList()
				: matched;
	}

	static LureAct plan(Stage s) {
		Vec3 home = s.house() == null ? s.target().position() : s.house().bounds.getCenter();
		Vec3 eye = s.target().getEyePosition();
		// подальше от дома, скрыт от взгляда, и прежде всего внутри или сразу за листвой
		Vec3 at = Stage.spot(s.level(), s.target().position(), 22, 32, p -> {
			if (Sight.clear(s.level(), eye, p.add(0, 2.5, 0), 1)) {
				return 0;
			}
			int leaves = foliage(s.level(), BlockPos.containing(p));
			double cover = leaves > 0 ? 1.5 + Math.min(leaves, 8) * .35 : .6;
			return cover + p.distanceTo(home) * .02;
		});
		return at == null ? null : new LureAct(s, at);
	}

	private static int foliage(ServerLevel level, BlockPos feet) {
		int count = 0;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				for (int dy = 0; dy <= 3; dy++) {
					BlockPos pos = feet.offset(dx, dy, dz);
					if (ru.slaviki.horror.park.Atlas.live(level, pos) && isLeaf(level.getBlockState(pos))) {
						count++;
					}
				}
			}
		}
		return count;
	}

	private static boolean isLeaf(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.getBlock() instanceof LeavesBlock;
	}

	private boolean nearCave(BlockPos pos) {
		if (!level.canSeeSky(pos) || Stage.under(level, pos) || pos.getY() < level.getSeaLevel() - 4) {
			return true;
		}
		for (int dx = -3; dx <= 3; dx += 3) {
			for (int dz = -3; dz <= 3; dz += 3) {
				BlockPos probe = pos.offset(dx, -1, dz);
				if (ru.slaviki.horror.park.Atlas.live(level, probe) && !level.canSeeSky(probe) && level.getBlockState(probe).isAir()) {
					return true;
				}
			}
		}
		return false;
	}

	private Vec3 deeperSpot(Vec3 fromTarget) {
		Vec3 away = me.position().subtract(fromTarget).multiply(1, 0, 1);
		if (away.lengthSqr() < .01) {
			away = new Vec3(1, 0, 0);
		}
		Vec3 dir = away.normalize();
		Vec3 guess = me.position().add(dir.scale(14));
		Vec3 eye = target.getEyePosition();
		Vec3 foliagePick = Stage.spot(level, guess, 2, 10, p -> {
			if (p.distanceTo(fromTarget) < me.position().distanceTo(fromTarget) + 5 || Sight.clear(level, eye, p.add(0, 2.2, 0), 1)) {
				return 0;
			}
			int leaves = foliage(level, BlockPos.containing(p));
			return 1 + Math.min(leaves, 8) * .4 + random.nextDouble() * .5;
		});
		return foliagePick != null ? foliagePick : ground(guess);
	}

	@Override
	public Vec3 stage() {
		return first;
	}

	@Override
	protected double rough() {
		return 6;
	}

	@Override
	protected void run() {
		Vec3 where = me.senses().of(target).where;
		if (where == null) {
			leave(Intruder.CREEP);
			return;
		}
		if (!there) {
			if (at > 20 * 40) {
				// до места не добраться: раньше бродил вокруг него до утра, и у всех остальных была пустая ночь
				ends("не дошёл");
				leave(Intruder.CREEP);
			} else if (sneak(spot, Intruder.WALK, 1.6)) {
				there = true;
				startDistance = me.position().distanceTo(where);
				quiet = 30 + random.nextInt(40);
				nextRustle = 40 + random.nextInt(50);
				next();
			}
			return;
		}
		me.look(where.add(0, 1.4, 0), 8);
		double distance = me.position().distanceTo(where);
		if (calledAt > 0 && at - calledAt > 10 && at - calledAt < 70 && target.getViewVector(1).dot(me.position().subtract(target.position()).normalize()) > .8) {
			calledAt = 0;
			scared(.1f);      // обернулся на звук: значит, слышит
		}
		if (at >= nextRustle && foliage(level, me.blockPosition()) > 0) {
			level.playSound(null, me.getX(), me.getY() + 1.4, me.getZ(), SoundEvents.AZALEA_LEAVES_HIT, SoundSource.BLOCKS,
					.35f, .85f + random.nextFloat() * .2f);
			nextRustle = at + 45 + random.nextInt(55);
		}
		boolean close = distance <= triggerDist;
		boolean stared = watcher(14) != null && distance < 20;
		if (close || stared) {
			branch(where);
			return;
		}
		if (at >= quiet) {
			call();
			calledAt = at;
			quiet = at + 90 + random.nextInt(120);
			calls++;
		}
		if (distance < startDistance - 8 && !retreatedEarly) {
			// начал подходить издалека: один раз уходит глубже, не дожидаясь вплотную
			retreatedEarly = true;
			scared(.15f);
			Memory.Person person = Memory.of(level).person(target);
			person.curiosity += (1 - person.curiosity) * .3f;
			Vec3 next = deeperSpot(where);
			if (next != null) {
				deeper++;
				call();
				spot = next;
				there = false;
				next();
				return;
			}
		}
		if (calls > 4 || at > 20 * 50) {
			Memory.of(level).person(target).curiosity *= .8f;
			leave(Intruder.CREEP);
		}
	}

	/** 40% - замолкает и растворяется в листве; 60% - уводит глубже и переходит к встрече */
	private void branch(Vec3 where) {
		if (random.nextFloat() < .4f) {
			scared(.25f);
			if (random.nextBoolean()) {
				Bait.dropBait(level, me.position().add(0, .5, 0), Bait.fallbackBait(random), target.position());
			} else {
				level.playSound(null, me.getX(), me.getY() + 1.1, me.getZ(), SoundEvents.AZALEA_LEAVES_HIT, SoundSource.BLOCKS,
						.55f, .7f + random.nextFloat() * .1f);
				sound(SoundEvents.WOOD_BREAK, me.position(), .3f, 1.55f);
			}
			ends("ушёл в листву");
			leave(Intruder.CREEP);
			return;
		}
		scared(.18f);
		Memory.Person person = Memory.of(level).person(target);
		person.curiosity += (1 - person.curiosity) * .3f;
		if (deeper++ < 2) {
			Vec3 next = deeperSpot(where);
			if (next != null) {
				call();
				spot = next;
				there = false;
				next();
				return;
			}
		}
		follow(escalation());
	}

	/** Без охоты до фазы 3 и в мирные ночи */
	private String escalation() {
		Memory memory = Memory.of(level);
		int phase = memory.phase(level);
		Evening evening = memory.evening(level);
		if (phase > 2 && !memory.peaceful(level) && (evening == Evening.HUNT || random.nextInt(3) == 0)) {
			return HuntAct.ID;
		}
		if (phase >= 1 && (evening == Evening.FRIENDS || random.nextFloat() < .45f)) {
			House home = Director.current() == null ? null : Director.current().home(target);
			if (DoubleAct.friend(Stage.of(level, target, home, false)) != null) {
				return DoubleAct.ID;
			}
		}
		return PeekAct.ID;
	}

	private void call() {
		if (!voices.isEmpty() && random.nextInt(4) != 0) {
			ServerPlayer friend = voices.get(random.nextInt(voices.size()));
			if (!friend.isRemoved() && (friend.level() != level || friend.distanceToSqr(target) > 24 * 24)) {
				String intent = nearCave(me.blockPosition()) && random.nextInt(3) != 0
						? "mine"
						: calls == 0 ? (random.nextBoolean() ? "hello" : "here") : FOREST_INTENTS[random.nextInt(FOREST_INTENTS.length)];
				if (Voices.Bank.get().playIntent(level, friend.getUUID(), target, me.eyes(), 1, false, intent) > 0) {
					return;
				}
				EnumSet<Voices.Mood> mood = calls == 0 ? EnumSet.of(Voices.Mood.CALL) : EnumSet.of(Voices.Mood.COME, Voices.Mood.HELP, Voices.Mood.CALL);
				if (Voices.Bank.get().play(level, friend.getUUID(), mood, me.eyes(), target, 1) > 0) {
					return;
				}
			}
		}
		// кто-то копает камень: три-шесть ударов и обвал блока. Стоит он в двух-трёх десятках блоков, и доходить туда звук обязан
		int hits = 3 + random.nextInt(4);
		for (int i = 0; i < hits; i++) {
			later(i * 5, () -> sound(SoundEvents.STONE_HIT, me.position(), 2.6f, .5f));
		}
		later(hits * 5 + 2, () -> sound(SoundEvents.STONE_BREAK, me.position(), 3, .8f));
	}
}
