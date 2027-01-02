package ru.slaviki.horror.intruder;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.hide.*;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.*;
import ru.slaviki.horror.rail.Rail;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.voice.Radios;

/** Короткие встречи на месте. До первого звука тело не видно, реквизит убирается вместе с ним. */
final class LocalAct extends Act {
	enum Scene {
		TRAIN, FLATS, CLASS, CHIMNEY, GARAGE, AISLE, HANDLES, WHITEOUT, SQUELCH;

		String id() { return name().toLowerCase(Locale.ROOT); }
		Trick trick() { return new Trick(id(), 1, this::weight, this::plan); }

		double weight(Stage s) {
			ServerPlayer p = s.target();
			long now = s.level().getGameTime();
			if (now - s.person().shown.getOrDefault(id(), -72000L) < 48000 || !s.night() && this != WHITEOUT) return 0;
			Place place = Ways.place(p.position());
			Stops.Stop stop = Atlas.on() ? Stops.get().at(p.getBlockX(), p.getBlockZ(), 1) : null;
			String lot = stop == null ? "" : stop.kind();
			boolean fits = switch (this) {
				case TRAIN -> lot.equals("site_train");
				case FLATS -> Set.of("city_house", "city_panel", "city_loggia").contains(lot);
				case CLASS -> lot.endsWith("_school") || lot.startsWith("camp_");
				case CHIMNEY -> place == Place.KEDROVKA || place == Place.NIZHNIE || place != null && place.name().startsWith("HUTOR");
				case GARAGE -> place == Place.AUTOBASE;
				case AISLE -> Set.of("city_store", "ked_shop", "frost_shop", "site_boxes", "site_depot").contains(lot);
				case HANDLES -> Wheels.ridden(p) != null && Wheels.ridden(p).cab();
				case WHITEOUT -> Ties.storm(s.level()) && (s.person().fireTicks > 3600 || !s.friends(24).isEmpty());
				case SQUELCH -> now - s.person().loudAt > 200 && Radios.belt(p).stream().anyMatch(Radios::works);
			};
			return fits ? 1.25 : 0;
		}

		Act plan(Stage s) {
			LocalAct act = new LocalAct(this, s);
			return act.prepare(s) ? act : null;
		}
	}

	private final Scene scene;
	private final List<Prop> props = new ArrayList<>();
	private final Map<BlockPos, BlockState> changed = new LinkedHashMap<>();
	/** Двери состава, дальняя первой, и те, что открыл он сам */
	private final List<Rail.Door> doors = new ArrayList<>(), slid = new ArrayList<>();
	private final List<BlockPos> lamps = new ArrayList<>();
	private final Vec3 origin;
	private Vec3 start;
	private BlockPos focus, roof;
	private Wheels.Car car;
	private ServerPlayer friend;
	/** Сколько он водит ладонью по стеклу, прежде чем выбить его */
	private static final int GLASS = 60;
	private int delay = 48, index, pressed;
	private Prop moving;
	private Vec3 last;

	private LocalAct(Scene scene, Stage s) {
		super(scene.id(), s.level(), s.target());
		this.scene = scene;
		origin = target.position();
	}

	/** Только при планировании, только в загруженных чанках. */
	private BlockPos find(BlockPos from, int radius, int height, Predicate<BlockState> accepts) {
		for (BlockPos pos : BlockPos.withinManhattan(from, radius, height, radius)) {
			if (Atlas.live(level, pos) && accepts.test(level.getBlockState(pos))) return pos.immutable();
		}
		return null;
	}

	private Vec3 floor(Vec3 center, int radius) {
		for (BlockPos pos : BlockPos.withinManhattan(BlockPos.containing(center), radius, 2, radius)) {
			if (Atlas.live(level, pos) && Sight.standable(level, pos) && Sight.nearest(level, Vec3.atBottomCenterOf(pos)) > 1.5)
				return Vec3.atBottomCenterOf(pos);
		}
		return null;
	}

