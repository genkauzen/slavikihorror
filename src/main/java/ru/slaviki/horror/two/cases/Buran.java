package ru.slaviki.horror.two.cases;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.park.Place;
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
 * Дело 1, «Буран».
 * Утро. Рация вашим же голосом читает список: Ланская, Бортко, Коль, потом ваши ники, и в конце «сорок один... сорок два».
 * От базы на юг идёт след снегохода, он приводит на Автобазу. В цехе «Буран» № 07, семёрку дописали другой рукой. Под капотом три пустых гнезда,
 * на полках три свежих пятна: водитель снял свечу, шланг и ремень и унёс с собой. Дальше читаем снег.
 * Курилка: сапоги, рядом с ними лапы. На урне с углями тёплая варежка, в ней свеча и путевой лист.
 * Боксы: средняя дверь привязана изнутри, этим самым шлангом. Внутрь только ползком, через дыру из соседнего бокса. Пока один развязывает,
 * снаружи кто-то трижды спокойно дёргает ручку.
 * Эстакада: сапоги кончаются посреди бетона. Лапы выходят из тех же самых отпечатков.
 * Диспетчерская: за столом спиной к двери сидит человек. Это тулуп, набитый газетами, подпоясан ремнём от «Бурана». Там же щиток: двенадцать
 * крючков, на одной бирке ваш ник. Нужный ключ - 01: цифру на капоте исправили. Взяли ключ, отвернулись - стул пуст.
 * Под навесом две канистры: одна звенит (вода замёрзла), вторая булькает.
 * Завести: мотор глохнет дважды. Каждый раз по двору проходит порыв снега, и когда он оседает, следы кончаются ближе. После второго у ворот
 * стоит тулуп. Кто возится дольше полминуты, знакомится с хозяином следов.
 * Уехали - и на заднем сиденье, если оно пустое, едет тулуп. Семён по рации: «Вас там двое?»
 * Ошибка: снять с крючка бирку со своим именем. Ключ от вашей двери, и ночью он этой дверью займётся.
 */
public final class Buran extends Mission {
	private static final Place BASE = Place.AUTOBASE;
	private static final String SHOP = "site_shop", BOXES = "site_boxes", SMOKE = "site_smoke", SCRAP = "site_scrap", OFFICE = "site_dispatch";
	private static final int KEY = 4, NAMED = 11;
	private static final List<String> PARTS = List.of("plug", "hose", "belt");

	public Buran() {
		super("buran", 1, "voice", "road", "look", "trail", "keys", "fix", "start", "leave");
	}

	private static BlockPos shop(int x, int y, int z) {
		return Spots.local(BASE, SHOP, x, y, z);
	}

	private static BlockPos sled() {
		return Spots.mark(BASE, SHOP, "buran");
	}

	private static BlockPos tied() {
		return Spots.local(BASE, BOXES, 0, 1, 6);
	}

	private static BlockPos mitten() {
		return Spots.local(BASE, SMOKE, 3, 0, 0);
	}

	private static BlockPos chair() {
		return Spots.local(BASE, OFFICE, -3, 1, -1);
	}

	private static BlockPos keys() {
		return Spots.mark(BASE, OFFICE, "keys");
	}

	private static Entity car(Scene s) {
		return s.car("car", "buran", sled(), 0, true, 0);
	}

