package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Свои дела. Он живёт в этом лесу и без вас: далеко от людей копает, слушает деревья, смотрит на ваши окна, заходит в пустой дом.
 * За человеком не идёт и к нему не приближается. Увидели в трубу или с вышки - замер, медленно повернул голову и ушёл.
 * Не увидели - на том месте или у вас дома потом найдётся то, что он там делал.
 */
public final class ChoreAct extends Act {
	public static final String ID = "chore";
	/** Дальше этого участки мира уже спят, ближе - это уже визит */
	static final double MIN = 44, MAX = 84;
	/** Подошли ближе - уходит, не дожидаясь */
	private static final double SHY = 26;
	private static final int DIGS = 20 * 22, LISTENS = 20 * 16, WATCHES = 20 * 20;

	enum Kind { DIG, LISTEN, WATCH, VISIT }

	private enum Step { WORK, CAUGHT }

	record Stop(Kind kind, Vec3 stand, Vec3 look) {
	}

	private final List<Stop> stops;
	private final House home;
	private Step step = Step.WORK;
	private int stop, seen, signs;
	private boolean there;
	private ServerPlayer seer;

	private ChoreAct(Stage s, List<Stop> stops, House home) {
		super(ID, s.level(), s.target());
		this.stops = stops;
		this.home = home;
	}

	static double weight(Stage s) {
		return s.light() < .8 ? .9 : 0;
	}

