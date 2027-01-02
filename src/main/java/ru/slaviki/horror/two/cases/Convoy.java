package ru.slaviki.horror.two.cases;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.signal.Signals;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Dummy;
import ru.slaviki.horror.two.Links;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 3, «Колонна».
 * Снегоуборщик стоит в цехе. Ключ за козырьком («где ж ему быть», говорит Семён). До моста дорога чистая, дальше мгла: видно на 12 блоков.
 * Трасса занесена на двести блоков. Один ведёт с опущенным отвалом, второй идёт впереди с фальшфейером: сигнальная ракета в руке горит, не тратясь,
 * и рядом с ней видно вдвое дальше. Пущенная в небо, она на двадцать секунд открывает всё. Лопата тоже годится, просто долго.
 * Впереди появляется второй красный огонёк. Он идёт ровно, как напарник, и плавно уводит с дороги. Напарник в это время справа от вас.
 * Дальше посреди полосы стоит человек. Это тулуп: его надо остановиться и отнести на обочину. Кто не остановился, услышит об этом ночью.
 * Колонна: семь машин, у каждой своё дело руками. Покрутить приёмник, снять путевой лист (выехал 41), пересчитать подстаканники в автобусе (их 42),
 * закрыть дверцу, которая хлопает на ветру, включить фары на две секунды, положить ладонь на капот (тёплый).
 * Пока дверца хлопает, другого звука не слышно. Закрыли - и в последнем фургоне стучат. Постучишь - отвечают на один стук больше.
 * Открыть: внутри пусто, сорок второй стакан с горячим чаем, следы уходят от вас. Ночью он охотится.
 * Объехать: в ближайшую ночь он придёт в гости и постучит так же, на один больше.
 */
public final class Convoy extends Mission {
	private static final Place CARS = Place.KONVOY;
	private static final int PIECE = 4, PIECES = 50, FIGURE = 33, GHOST = 12, TURNS = 20;
	private static final int THICK = 235, RIGHT = 2;
	private static final List<String> SIX = List.of("truck0", "truck1", "truck2", "truck3", "truck4", "truck5");
	private static List<Vec3> lane;

	public Convoy() {
		super("convoy", 3, "plow", "drive", "clear", "cars", "knock", "out");
	}

	private static BlockPos plow() {
		return Spots.mark(Place.AUTOBASE, "site_shop", "plow");
	}

	private static BlockPos truck(String mark) {
		return Spots.mark(CARS, "city_convoy", mark);
	}

	private static BlockPos middle() {
		return new BlockPos(CARS.x, 64, CARS.z);
	}

	/** Двести блоков трассы перед колонной, точка через каждые четыре, от моста к машинам */
	private static List<Vec3> lane() {
		if (lane == null || lane.isEmpty()) {
			List<Vec3> dots = new ArrayList<>();
			List<BlockPos> way = Atlas.route(new BlockPos(Place.MOST.x, 64, Place.MOST.z), CARS);
			for (int i = 1; i < way.size(); i++) {
				Vec3 a = way.get(i - 1).getBottomCenter(), b = way.get(i).getBottomCenter();
				int parts = Math.max(1, (int) Math.round(a.distanceTo(b) / PIECE));
				for (int k = 0; k < parts; k++) {
					Vec3 dot = a.lerp(b, k / (double) parts);
					if (Math.hypot(dot.x - CARS.x, dot.z - CARS.z) > CARS.radius + 4) {
						dots.add(dot);
					}
				}
			}
			lane = List.copyOf(dots.subList(Math.max(0, dots.size() - PIECES), dots.size()));
		}
		return lane;
	}

	/** Куда идёт дорога в этой точке */
	private static Vec3 along(int i) {
		List<Vec3> all = lane();
		Vec3 way = all.get(Math.min(i + 1, all.size() - 1)).subtract(all.get(Math.max(0, i - 1))).multiply(1, 0, 1);
		return way.lengthSqr() < .01 ? new Vec3(1, 0, 0) : way.normalize();
	}

	private static BitSet bits(Scene s, String key) {
		return BitSet.valueOf(s.here().getLongArray(key));
	}