	@Override
	protected void enter(Scene s, String step) {
		if (step.equals("voice")) {
			s.hush(20 * 60 * 6);
			s.crew.forEach(p -> s.later(20, scene -> scene.ownVoice(p)));
			int at = 50;
			for (String line : new String[]{"buran.roll", "buran.vera", "buran.semyon", "buran.kolya"}) {
				s.radio(at, "own", line);
				at += 50;
			}
			for (ServerPlayer player : s.crew) {
				s.radio(at, "own", "buran.name", player.getScoreboardName());
				at += 50;
			}
			s.radio(at + 20, "own", "buran.count41");
			s.radio(at + 90, "own", "buran.count42");
			s.data().putInt("roll", at + 130);
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		switch (step) {
			case "voice" -> {
				if (s.spent() > s.data().getInt("roll")) {
					s.next();
				}
			}
			case "road" -> {
				BlockPos from = new BlockPos(-70, 64, 250), to = new BlockPos(-92, 64, 318);
				if (s.every(40) && s.loaded(from) && s.loaded(to) && s.once("sledge")) {
					s.tracks(from, to, Shape.DRAG, .5);
					s.tracks(from, to, Shape.DRAG, -.5);
				}
				if (!s.near(BASE, 260).isEmpty() && s.once("call")) {
					s.radio(0, "semyon", "buran.gate");
				}
				if (!s.near(sled(), 24).isEmpty()) {
					s.next();
				}
			}
			case "look" -> car(s);
			case "trail" -> {
				stage(s);
				ServerPlayer climber = s.nearest(Spots.local(BASE, SCRAP, 2, 3, -1), 3);
				if (climber != null && climber.getY() > Spots.local(BASE, SCRAP, 2, 3, -1).getY() - 1 && s.once("ramp")) {
					s.clue(climber.blockPosition(), "buran.ramp");
				}
				ServerPlayer inside = s.nearest(Spots.local(BASE, BOXES, 0, 1, 1), 4);
				if (inside != null && inside(inside) && !s.here().getBoolean("hose") && s.once("handle")) {
					for (int i = 0; i < 3; i++) {
						s.later(50 + i * 26, scene -> scene.sound(tied(), TwoInit.HANDLE, 1.4f, .9f));
					}
					s.later(150, scene -> scene.near(tied(), 7).forEach(p -> scene.tell(p, "buran.handle")));
				}
				if (PARTS.stream().allMatch(part -> s.here().getBoolean(part))) {
					s.next();
				}
			}
			case "keys" -> office(s);
			case "fix" -> {
				office(s);
				Entity car = car(s);
				if (Links.ready() ? car != null && !Links.broken(car) && Links.fuel(car) >= 3 : s.get("work") >= 4) {
					s.next();
				}
			}
			case "start" -> start(s);
			case "leave" -> leave(s);
			default -> {
			}
		}
	}

	/** Расставить улики, когда двор рядом с людьми уже загружен */
	private void stage(Scene s) {
		if (!s.every(20) || s.near(BASE, 10).isEmpty() || !s.loaded(tied()) || !s.loaded(mitten()) || !s.loaded(chair()) || !s.loaded(sled())) {
			return;
		}
		if (s.once("stage")) {
			s.level.setBlockAndUpdate(Spots.local(BASE, BOXES, 4, 1, -3), Blocks.AIR.defaultBlockState());
			s.level.setBlockAndUpdate(mitten().above(), Blocks.RED_CARPET.defaultBlockState());
			if (Dummy.all(s.level, "office", chair(), 3).isEmpty()) {
				BlockPos desk = Spots.local(BASE, OFFICE, -3, 1, -3);
				Dummy.put(s.level, "office", chair().getBottomCenter().add(0, .5, 0), yaw(chair(), desk), true);
			}
		}
		// снег заметает: цепочка обновляется, пока по ней идут
		if (s.now > s.here().getLong("laid")) {
			s.here().putLong("laid", s.now + 20 * 60 * 5);
			BlockPos gate = shop(-7, 0, 12), smoke = Spots.local(BASE, SMOKE, 1, 0, 5), box = Spots.local(BASE, BOXES, 9, 0, 10),
					ramp = Spots.local(BASE, SCRAP, 2, 0, 9), door = Spots.local(BASE, OFFICE, 0, 0, 7);
			s.tracks(gate, smoke, Shape.BOOT, 0);
			s.tracks(smoke, box, Shape.BOOT, 0);
			s.tracks(smoke, box, Shape.BARE, 1);
			s.tracks(box, ramp, Shape.BOOT, 0);
			s.tracks(box, ramp, Shape.BARE, .7);
			s.tracks(ramp, door, Shape.BARE, 0);
		}
	}

	static float yaw(BlockPos from, BlockPos to) {
		return (float) Math.toDegrees(Math.atan2(from.getX() - to.getX(), to.getZ() - from.getZ()));
	}

	/** С какой стороны от привязанной двери стоит человек */
	private static boolean inside(ServerPlayer player) {
		return player.distanceToSqr(Spots.local(BASE, BOXES, 0, 1, 2).getCenter()) < player.distanceToSqr(Spots.local(BASE, BOXES, 0, 1, 10).getCenter());
	}

	/** Ключ взят, на стул никто не смотрит - стул пуст, а от двери к цеху идут лапы */
	private void office(Scene s) {
		if (!s.every(10) || !s.data().getBoolean("taken") || s.data().getBoolean("gone")) {
			return;
		}
		var sitting = Dummy.all(s.level, "office", chair(), 3);
		if (sitting.isEmpty() || Sight.anyoneSees(s.level, chair().getBottomCenter()) || s.near(chair(), 40).isEmpty()) {
			return;
		}
		s.data().putBoolean("gone", true);
		sitting.forEach(Entity::discard);
		s.sound(chair(), SoundEvents.WOODEN_DOOR_OPEN, .5f, .7f);
		s.tracks(Spots.local(BASE, OFFICE, 0, 0, 7), shop(-3, 0, 14), Shape.BARE, 0);
	}

	private void start(Scene s) {
		Entity car = car(s);
		boolean runs = Links.ready() ? Links.engine(car) : s.here().getBoolean("crank");
		int tries = s.get("tries");
		if (!runs) {
			s.here().putLong("ran", 0);
		} else if (tries >= 2) {
			s.next();
			return;
		} else if (s.here().getLong("ran") == 0) {
			s.here().putLong("ran", s.now);
		} else if (s.now - s.here().getLong("ran") > 24) {
			Links.stall(car);
			s.here().putBoolean("crank", false);
			s.add("tries");
			s.here().putLong("failed", s.now);
			s.gust(sled(), 48);
			boolean second = tries == 1;
			s.radio(40, "semyon", second ? "buran.choke2" : "buran.choke1");
			s.later(22, scene -> {
				scene.tracks(shop(-7, 0, second ? 24 : 38), shop(-7, 0, second ? 13 : 24), Shape.BARE, 0);
				if (second) {
					BlockPos gate = shop(-7, 0, 14);
					Dummy.put(scene.level, "gate", scene.ground(gate.getX(), gate.getZ()).getBottomCenter(), yaw(gate, sled()), false);
				}
			});
		}
		if (tries >= 2 && s.now - s.here().getLong("failed") > 20 * 32 && s.once("late")) {
			s.haunt(s.nearest(sled(), 24), true, "hunt", "follow");
		}
	}

	private void leave(Scene s) {
		Entity car = car(s);
		if (!s.every(10)) {
			return;
		}
		if (car != null && Links.engine(car) && Scene.flat(car, sled()) > 45 && car.getPassengers().size() == 1 && s.once("rider")) {
			Dummy.remove(s.level, "gate", shop(-7, 0, 14), 6);
			Dummy.put(s.level, "rider", car.position().add(0, .7, 0), car.getYRot(), true).startRiding(car, true);
			s.radio(160, "semyon", "buran.two");
			s.radio(260, "semyon", "buran.two2");
		}
		// тулуп у ворот своё отстоял; убрать, пока двор ещё загружен
		if (car != null && Scene.flat(car, sled()) > 45 && s.once("gatefree")) {
			Dummy.remove(s.level, "gate", shop(-7, 0, 14), 6);
		}
		boolean away = Links.ready() ? car != null && car.isVehicle() && Scene.flat(car, new BlockPos(BASE.x, 64, BASE.z)) > BASE.radius + 130
				: !s.crew.isEmpty() && s.near(BASE, 50).isEmpty();
		if (away) {
			if (car != null) {
				Dummy.remove(s.level, "rider", car.blockPosition(), 8);
				Vec3 back = car.position().subtract(Vec3.directionFromRotation(0, car.getYRot()).scale(14));
				Dummy.put(s.level, "road", s.ground((int) back.x, (int) back.z).getBottomCenter(), car.getYRot(), false);
			}
			s.next();
		}
	}

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "look" -> {
				all.put("car", sled());
				PARTS.forEach(part -> all.put(part, Spots.mark(BASE, SHOP, part)));
				all.keySet().removeIf(key -> s.here().getBoolean(key));
			}
			case "trail" -> {
				if (!s.here().getBoolean("plug")) {
					all.put("mitten", mitten());
				}
				if (!s.here().getBoolean("hose")) {
					all.put("tied", tied());
				}
				if (!s.here().getBoolean("belt")) {
					all.put("sitter", chair());
				}
			}
			case "keys" -> all.put("keys", keys());
			case "fix", "start" -> {
				if (!Links.ready()) {
					all.put("car", sled());
				}
			}
			default -> {
			}
		}
		if (List.of("trail", "keys", "fix").contains(step) && !s.data().getBoolean("can")) {
			all.put("ice", Spots.local(BASE, SCRAP, -3, 0, -13));
			all.put("gas", Spots.local(BASE, SCRAP, 2, 0, -13));
		}
		spares(s, step, all);
		return all;
	}

	/** Выданное пропало вместе с другом или сгорело: в цехе находится запасное, ключ висит на том же крючке, канистра стоит там же */
	private static void spares(Scene s, String step, Map<String, BlockPos> all) {
		Entity car = Links.ready() && List.of("trail", "keys", "fix", "start", "leave").contains(step) ? car(s) : null;
		if (car == null) {
			return;
		}
		for (String part : PARTS) {
			if ((!step.equals("trail") || s.here().getBoolean(part)) && Links.lacks(car, part) && !s.held(Links.item(part))) {
				all.put("spare_" + part, Spots.mark(BASE, SHOP, part));
			}
		}
		if (s.data().getBoolean("taken") && !Links.inserted(car) && !s.held(Links.key(car))) {
			all.put("spare_key", keys());
		}
		if (s.data().getBoolean("can") && Links.fuel(car) < 3 && s.level.getServer().getPlayerList().getPlayers().stream().noneMatch(p -> p.getInventory().contains(one -> one.is(Links.item("canister").getItem())))) {
			all.put("gas", Spots.local(BASE, SCRAP, 2, 0, -13));
		}
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		boolean tap = s.tap(player, id + spot);
		if (spot.startsWith("spare_")) {
			if (tap) {
				s.give(player, spot.equals("spare_key") ? Links.key(car(s)) : Links.item(spot.substring(6)));
				s.sound(pos, SoundEvents.CHAIN_PLACE, .8f, 1.3f);
				s.tell(player, spot.equals("spare_key") ? "buran.spare_key" : "buran.spare");
			}
			return true;
		}
		switch (spot) {
			case "car" -> {
				if (step.equals("fix")) {
					if (s.hold(player, id + spot, 40)) {
						s.add("work");
						s.sound(pos, StoryInit.PART, 1, 1);
					}
				} else if (step.equals("start")) {
					if (s.hold(player, id + spot, 40)) {
						s.here().putBoolean("crank", true);
						s.sound(pos, StoryInit.CRANK, 1, 1);
					}
				} else {
					look(s, pos, "car");
				}
			}
			case "plug", "hose", "belt" -> look(s, pos, spot);
			case "mitten" -> {
				if (tap) {
					s.here().putBoolean("plug", true);
					s.level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
					s.give(player, Links.item("plug"));
					s.sound(pos, SoundEvents.WOOL_PLACE, 1, .8f);
					s.clue(pos, "buran.mitten");
					s.leaf(player, "bort1");
				}
			}
			case "tied" -> tie(s, player, pos, tap);
			case "sitter" -> {
				if (s.hold(player, id + spot, 24)) {
					s.here().putBoolean("belt", true);
					s.give(player, Links.item("belt"));
					s.sound(pos, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1, .7f);
					s.clue(pos, "buran.sitter");
				}
			}
			case "ice" -> {
				if (tap) {
					s.sound(pos, TwoInit.GLASSES, 1, .6f);
					s.tell(player, "buran.ice");
				}
			}
			case "gas" -> {
				if (tap) {
					s.data().putBoolean("can", true);
					s.give(player, Links.item("canister"));
					s.sound(pos, SoundEvents.BUCKET_FILL, .8f, .7f);
					s.tell(player, "buran.gas");
				}
			}
			case "keys" -> {
				if (tap) {
					s.ask(player, "keys", 12, pos, player.getScoreboardName());
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private void look(Scene s, BlockPos pos, String what) {
		if (!s.here().getBoolean(what)) {
			s.here().putBoolean(what, true);
			s.sound(pos, StoryInit.PART, .5f, .8f);
			s.clue(pos, "buran." + what);
			if (s.here().getBoolean("car") && PARTS.stream().allMatch(part -> s.here().getBoolean(part))) {
				s.next();
			}
		}
	}

	private void tie(Scene s, ServerPlayer player, BlockPos pos, boolean tap) {
		if (!inside(player)) {
			if (tap) {
				s.sound(pos, TwoInit.HANDLE, 1, 1);
				s.tell(player, "buran.tied");
			}
			return;
		}
		if (player.getServer().getTickCount() % 12 < 4) {
			s.sound(pos, TwoInit.ROPE, .5f, 1);
		}
		if (!s.hold(player, id + "tied", 60)) {
			return;
		}
		s.here().putBoolean("hose", true);
		s.give(player, Links.item("hose"));
		s.clue(pos, "buran.untied");
		var door = s.level.getBlockState(pos);
		if (door.getBlock() instanceof DoorBlock one) {
			one.setOpen(null, s.level, door, pos, true);
		}
		s.tracks(Spots.local(BASE, BOXES, 0, 0, 9), Spots.local(BASE, BOXES, 0, 0, 16), Shape.BARE, 0);
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("keys")) {
			return;
		}
		s.sound(keys(), SoundEvents.CHAIN_PLACE, .8f, 1.4f);
		if (choice == KEY) {
			s.give(player, Links.key(car(s)));
			s.data().putBoolean("taken", true);
			s.leaf(player, "list1");
			s.next();
		} else if (choice == NAMED) {
			s.clue(keys(), "buran.named", player.getScoreboardName());
			if (s.once("named")) {
				s.debt(Shift.Sign.VISIT);
			}
		} else {
			s.tell(player, "buran.wrong." + choice);
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "road", "look", "start" -> sled();
			case "trail" -> !s.here().getBoolean("plug") ? mitten() : !s.here().getBoolean("hose") ? tied() : chair();
			case "keys" -> keys();
			case "fix" -> s.data().getBoolean("can") ? sled() : Spots.local(BASE, SCRAP, 0, 0, -12);
			default -> null;
		};
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "look" -> new int[]{(s.here().getBoolean("car") ? 1 : 0) + (int) PARTS.stream().filter(s.here()::getBoolean).count(), 4};
			case "trail" -> new int[]{(int) PARTS.stream().filter(s.here()::getBoolean).count(), 3};
			default -> null;
		};
	}

	@Override
	protected void reward(Scene s) {
		Links.unlock(s.level.getServer(), "buran");
		s.radio(60, "vera", "buran.end");
	}

	@Override
	protected void clean(Scene s) {
		if (s.loaded(chair())) {
			Dummy.remove(s.level, "office", chair(), 4);
			Dummy.remove(s.level, "gate", shop(-7, 0, 14), 8);
		}
	}
}