	private boolean prepare(Stage s) {
		BlockPos here = target.blockPosition();
		Vec3 ahead = Vec3.directionFromRotation(0, target.getYRot());
		switch (scene) {
			case TRAIN -> {
				// двери состава по одну сторону от человека: с той, где их больше
				List<Rail.Door> all = Rail.doors(level, here, 30).stream()
						.filter(door -> door.inner() && Math.abs(door.pos().getY() - here.getY()) <= 2 && Atlas.live(level, door.pos())).toList();
				if (all.isEmpty()) return false;
				Direction.Axis axis = all.getFirst().axis();
				for (int sign : new int[]{1, -1}) {
					List<Rail.Door> side = all.stream().filter(door -> door.axis() == axis && !door.open() && along(door, here, axis) * sign >= 1).toList();
					if (side.size() > doors.size()) {
						doors.clear();
						doors.addAll(side);
					}
				}
				if (doors.isEmpty()) return false;
				// до восьми дверей, с дальней: он идёт к человеку
				doors.sort(Comparator.comparingInt(door -> -Math.abs(along(door, here, axis))));
				if (doors.size() > 8) doors.subList(0, doors.size() - 8).clear();
				focus = doors.getLast().pos();
				Vec3 far = doors.getFirst().beside();
				start = Sight.standable(level, BlockPos.containing(far)) && Sight.nearest(level, far) > 1.5 ? far : floor(far, 2);
			}
			case FLATS -> {
				focus = find(here, 13, 2, LocalAct::door);
				if (focus == null) return false;
				BlockPos lamp = find(focus, 14, 3, b -> b.is(Blocks.REDSTONE_LAMP));
				if (lamp != null) for (int y = -16; y <= 16; y += 4) {
					if (level.getBlockState(lamp.above(y)).is(Blocks.REDSTONE_LAMP)) lamps.add(lamp.above(y));
				}
				BlockPos glass = null;
				for (int r = 12; r <= 52 && glass == null; r += 5)
					glass = find(BlockPos.containing(origin.add(ahead.scale(r))), 3, 2, b -> b.is(Blocks.GLASS) || b.is(Blocks.GLASS_PANE));
				if (glass != null) start = floor(glass.getCenter().add(ahead), 3);
				delay = 100;
			}
			case CLASS -> {
				focus = find(here, 12, 1, b -> b.is(Blocks.SPRUCE_STAIRS) || b.is(StoryInit.TABLE) || b.getBlock() instanceof CoverBlock);
				if (focus != null) {
					if (level.getBlockState(focus).is(Blocks.SPRUCE_STAIRS) && level.isEmptyBlock(focus.above()))
						start = Vec3.atBottomCenterOf(focus.above());
					else start = floor(focus.getCenter(), 2);
				}
			}
			case CHIMNEY -> {
				Place village = Ways.place(origin);
				if (village != null) {
					var homes = Ways.source.houses(village).stream().filter(box -> !box.isInside(here) && box.getCenter().closerThan(here, 45))
							.sorted(Comparator.comparingDouble(box -> box.getCenter().distSqr(here))).toList();
					for (var box : homes) {
						if (box.getXSpan() < 5 || box.getZSpan() < 5 || level.players().stream().anyMatch(p -> box.isInside(p.blockPosition()))) continue;
						BlockPos table = WindowsAct.table(level, box);
						if (table == null || !box.isInside(table)) continue;
						focus = table;
						roof = new BlockPos(table.getX(), box.maxY(), table.getZ());
						BlockPos pipe = find(roof, 6, 3, b -> b.is(Blocks.BRICKS) || b.is(Blocks.BRICK_WALL) || b.is(Blocks.CAMPFIRE));
						if (pipe != null) roof = pipe.above();
						start = floor(table.getCenter(), 3);
						if (start != null) break;
					}
				}
			}
			case GARAGE, HANDLES -> {
				car = scene == Scene.HANDLES ? Wheels.ridden(target) : Wheels.near(level, origin, 24).stream().filter(Wheels.Car::empty).findFirst().orElse(null);
				if (car == null || scene == Scene.HANDLES && !car.cab()) return false;
				focus = BlockPos.containing(car.at());
				start = Wheels.door(level, car, -1);
				if (start == null) start = Wheels.door(level, car, 1);
			}
			case AISLE -> {
				focus = find(here, 12, 2, b -> b.is(Blocks.BOOKSHELF) || b.is(Blocks.BARREL) || b.is(Blocks.CHEST) || b.getBlock() instanceof CoverBlock);
				if (focus != null) start = floor(focus.getCenter().add(focus.getCenter().subtract(origin).normalize().scale(2)), 3);
			}
			case WHITEOUT -> {
				if (s.person().fireTicks <= 3600) friend = s.friends(24).stream().findFirst().orElse(null);
				else focus = s.person().fire;
				start = floor(friend == null ? origin.add(ahead.scale(11)) : friend.position(), 4);
			}
			case SQUELCH -> {
				delay = 112 + random.nextInt(89);
				start = floor(origin.subtract(ahead.scale(6)), 4);
			}
		}
		for (int step = 4; s.force() && step > 0 && (start == null || !level.isPositionEntityTicking(BlockPos.containing(start))); step -= 2) start = floor(origin.add(ahead.scale(step)), 5);
		if (start == null) return false;
		if (focus == null) focus = scene == Scene.WHITEOUT ? here : BlockPos.containing(start);
		if (roof == null) roof = focus.above(4);
		return level.isPositionEntityTicking(BlockPos.containing(start)) && (s.force() || Sight.nearest(level, start) > 1.25);
	}