	private static Entity car(Scene s) {
		return s.car("car", "plow", plow(), 0, false, 40);
	}

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "plow" -> {
				s.radio(40, "semyon", "convoy.call1");
				s.radio(130, "semyon", "convoy.call2");
			}
			case "drive" -> s.crew.stream().findFirst().ifPresent(p -> s.give(p, new ItemStack(Signals.FLARE, 3)));
			case "clear" -> {
				s.radio(20, "semyon", "convoy.fog1");
				s.radio(120, "semyon", "convoy.fog2");
			}
			case "out" -> s.slip("kol6");
			case "knock" -> s.radio(200, "semyon", "convoy.seventh");
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		if (s.data().contains("lights") && (s.now > s.data().getLong("lit") + 60 || s.now < s.data().getLong("lit"))) {
			for (long at : s.data().getLongArray("lights")) {
				BlockPos one = BlockPos.of(at);
				if (ru.slaviki.horror.park.Atlas.live(s.level, one) && s.level.getBlockState(one).is(Blocks.LIGHT)) {
					s.level.removeBlock(one, false);
				}
			}
			s.data().remove("lights");
		}
		if (!step.equals("plow")) {
			fog(s);
		}
		switch (step) {
			case "plow" -> {
				Entity car = car(s);
				if (Links.engine(car)) {
					s.next();
				}
			}
			case "drive" -> {
				if (s.every(20) && !s.near(middle(), THICK).isEmpty()) {
					s.next();
				}
			}
			case "clear" -> clear(s);
			case "cars" -> {
				if (!s.here().getBoolean("truck3") && s.every(46) && !s.near(middle(), 60).isEmpty()) {
					s.sound(truck("truck3"), TwoInit.CAR_DOOR, 2.2f, .8f + s.level.random.nextFloat() * .2f);
				}
				if (SIX.stream().allMatch(one -> s.here().getBoolean(one))) {
					s.next();
				}
			}
			case "knock" -> {
				if (s.get("round") == 0 && s.every(130) && !s.near(truck("knock"), 48).isEmpty()) {
					knocks(s, 2, 0);
				}
			}
			case "out" -> {
				if (s.every(20) && s.crew.stream().anyMatch(p -> p.getX() > CARS.x + 105 && Scene.flat(p, middle()) < 260)) {
					s.radio(0, "speaker", "convoy.pass");
					s.next();
				}
			}
			default -> {
			}
		}
	}

	// ---------- мгла ----------

	private void fog(Scene s) {
		if (!s.every(4)) {
			return;
		}
		List<ServerPlayer> inside = s.near(middle(), THICK);
		if (inside.isEmpty()) {
			return;
		}
		for (ServerPlayer player : inside) {
			if (player.getCooldowns().isOnCooldown(Signals.FLARE)) {
				s.here().putLong("rocket", s.now + 400);
			}
			if (burns(player)) {
				Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(.6)).add(0, .1, 0);
				s.level.sendParticles(ParticleTypes.FLAME, hand.x, hand.y, hand.z, 2, .03, .05, .03, .01);
				s.level.sendParticles(new DustParticleOptions(new Vector3f(1, .18f, .1f), 1.6f), hand.x, hand.y + .15, hand.z, 3, .08, .1, .08, 0);
				if (s.every(40)) {
					s.sound(player.blockPosition(), SoundEvents.FIRE_AMBIENT, .7f, 1.7f);
				}
			}
		}
		if (s.every(20)) {
			boolean rocket = s.now < s.here().getLong("rocket");
			for (ServerPlayer player : inside) {
				boolean light = inside.stream().anyMatch(p -> burns(p) && p.distanceToSqr(player) < 24 * 24);
				s.murk(player, rocket ? 90 : light ? 27 : 13);
			}
		}
	}

	/** Ракета в руке - фальшфейер */
	private static boolean burns(ServerPlayer player) {
		return player.getMainHandItem().is(Signals.FLARE) || player.getOffhandItem().is(Signals.FLARE);
	}

	// ---------- расчистка ----------

	private void clear(Scene s) {
		List<Vec3> lane = lane();
		if (s.every(10)) {
			BitSet laid = bits(s, "laid"), clean = bits(s, "clean");
			int drifts = 0;
			for (int i = 0; i < lane.size(); i++) {
				BlockPos at = BlockPos.containing(lane.get(i));
				if (clean.get(i) || !s.loaded(at)) {
					continue;
				}
				if (!laid.get(i)) {
					if (drifts++ < 3) {
						drift(s, i);
						laid.set(i);
					}
				} else if (low(s, i)) {
					clean.set(i);
					s.here().putInt("first", Math.max(s.get("first"), i));
				}
			}
			s.here().putLongArray("laid", laid.toLongArray());
			s.here().putLongArray("clean", clean.toLongArray());
			if (clean.cardinality() >= Math.min(lane.size(), PIECES - 4) && !s.near(middle(), CARS.radius + 24).isEmpty() && (s.get("figure") == 2 || lane.size() <= FIGURE)) {
				s.next();
				return;
			}
		}
		if (lane.size() > FIGURE) {
			ghost(s);
			figure(s);
		}
	}

	private static void drift(Scene s, int i) {
		Vec3 way = along(i), side = new Vec3(way.z, 0, -way.x);
		for (int a = -2; a < 2; a++) {
			for (int o = -3; o <= 3; o++) {
				Vec3 at = lane().get(i).add(way.scale(a)).add(side.scale(o));
				BlockPos top = s.ground((int) Math.floor(at.x), (int) Math.floor(at.z));
				BlockState old = s.level.getBlockState(top), snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5 + s.level.random.nextInt(3));
				if ((old.isAir() || old.is(Blocks.SNOW)) && snow.canSurvive(s.level, top)) {
					s.level.setBlockAndUpdate(top, snow);
				}
			}
		}
	}

	/** По середине полосы уже можно ехать */
	private static boolean low(Scene s, int i) {
		Vec3 at = lane().get(i);
		BlockState state = s.level.getBlockState(s.ground((int) Math.floor(at.x), (int) Math.floor(at.z)));
		return !state.is(Blocks.SNOW) || state.getValue(SnowLayerBlock.LAYERS) < 4;
	}

	/** Чужой огонёк: идёт впереди ровно, а потом сворачивает */
	private void ghost(Scene s) {
		int first = s.get("first");
		if (!s.every(3) || first < GHOST || s.here().getBoolean("out")) {
			return;
		}
		double gone = s.here().getDouble("gone");
		ServerPlayer near = s.nearest(BlockPos.containing(lane().get(Math.min(first, lane().size() - 1))), 40);
		if (near == null) {
			return;
		}
		int dot = Math.min(first + 5, TURNS);
		Vec3 way = along(TURNS), side = new Vec3(way.z, 0, -way.x);
		Vec3 at = lane().get(dot);
		if (dot == TURNS) {
			gone = Math.min(34, gone + .28);
			s.here().putDouble("gone", gone);
			at = at.add(way.scale(gone * .6)).add(side.scale(gone));
		}
		BlockPos ground = s.ground((int) at.x, (int) at.z);
		double swing = Math.sin(s.now * .25) * .12;
		for (ServerPlayer player : s.near(ground, 60)) {
			s.level.sendParticles(player, new DustParticleOptions(new Vector3f(1, .15f, .08f), 2.4f), true, at.x + swing, ground.getY() + 1.5, at.z, 5, .1, .14, .1, 0);
			s.level.sendParticles(player, ParticleTypes.FLAME, true, at.x + swing, ground.getY() + 1.5, at.z, 1, .03, .03, .03, .01);
		}
		ServerPlayer caught = s.nearest(ground, 7);
		if (gone >= 34 && s.add("waits") > 260 || caught != null && gone > 8) {
			s.here().putBoolean("out", true);
			s.sound(ground, SoundEvents.FIRE_EXTINGUISH, 1, .8f);
			if (caught != null) {
				s.clue(ground, "convoy.ghost");
				s.gust(ground, 24);
				s.haunt(caught, true, "behind", "lure", "follow");
			}
		}
	}

	/** Человек на дороге: 0 - не дошли, 1 - стоит, 2 - убран */
	private void figure(Scene s) {
		Vec3 at = lane().get(FIGURE);
		BlockPos ground = BlockPos.containing(at);
		if (!s.loaded(ground) || s.get("figure") == 2) {
			return;
		}
		if (s.get("figure") == 0) {
			if (s.get("first") > FIGURE - 9) {
				Vec3 way = along(FIGURE);
				BlockPos top = s.ground(ground.getX(), ground.getZ());
				Dummy.put(s.level, "figure", top.getBottomCenter().add(0, .3, 0), (float) Math.toDegrees(Math.atan2(way.x, -way.z)), false);
				s.here().putInt("figure", 1);
			}
			return;
		}
		Entity car = Links.nearest(s.level, ground, 6, "plow");
		if (car != null && Scene.flat(car, ground) < 3.4 && Links.engine(car)) {
			s.here().putInt("figure", 2);
			Dummy.remove(s.level, "figure", ground, 8);
			s.sound(ground, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 2, .5f);
			s.gust(ground, 30);
			s.clue(ground, "convoy.hit");
			s.debt(Shift.Sign.HUNT);
		}
	}

	// ---------- машины ----------

	/** Стучат изнутри: count ударов через delay тиков */
	private static void knocks(Scene s, int count, int delay) {
		for (int i = 0; i < count; i++) {
			s.later(delay + 1 + i * 11, scene -> scene.sound(truck("knock"), TwoInit.METAL_KNOCK, 1.8f, .7f));
		}
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "plow" -> {
				Entity car = Links.ready() ? car(s) : null;
				// ключ ушёл вместе с другом или сгорел: под козырьком кабины есть второй
				if (!s.here().getBoolean("key") || car != null && !Links.inserted(car) && !s.held(Links.key(car))) {
					all.put("plow", plow());
				}
			}
			case "clear" -> {
				if (s.get("figure") == 1) {
					all.put("figure", BlockPos.containing(lane().get(FIGURE)).above());
				}
			}
			case "cars" -> SIX.stream().filter(one -> !s.here().getBoolean(one)).forEach(one -> all.put(one, truck(one)));
			case "knock" -> all.put("knock", truck("knock"));
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		boolean tap = s.tap(player, id + spot);
		switch (spot) {
			case "plow" -> {
				if (tap) {
					s.here().putBoolean("key", true);
					s.give(player, Links.key(car(s)));
					s.sound(pos, SoundEvents.CHAIN_PLACE, .8f, 1.5f);
					s.tell(player, "convoy.key");
					if (!Links.ready()) {
						s.next();
					}
				}
			}
			case "figure" -> {
				if (s.hold(player, id + spot, 40)) {
					s.here().putInt("figure", 2);
					Dummy.remove(s.level, "figure", pos, 8);
					s.sound(pos, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1, .7f);
					s.clue(pos, "convoy.figure");
				}
			}
			case "truck0" -> {
				if (player.getServer().getTickCount() % 16 < 4) {
					s.sound(pos, StoryInit.HISS, .6f, 1);
				}
				if (s.hold(player, id + spot, 70)) {
					done(s, spot, pos);
					s.radio(0, "semyon", "convoy.air1");
					s.radio(90, "semyon", "convoy.air2");
					s.radio(180, "vera", "convoy.air3");
				}
			}
			case "truck1" -> {
				if (tap) {
					done(s, spot, pos);
					s.leaf(player, "bort3");
				}
			}
			case "truck2" -> {
				if (tap) {
					s.sound(pos, TwoInit.GLASSES, 1, 1);
					s.ask(player, "glasses", 4, pos);
				}
			}
			case "truck3" -> {
				if (tap) {
					done(s, spot, pos);
					s.sound(pos, TwoInit.CAR_DOOR, 1, .6f);
					knocks(s, 2, 70);
					s.later(110, scene -> scene.near(pos, 20).forEach(p -> scene.tell(p, "convoy.silence")));
				}
			}
			case "truck4" -> {
				if (s.hold(player, id + spot, 20)) {
					done(s, spot, pos);
					flash(s, pos);
				}
			}
			case "truck5" -> {
				if (s.hold(player, id + spot, 50)) {
					done(s, spot, pos);
				}
			}
			case "knock" -> {
				if (tap && s.now > s.here().getLong("quiet")) {
					int round = s.add("round");
					s.sound(pos, TwoInit.METAL_KNOCK, 1, 1.15f);
					s.here().putLong("quiet", s.now + 30 + round * 14);
					knocks(s, round + 1, 26);
					if (round >= 3) {
						s.later(34 + round * 12, scene -> scene.ask(player, "van", 2, pos));
					}
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static void done(Scene s, String what, BlockPos pos) {
		s.here().putBoolean(what, true);
		s.clue(pos, "convoy." + what);
	}

	/** Фары на две секунды. В них кто-то стоит. */
	private void flash(Scene s, BlockPos pos) {
		Vec3 out = Vec3.atLowerCornerOf(pos.subtract(truck("truck6"))).multiply(1, 0, 1).normalize();
		BlockPos far = BlockPos.containing(pos.getCenter().add(out.scale(3)).add(new Vec3(out.z, 0, -out.x).scale(-9)));
		BlockPos top = s.ground(far.getX(), far.getZ());
		List<BlockPos> lights = List.of(pos.above(3), top.above(3), BlockPos.containing(pos.getCenter().lerp(top.getCenter(), .5)).above(3));
		// невидимый свет записан в память дела: если выйти в эти две секунды, его уберут при входе
		s.data().putLong("lit", s.now);
		s.data().putLongArray("lights", lights.stream().mapToLong(BlockPos::asLong).toArray());
		lights.stream().filter(one -> s.level.getBlockState(one).isAir()).forEach(one -> s.level.setBlockAndUpdate(one, Blocks.LIGHT.defaultBlockState()));
		Dummy.put(s.level, "flash", top.getBottomCenter(), Buran.yaw(top, pos), false);
		s.sound(pos, StoryInit.LIGHT_SWITCH_CLICK, 1, .8f);
		s.near(pos, 30).forEach(p -> s.murk(p, 40));
		s.here().putLong("flash", top.asLong());
		s.later(44, scene -> {
			lights.stream().filter(one -> scene.level.getBlockState(one).is(Blocks.LIGHT)).forEach(one -> scene.level.removeBlock(one, false));
			Dummy.remove(scene.level, "flash", top, 4);
			scene.sound(pos, StoryInit.BREAKER, .8f, 1.3f);
		});
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (step.equals("cars")) {
			if (choice == RIGHT) {
				done(s, "truck2", truck("truck2"));
			} else {
				s.tell(player, "convoy.recount");
			}
			return;
		}
		if (!step.equals("knock")) {
			return;
		}
		BlockPos door = truck("knock");
		if (choice == 0) {
			s.data().putBoolean("opened", true);
			BlockPos low = s.level.getBlockState(door.below()).getBlock() instanceof DoorBlock ? door.below() : door;
			if (s.level.getBlockState(low).getBlock() instanceof DoorBlock one) {
				one.setOpen(null, s.level, s.level.getBlockState(low), low, true);
			}
			s.gust(door, 30);
			s.clue(door, "convoy.opened");
			s.leaf(player, "bort4");
			s.tracks(s.ground(door.getX() + 3, door.getZ()), s.ground(door.getX() + 42, door.getZ() - 20), Shape.BARE, 0);
			s.debt(Shift.Sign.HUNT);
		} else {
			s.clue(door, "convoy.passed");
			knocks(s, 5, 40);
			s.debt(Shift.Sign.VISIT);
			s.leaf(player, "vera7");
		}
		s.next();
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "plow" -> plow();
			case "drive" -> middle();
			case "clear" -> {
				List<Vec3> lane = lane();
				BitSet clean = bits(s, "clean");
				int next = clean.nextClearBit(0);
				yield next < lane.size() ? BlockPos.containing(lane.get(next)) : middle();
			}
			case "cars" -> SIX.stream().filter(one -> !s.here().getBoolean(one)).map(Convoy::truck)
					.min(java.util.Comparator.comparingDouble(pos -> reader == null ? 0 : pos.distSqr(reader.blockPosition()))).orElse(middle());
			case "knock" -> truck("knock");
			case "out" -> new BlockPos(Place.ZARYANSK.x, 64, Place.ZARYANSK.z);
			default -> null;
		};
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "clear" -> new int[]{bits(s, "clean").cardinality() * PIECE, PIECES * PIECE};
			case "cars" -> new int[]{(int) SIX.stream().filter(s.here()::getBoolean).count(), 6};
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		Links.unlock(s.level.getServer(), "plow");
		s.radio(100, "semyon", s.data().getBoolean("opened") ? "convoy.end.open" : "convoy.end.pass");
	}

	@Override
	protected void clean(Scene s) {
		if (s.loaded(middle())) {
			Dummy.remove(s.level, "flash", middle(), 60);
			Dummy.remove(s.level, "figure", middle(), 140);
		}
	}
}