	static ChoreAct plan(Stage s) {
		List<Stop> stops = new ArrayList<>();
		House home = s.house();
		// хозяев нет - зайдёт в гости и кое-что там поправит
		if (home != null && s.phase() > 0 && !home.openings.isEmpty() && !StairsAct.tower(s) && Sight.nearest(s.level(), home.bounds.getCenter()) > 36) {
			House.Opening way = home.openings.get(s.random().nextInt(home.openings.size()));
			Vec3 stand = way.stand(1.4);
			if (s.level().isPositionEntityTicking(BlockPos.containing(stand)) && Sight.standable(s.level(), BlockPos.containing(stand))) {
				stops.add(new Stop(Kind.VISIT, stand, way.center()));
			}
		}
		Vec3 level0 = s.target().position();
		if (Stage.under(s.level(), s.target().blockPosition())) {
			level0 = Vec3.atBottomCenterOf(s.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.target().blockPosition()));      // пока вы внизу, он хозяйничает наверху
		}
		Vec3 around = level0;
		for (int i = 0; i < 2 || stops.isEmpty() && i < 4; i++) {
			Vec3 from = stops.isEmpty() ? around : stops.getLast().stand();
			boolean near = !stops.isEmpty();
			Vec3 at = Stage.spot(s.level(), near ? from : around, near ? 9 : MIN, near ? 20 : MAX, p -> {
				if (Sight.nearest(s.level(), p) < MIN - 8) {
					return 0;
				}
				// лучше там, где его можно заметить с вышки или из окна: тогда это увидят, а не только найдут
				return 1 + s.random().nextDouble() + (Sight.clear(s.level(), s.target().getEyePosition(), p.add(0, 1.8, 0), 1) ? 1.2 : 0);
			});
			if (at == null) {
				continue;
			}
			BlockPos trunk = trunk(s, at);
			boolean soil = s.level().getBlockState(BlockPos.containing(at).below()).is(net.minecraft.tags.BlockTags.DIRT);
			if (trunk != null && s.random().nextInt(3) > 0) {
				Vec3 side = Vec3.atBottomCenterOf(trunk).subtract(at).multiply(1, 0, 1).normalize();
				stops.add(new Stop(Kind.LISTEN, Vec3.atBottomCenterOf(trunk).subtract(side.scale(1.15)), Vec3.atCenterOf(trunk).add(0, 1.4, 0)));
			} else if (soil && s.random().nextInt(3) > 0) {
				stops.add(new Stop(Kind.DIG, at, at.add(Vec3.directionFromRotation(0, s.random().nextFloat() * 360).scale(1.1)).add(0, -.4, 0)));
			} else {
				stops.add(new Stop(Kind.WATCH, at, home != null ? home.bounds.getCenter() : around.add(0, 1.5, 0)));
			}
		}
		return stops.isEmpty() ? null : new ChoreAct(s, stops, home);
	}

	private static BlockPos trunk(Stage s, Vec3 at) {
		return BlockPos.findClosestMatch(BlockPos.containing(at), 4, 1, pos -> s.level().getBlockState(pos).is(net.minecraft.tags.BlockTags.LOGS)
				&& s.level().getBlockState(pos.above(2)).is(net.minecraft.tags.BlockTags.LOGS)).map(BlockPos::immutable).orElse(null);
	}

	@Override
	public Vec3 stage() {
		return stops.getFirst().stand();
	}

	@Override
	protected boolean upstairs() {
		return true;
	}

	@Override
	protected boolean posing() {
		return true;
	}

	/** Где человек сейчас, он не знает и не ищет */
	@Override
	protected double rough() {
		return 30;
	}

	List<Stop> stops() {
		return stops;
	}

	@Override
	protected void run() {
		if (step == Step.CAUGHT) {
			caught();
			return;
		}
		if (Sight.nearest(level, me.position()) < SHY) {
			// за спиной слышно людей: бросил и ушёл в чащу
			ends("помешали");
			leaves(stops.get(stop));
			leave(Intruder.WALK);
			return;
		}
		// издалека его разглядывают только в трубу или нарочно
		ServerPlayer eye = at % 4 == 0 ? watched() : seer;
		seer = eye;
		seen = eye != null ? seen + 1 : Math.max(0, seen - 1);
		if (there && seen > 30) {
			step = Step.CAUGHT;
			next();
			return;
		}
		Stop now = stops.get(stop);
		if (!there) {
			if (sneak(now.stand(), Intruder.WALK, 1, true)) {
				there = true;
				next();
			} else if (at > 20 * 50) {
				on();
			}
			return;
		}
		hold(now.stand());
		me.turnTo(now.look(), 7);
		switch (now.kind()) {
			case DIG -> digs(now);
			case LISTEN -> listens(now);
			case WATCH -> watches(now);
			case VISIT -> visits(now);
		}
	}

	private ServerPlayer watched() {
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.isAlive() && player.distanceTo(me) < 160 && Sight.looks(player, me.position().add(0, 1.6, 0), player.isScoping() ? 5 : 7)) {
				return player;
			}
		}
		return null;
	}

	private void digs(Stop now) {
		me.bend(.8f);
		me.gesture(Gesture.WORK, .1f);
		me.look(now.look(), 8);
		BlockPos soil = BlockPos.containing(now.look()).below();
		if (at % 22 == 8) {
			BlockState ground = level.getBlockState(soil).isAir() ? Blocks.COARSE_DIRT.defaultBlockState() : level.getBlockState(soil);
			sound(ground.getSoundType().getBreakSound(), now.look(), 1.5f, .6f);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), now.look().x, now.look().y + .5, now.look().z, 12, .3, .15, .3, .05);
		}
		if (at > DIGS) {
			on();
		}
	}

	/** Ухо к стволу. Стучит ногтем и ждёт ответа */
	private void listens(Stop now) {
		me.bend(.3f);
		me.face(0, .45f);
		me.raiseHand((float) (now.look().y - me.getY()));
		me.look(now.look(), 5);
		if (at % 70 == 30) {
			me.tap();
			sound(IntruderSounds.KNOCK_WOOD, now.look(), 1.6f, .7f);
		}
		if (at > LISTENS) {
			on();
		}
	}

	private void watches(Stop now) {
		me.look(now.look(), 3);
		me.face(0, at % 160 < 80 ? 0 : .25f);
		if (at > WATCHES) {
			on();
		}
	}

	/** Дома никого: одно поправил, другое оставил */
	private void visits(Stop now) {
		me.look(now.look(), 7);
		me.raiseHand(at < 40 ? 1.3f : 0);
		if (at % 60 == 45 && signs < 3) {
			Stage s = Stage.of(level, target, home, false);
			List<Omens.Kind> kinds = new ArrayList<>(List.of(Omens.Kind.CANDLE, Omens.Kind.FRAME, Omens.Kind.PRINTS, Omens.Kind.GIFT, Omens.Kind.CLAWS, Omens.Kind.RING));
			java.util.Collections.shuffle(kinds, new java.util.Random(random.nextLong()));
			if (kinds.stream().anyMatch(kind -> Omens.one(kind, s, 1))) {
				signs++;
			}
		}
		if (at > 20 * 12) {
			ends("побывал в пустом доме, знаков " + signs);
			on();
		}
	}

	private void on() {
		leaves(stops.get(stop));
		me.gesture(Gesture.NONE);
		me.raiseHand(0);
		me.face(0, 0);
		me.bend(0);
		there = false;
		seen = 0;
		if (++stop >= stops.size()) {
			stop = stops.size() - 1;
			ends("закончил свои дела");
			leave(Intruder.WALK);
			return;
		}
		next();
	}

	private boolean left;

	/** Что остаётся после него. Одно на выход, и только там, куда никто не смотрит */
	private void leaves(Stop now) {
		if (left || !there || at < 20 * 5) {
			return;
		}
		BlockPos spot = BlockPos.containing(now.look());
		switch (now.kind()) {
			case DIG -> {
				BlockPos top = spot.getY() < me.getY() ? spot.above() : spot;
				if (!Sight.anyoneSees(level, Vec3.atCenterOf(top)) && level.getBlockState(top).canBeReplaced() && level.getBlockState(top).getFluidState().isEmpty()
						&& level.getBlockState(top.below()).isFaceSturdy(level, top.below(), net.minecraft.core.Direction.UP)) {
					level.setBlock(top, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
					left = true;
				}
			}
			case LISTEN -> left = Claws.tree(level, now.stand(), 0, 4);
			default -> {
			}
		}
	}

	/** Поймали взглядом: рука замерла, голова медленно повернулась через всю поляну прямо в трубу */
	private void caught() {
		me.getNavigation().stop();
		if (at < 14) {
			return;
		}
		ServerPlayer who = seer != null && seer.isAlive() && !seer.isRemoved() ? seer : target;
		if (at == 14) {
			me.gesture(Gesture.NONE);
			me.raiseHand(0);
			scared(.3f);
		}
		me.bend(Math.max(0, .8f - (at - 14) * .02f));
		me.look(who.getEyePosition(), 3);
		me.face(0, at > 50 ? .3f : 0);
		if (at == 46) {
			sting(who);
		}
		if (at > 80) {
			ends("заметили издалека");
			scared(.15f);
			leave(Intruder.WALK);
		}
	}

	boolean froze() {
		return step == Step.CAUGHT;
	}
}