	private static int along(Rail.Door door, BlockPos from, Direction.Axis axis) {
		return door.pos().get(axis) - from.get(axis);
	}

	private static boolean door(BlockState b) {
		return b.getBlock() instanceof DoorBlock && b.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
	}

	@Override public Vec3 stage() { return start; }
	@Override public Vec3 entry() { return start; }
	@Override protected boolean upstairs() { return true; }
	@Override protected boolean pinned() { return true; }

	@Override public void begin(Intruder body) {
		super.begin(body);
		body.setInvisible(true);
		body.setSilent(true);
		body.traceless = true;
		body.steps(Intruder.Steps.SILENT);
	}

	@Override protected void run() {
		if (me.isRemoved() || at > delay + (scene == Scene.TRAIN ? 420 : scene == Scene.CHIMNEY ? 700 : scene == Scene.HANDLES ? 360 : 180)
				|| target.distanceToSqr(start) > 80 * 80 || car != null && (car.body().isRemoved() || car.at().distanceToSqr(start) > 25)
				|| friend != null && (friend.isRemoved() || friend.level() != level || !friend.isAlive())) {
			leave(Intruder.WALK);
			return;
		}
		if (at == 1) {
			SoundEvent cue = switch (scene) {
				case TRAIN -> SoundEvents.MINECART_RIDING;
				case CLASS, FLATS -> SoundEvents.BELL_BLOCK;
				case CHIMNEY -> SoundEvents.FIRE_AMBIENT;
				case GARAGE -> IntruderSounds.KNOCK_IRON;
				case AISLE -> SoundEvents.EXPERIENCE_ORB_PICKUP;
				case HANDLES -> IntruderSounds.KNOCK_GLASS;
				case WHITEOUT -> SoundEvents.LANTERN_PLACE;
				case SQUELCH -> Radios.KEY_DOWN;
			};
			target.playNotifySound(cue, SoundSource.HOSTILE, .85f, scene == Scene.FLATS ? 1.6f : .85f);
			scared(.15f);
		}
		if (at < delay) {
			me.getNavigation().stop();
			if (scene == Scene.FLATS) stairs();
			if (scene == Scene.CHIMNEY && at % 6 == 0) smoke();
			if (scene == Scene.SQUELCH && at == 6) target.playNotifySound(Radios.KEY_UP, SoundSource.PLAYERS, .65f, 1);
			if (scene == Scene.SQUELCH && at == 12) target.playNotifySound(SoundEvents.PLAYER_BREATH, SoundSource.PLAYERS, 1, .55f);
			return;
		}
		int t = at - delay;
		if (t == 0) {
			me.setInvisible(scene == Scene.CHIMNEY);
			me.setSilent(false);
			me.traceless = scene == Scene.CHIMNEY || scene == Scene.WHITEOUT;
			scared(.52f);
		}
		me.look(target.getEyePosition(), 10);
		switch (scene) {
			case TRAIN -> train(t);
			case FLATS -> {
				if (t == 0) {
					me.mimic(target.getUUID());
					Prop light = show(Blocks.SHROOMLIGHT, start.add(-.5, 2, -.5), 1, .2f, 1);
					light.setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT);
				}
				me.setYRot(target.getYRot());
				me.bend(target.isCrouching() ? .85f : 0);
				me.crawl(target.isSwimming());
			}
			case CLASS -> {
				if (t == 0 && level.getBlockState(focus).is(Blocks.SPRUCE_STAIRS)) {
					Prop seat = show(Blocks.AIR, start.add(0, -.46, 0), 1, 1, 1);
					seat.setYRot(level.getBlockState(focus).getValue(StairBlock.FACING).getOpposite().toYRot());
					me.board(seat, Vec3.ZERO);
				}
				me.bend(1);
				if (!me.isPassenger()) me.turnTo(t < 70 ? focus.getCenter() : target.position(), 3);
				if (t == 70) sound(IntruderSounds.SEAT, me.position(), 1, .7f);
			}
			case CHIMNEY -> {
				if (t % 8 == 0) smoke();
				if (t == 0) {
					if (level.isEmptyBlock(focus)) show(StoryInit.TABLE, Vec3.atLowerCornerOf(focus), 1, 1, 1);
					props.add(new Prop(level, MugsBlock.of(Math.clamp(Party.size(level), 1, 4), 0), Vec3.atLowerCornerOf(focus.above()), 1, 1, 1));
				}
			}
			case GARAGE -> garage(t);
			case AISLE -> {
				if (t == 0) moving = show(Blocks.BARREL, start.add(-.4, 0, -.4), .8f, .8f, .8f);
				if (t < 60) {
					Vec3 to = moving.position().add(origin.subtract(start).normalize().scale(.045));
					if (level.isEmptyBlock(BlockPos.containing(to.add(.4, 0, .4)))) moving.setPos(to);
					if (t % 14 == 0) sound(SoundEvents.WOOD_STEP, to, .8f, .55f);
				}
			}
			case HANDLES -> handles(t);
			case WHITEOUT -> {
				if (t == 0) {
					moving = show(Blocks.LANTERN, start, 1, 1, 1);
					moving.setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT);
					if (friend != null) me.mimic(friend.getUUID());
				}
				if (t % 10 == 0) {
					Vec3 trail = friend == null ? null : ru.slaviki.horror.track.Tracks.of(level).trail(me.position(), 9, friend.getUUID(), level.getGameTime() - 300);
					me.go(friend == null ? focus.getCenter() : trail == null ? friend.position() : trail, Intruder.WALK);
				}
				me.raiseHand(1.2f);
				moving.setPos(me.position().add(-.5, .6, -.5).add(me.getLookAngle().scale(.65)));
			}
			case SQUELCH -> {
				if (t == 0) sound(IntruderSounds.STEP_FLOOR, start, 1, .75f);
				me.turnTo(target.position(), 10);
				me.bend(.6f);
			}
		}
	}

	private void train(int t) {
		Vec3 to = index < doors.size() ? doors.get(index).pos().getBottomCenter() : target.position();
		if (t % 10 == 0) me.go(to, Intruder.WALK);
		if (t % 13 == 0 && (last == null || me.position().distanceToSqr(last) > .1)) {
			last = me.position();
			sound(IntruderSounds.STEP_FLOOR, last, 1, .9f);
			Vec3 below = last.add(0, -1, 0);
			later(5, () -> sound(IntruderSounds.KNOCK_WOOD, below, 1, .65f));
		}
		// дверь отъезжает, когда он рядом; если застрял сзади - сама, в свой черёд: пауза в ряду хуже, чем опоздавшие шаги
		if (index < doors.size() && (me.position().distanceTo(to) < 2.4 && t >= index * 20 || t >= (index + 1) * 45)) {
			Rail.Door door = doors.get(index++);
			door.open(true);
			slid.add(door);      // закроет и ту, что успела открыться от его шагов
		}
	}

	private void stairs() {
		if (at == 18 && door(level.getBlockState(focus))) {
			Direction face = level.getBlockState(focus).getValue(DoorBlock.FACING);
			Vec3 eye = focus.getCenter().relative(face, -.405).add(-.11, .93, -.11);
			show(Blocks.BLACK_CONCRETE, eye, .22f, .22f, .22f);
		}
		if (at % 15 != 0 || index >= lamps.size()) return;
		BlockPos pos = lamps.get(index++);
		BlockState b = level.getBlockState(pos);
		if (b.is(Blocks.REDSTONE_LAMP) && b.getValue(BlockStateProperties.LIT)) {
			changed.put(pos, b);
			level.setBlock(pos, b.setValue(BlockStateProperties.LIT, false), 18);
		}
		sound(SoundEvents.LEVER_CLICK, pos.getCenter(), .9f, .6f);
	}

	private void smoke() {
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, roof.getX() + .5, roof.getY(), roof.getZ() + .5, 3, .1, .25, .1, .01);
	}

	private void garage(int t) {
		if (t != 0) return;
		me.crawl(true);
		Vec3 pit = car.at();
		for (int down = 1; down <= 3 && level.isEmptyBlock(focus.below(down)); down++) pit = car.at().add(0, -down, 0);
		me.setPos(pit);
		Ties.hood(car.body());
		// деталь вынимает редко, у целой машины и не в первую ночь; она лежит рядом, а не пропадает
		Memory memory = Memory.of(level);
		int part = 1 + random.nextInt(3);
		if (level.getDayTime() >= 24000 && !memory.firstDay(level) && level.getGameTime() >= memory.pluckAt && Ties.pluck(car.body(), part)) {
			memory.pluckAt = level.getGameTime() + PLUCKS;
			memory.setDirty();
			var lies = new net.minecraft.world.entity.item.ItemEntity(level, start.x, start.y + .2, start.z,
					new net.minecraft.world.item.ItemStack(ru.slaviki.horror.ride.RideInit.ITEMS.get(ru.slaviki.horror.ride.RideInit.PARTS[part])), 0, .1, 0);
			lies.setUnlimitedLifetime();
			level.addFreshEntity(lies);
		}
		BlockPos still = find(focus, 12, 3, b -> b.is(ru.slaviki.horror.ride.Still.BLOCK));
		if (still != null) Ties.tap(level, still);
	}

	/** Три игровых дня между вынутыми деталями */
	static final int PLUCKS = 24000 * 3;

	private void handles(int t) {
		if (target.getVehicle() != car.body()) {
			leave(Intruder.WALK);
			return;
		}
		int seats = Math.min(4, car.seats());
		if (index < seats) {
			int side = index == 0 || index == 3 ? -1 : 1;
			Vec3 at = Wheels.door(level, car, side);
			if (at != null && seats >= 3) at = at.add(car.forward().scale(index < 2 ? .62 : -.62));
			if (at == null) { index++; return; }
			if (me.position().distanceTo(at) > 1.6) {
				if (t % 8 == 0) me.go(at, Intruder.WALK);
			} else if (t % 20 == 0) {
				me.tap();
				Ties.handle(car.body(), index++);
			}
			return;
		}
		me.press(1.3f);
		Vec3 glass = car.at().add(car.right().scale(car.body().getBbWidth() / 2)).add(0, 1.5, 0);
		if (t % 4 == 0 && t < 150 && props.size() < 14) {
			Vec3 stroke = glass.add(car.forward().scale(.38 * Math.cos(t * .12))).add(0, .22 * Math.sin(t * .24), 0);
			show(Blocks.SNOW_BLOCK, stroke, .045f, .045f, .045f);
		}
		if (++pressed == GLASS && !Ties.locked(car.body()) && Memory.of(level).phase(level) >= 3 && Ties.glass(car.body())) {
			sound(SoundEvents.GLASS_BREAK, glass, 1, 1);
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), glass.x, glass.y, glass.z, 32, .3, .2, .3, .1);
		}
	}

	private Prop show(Block block, Vec3 at, float x, float y, float z) {
		Prop prop = new Prop(level, block.defaultBlockState(), at, x, y, z);
		props.add(prop);
		return prop;
	}

	@Override protected void leave(double pace) {
		super.leave(pace);
		undo();
		me.discard();
	}

	@Override protected void undo() {
		if (me != null && me.isPassenger()) me.stopRiding();
		props.forEach(Prop::discard);
		props.clear();
		slid.forEach(door -> {
			if (Atlas.live(level, door.pos())) door.open(false);
		});
		slid.clear();
		changed.forEach((pos, before) -> {
			if (!Atlas.live(level, pos)) return;
			BlockState now = level.getBlockState(pos);
			if (door(before) && now == before.setValue(DoorBlock.OPEN, true))
				((DoorBlock) now.getBlock()).setOpen(me, level, now, pos, false);
			else if (before.is(Blocks.REDSTONE_LAMP) && now == before.setValue(BlockStateProperties.LIT, false)) level.setBlock(pos, before, 18);
		});
		changed.clear();
	}
}
