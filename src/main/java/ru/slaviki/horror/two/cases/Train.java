package ru.slaviki.horror.two.cases;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.GhostTrain;
import ru.slaviki.horror.two.Links;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Props;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 6. Последний поезд.
 * На вокзале звонит телефон. Тихон Ильич Воробьёв, дежурный, спрашивает, который час: у него сорок лет 0:41, а поезд всё не ушёл.
 * Схема маршрута лежит в вокзале, рычаги - на посту в конце путей: один читает, второй переводит. Рычаги примёрзли, отогреть их огнём.
 * Стоит посту опустеть, одна стрелка переходит обратно, и на рычаге остаётся изморозь от длинных пальцев. Можно сторожить, а можно
 * подумать: он слушается записей. В постовой книге пусто после «Стрелки принял. Воробьёв Т. И.». Кто принял, тот и сдаёт.
 * Иногда звонит не Тихон: тот, кто предлагает три ответа, и все 23:47.
 * Маршрут сошёлся - семафоры загораются один за другим. Дежурный обязан знать число пассажиров. Сорок один билет, один дежурный.
 * Фонарь вверх. Мгла, рельсы поют, фара. Поезд идёт по занятому пути, прямо сквозь стоящий состав, в окнах сорок два силуэта,
 * и последний, в фуражке, отдаёт честь. За ним поднимается заслонка. В тоннеле следы сорока двух пар ног, только туда, и вездеход.
 */
public final class Train extends Mission {
	private static final Place STATION = Place.STANCIYA;
	/** Схемы route0..3: бит - рычаг вниз, на соседний путь */
	static final int[] ROUTES = {0b1010, 0b1001, 0b0110, 0b0101};
	private static final int FLIP = 700, FLIPS = 7, RUNS = 348;
	private static final double FROM = 96, SPEED = .65;
	private static final int RAIL = 7;
	/** Идущий прямо сейчас; после перезапуска поезд просто отправляют ещё раз */
	private static GhostTrain ghost;

	public Train() {
		super("train", 6, "call", "scheme", "points", "depart", "train", "tunnel");
	}

	private static BlockPos phone() {
		return Spots.mark(STATION, "site_hall", "phone");
	}

	private static BlockPos desk() {
		return Spots.local(STATION, "site_hall", -13, 1, -5);
	}

	private static BlockPos lever(int i) {
		return Spots.mark(STATION, "site_points", "switch" + i);
	}

	private static BlockPos book() {
		return Spots.local(STATION, "site_points", -4, 1, 14);
	}

	private static BlockPos signal(int i) {
		return Spots.mark(STATION, i < 2 ? "site_portal" : "site_points", "signal" + i);
	}

	private static BlockPos lamp() {
		return Spots.local(STATION, "site_train", 4, 3, 14);      // столб навеса: фонарь поднимают у него
	}

	private static BlockPos gate() {
		return Spots.mark(STATION, "site_portal", "gate");
	}

	private static BlockPos rover() {
		return Spots.local(STATION, "site_portal", -17, 0, RAIL);
	}

	/** Фуражка лежит на рельсах сразу за заслонкой */
	private static BlockPos cap() {
		return Spots.local(STATION, "site_portal", -10, 0, RAIL);
	}

	private static BlockPos middle() {
		return new BlockPos(STATION.x, 64, STATION.z);
	}

	/** Точка на южном пути: x вдоль рельсов, 0 - середина перрона */
	private static Vec3 rail(double x) {
		BlockPos zero = Spots.local(STATION, "site_train", 0, 0, RAIL);
		return new Vec3(zero.getX() + .5 + x, zero.getY(), zero.getZ() + .5);
	}

	private static int route(Scene s) {
		if (!s.data().contains("route")) {
			s.data().putInt("route", s.level.random.nextInt(ROUTES.length));
		}
		return s.data().getInt("route");
	}

	private static String time(Scene s) {
		int minutes = (int) (Math.floorMod(s.clock() + 6000, 24000) * 60L / 1000);
		return String.format(java.util.Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60);
	}

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "call" -> {
				s.radio(40, "vera", "train.call1");
				s.radio(140, "semyon", "train.call2");
			}
			case "points" -> {
				s.here().putInt("levers", ROUTES[route(s)] ^ 15);
				s.here().putInt("ice", 15);
				s.here().putLong("left", s.now);
				s.radio(40, "tikhon", "train.ice");
			}
			case "depart" -> s.radio(60, "tikhon", "train.ready");
			case "train" -> {
				s.radio(0, "tikhon", "train.line");
				s.hush(20 * 60);
				s.dismiss();
			}
			case "tunnel" -> {
				s.radio(40, "tikhon", "train.gone1");
				s.radio(150, "tikhon", "train.gone2");
			}
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		switch (step) {
			case "call" -> ring(s, 64);
			case "points" -> {
				if (s.every(10)) {
					points(s);
				}
				if (s.now > s.here().getLong("rings") && s.here().getLong("rings") > 0) {
					ring(s, 84);
				}
			}
			case "train" -> pass(s);
			case "tunnel" -> tunnel(s);
			default -> {
			}
		}
	}

	private static void ring(Scene s, int period) {
		int beat = (int) (s.now % period);
		if ((beat == 0 || beat == 8) && !s.near(middle(), 120).isEmpty()) {
			s.sound(phone(), TwoInit.PHONE, 2.4f, 1);
		}
	}

	// ---------- стрелки ----------

	private static boolean fire(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return stack.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().getLightEmission() >= 10
				|| name.contains("torch") || name.contains("lantern") || name.contains("flare") || name.contains("flint") || name.contains("lighter");
	}

	/** Рукоять в мире показывает то же, что записано в деле */
	private static void show(Scene s, int i) {
		BlockPos pos = lever(i);
		if (ru.slaviki.horror.park.Atlas.live(s.level, pos)) {
			BlockState state = s.level.getBlockState(pos);
			boolean down = (s.get("levers") >> i & 1) != 0;
			if (state.getBlock() instanceof LeverBlock && state.getValue(LeverBlock.POWERED) != down) {
				s.level.setBlock(pos, state.setValue(LeverBlock.POWERED, down), Block.UPDATE_CLIENTS);
			}
		}
	}

	private void points(Scene s) {
		BlockPos post = lever(1);
		if (s.near(middle(), 110).isEmpty()) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			show(s, i);
			if ((s.get("ice") >> i & 1) != 0 && s.every(20)) {
				BlockPos at = lever(i);
				s.level.sendParticles(ParticleTypes.SNOWFLAKE, at.getX() + .5, at.getY() + .4, at.getZ() + .5, 1, .1, .15, .1, 0);
			}
		}
		if (s.get("levers") == ROUTES[route(s)]) {
			if (s.add("right") >= 4) {
				for (int i = 0; i < 4; i++) {
					s.chapter.light(s.level, signal(3 - i), s.now + 20 + i * 24L);
				}
				s.sound(post, TwoInit.LEVER, 2, .7f);
				s.hear(middle(), 110, "train.green");
				s.next();
			}
			return;
		}
		s.here().putInt("right", 0);
		if (!s.near(post, 11).isEmpty() || s.here().getBoolean("signed")) {
			s.here().putLong("left", s.now);
			return;
		}
		if (s.now - s.here().getLong("left") < (s.here().getBoolean("named") ? FLIP / 2 : FLIP) || s.get("flips") >= FLIPS || s.get("ice") == 15) {
			return;
		}
		// переводит только верную: неверные его устраивают
		int good = ~(s.get("levers") ^ ROUTES[route(s)]) & 15;
		if (good == 0) {
			return;
		}
		int i;
		do {
			i = s.level.random.nextInt(4);
		} while ((good >> i & 1) == 0);
		s.here().putInt("levers", s.get("levers") ^ 1 << i);
		s.here().putInt("ice", s.get("ice") | 1 << i);
		s.here().putLong("left", s.now);
		show(s, i);
		s.sound(lever(i), TwoInit.LEVER, 3, .5f);
		s.hear(middle(), 110, "train.flip", i + 1);
		if (s.add("flips") == 1) {
			s.here().putLong("rings", s.now + 200);
		} else if (s.get("flips") == 2 && s.dark()) {
			s.haunt(s.nearest(post, 90), false, "windows", "peek", "follow");
		}
	}

	private void pull(Scene s, ServerPlayer player, int i, BlockPos pos) {
		String key = id + "switch" + i;
		if ((s.get("ice") >> i & 1) != 0) {
			boolean warm = fire(player.getMainHandItem()) || fire(player.getOffhandItem());
			if (s.hold(player, key, warm ? 32 : 170)) {
				s.here().putInt("ice", s.get("ice") & ~(1 << i));
				s.sound(pos, TwoInit.ICE, 1, .8f);
				s.tell(player, s.get("flips") > 0 ? "train.fingers" : "train.thawed");
			} else if (!warm && player.getServer().getTickCount() % 60 < 4) {
				s.near(pos, 6).forEach(p -> s.tell(p, "train.frozen"));
			}
			return;
		}
		if (s.hold(player, key, 24)) {
			s.here().putInt("levers", s.get("levers") ^ 1 << i);
			show(s, i);
			s.sound(pos, TwoInit.LEVER, 1.4f, .8f);
			s.tell(player, (s.get("levers") >> i & 1) != 0 ? "train.down" : "train.up", i + 1);
		}
	}

	// ---------- поезд ----------

	private void pass(Scene s) {
		long t = s.spent();
		if (s.every(20)) {
			for (ServerPlayer player : s.near(middle(), 130)) {
				s.murk(player, t < 60 ? 60 : 38);
			}
		}
		if (t == 20 || t == 90) {
			s.sound(BlockPos.containing(rail(90)), TwoInit.TRAIN_HORN, 9, 1);
		}
		if (t < 120) {
			if (s.every(12)) {
				s.sound(BlockPos.containing(rail(s.level.random.nextInt(40) - 20)), TwoInit.ICE, 1.2f, .5f);
			}
			return;
		}
		double x = FROM - (t - 120) * SPEED;
		if (ghost == null && t < 120 + RUNS && s.loaded(BlockPos.containing(rail(x)))) {
			ghost = GhostTrain.put(s.level, rail(x));
		}
		if (t <= 120 + RUNS) {
			if (ghost != null && t % 2 == 0) {
				ghost.move(rail(x));
			}
			if (t % 9 == 0) {
				s.sound(BlockPos.containing(rail(x + 8)), TwoInit.TRAIN, 5, .8f);
			}
			if (t % 4 == 0) {
				Vec3 nose = rail(x - 1.5);
				for (ServerPlayer player : s.near(middle(), 130)) {
					s.level.sendParticles(player, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, nose.x + 7, nose.y + 6, nose.z, 1, .3, .1, .3, .01);
					s.level.sendParticles(player, ParticleTypes.END_ROD, true, nose.x, nose.y + 3.5, nose.z, 2, .1, .4, .8, .02);
				}
			}
			s.crew.forEach(player -> touched(s, player, x));
			if (x < Spots.local(STATION, "site_portal", -12, 0, RAIL).getX() - rail(0).x && s.once("gate")) {
				open(s);
			}
			if (x < -30 && s.once("salute")) {
				s.clue(lamp(), "train.salute");
			}
			return;
		}
		stop();
		open(s);
		s.sound(Spots.mark(STATION, "site_hall", "clock"), TwoInit.CHIMES, 3, 1);
		s.next();
	}

	/** Стоящего на рельсах отбрасывает на перрон, сидящему в вагоне уступают место */
	private void touched(Scene s, ServerPlayer player, double x) {
		Vec3 zero = rail(0);
		double along = player.getX() - zero.x, side = Math.abs(player.getZ() - zero.z), up = player.getY() - zero.y;
		if (along < x - 1 || along > x + GhostTrain.LENGTH || side > 2.9 || up < -1 || up > 6 || !s.once("hit." + player.getUUID())) {
			return;
		}
		if (up > 1.5 && along > -14 && along < 23) {
			player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 90, 0, false, false));
			s.sound(player, TwoInit.CROWD, 1, 1);
			s.tell(player, "train.inside");
			return;
		}
		Vec3 out = Spots.local(STATION, "site_train", (int) Math.clamp(along, -20, 20), 2, 13).getBottomCenter();
		player.teleportTo(out.x, out.y, out.z);
		player.hurt(s.level.damageSources().flyIntoWall(), 10);
		player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 140, 0, false, false));
		s.tell(player, "train.hit");
	}

	/** И после поезда, и когда закрывают мир */
	public static void stop() {
		if (ghost != null) {
			ghost.remove();
			ghost = null;
		}
	}

	/** Железная заслонка южного пути */
	private static void open(Scene s) {
		if (!ru.slaviki.horror.park.Atlas.live(s.level, gate())) {
			return;
		}
		boolean shut = false;
		for (int y = 1; y <= 5; y++) {
			for (int z = RAIL - 2; z <= RAIL + 2; z++) {
				BlockPos pos = Spots.local(STATION, "site_portal", -12, y, z);
				if (s.level.getBlockState(pos).is(Blocks.IRON_BLOCK)) {
					s.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					shut = true;
				}
			}
		}
		if (shut) {
			s.sound(gate(), SoundEvents.PISTON_CONTRACT, 3, .5f);
		}
	}

	private void tunnel(Scene s) {
		if (!s.every(20)) {
			return;
		}
		open(s);
		Entity car = s.car("car", "rover", rover(), -90, false, 30);
		if (s.loaded(cap()) && Props.all(s.level, "cap", cap(), 2).isEmpty()) {
			Props.item(s.level, "cap", new ItemStack(Items.LEATHER_HELMET), cap().getBottomCenter().add(0, .25, 0), 90, .7f);
		}
		if (car != null && s.loaded(gate()) && s.once("steps")) {
			for (int i = 0; i < 6; i++) {
				s.tracks(Spots.local(STATION, "site_portal", -3, 0, 2 + i * 2), Spots.local(STATION, "site_portal", -9, 0, 5 + i), Shape.BOOT, 0);
			}
		}
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "call" -> all.put("phone", phone());
			case "scheme" -> all.put("scheme", desk());
			case "points" -> {
				all.put("phone", phone());
				all.put("scheme", desk());
				for (int i = 0; i < 4; i++) {
					all.put("switch" + i, lever(i));
				}
				if (!s.here().getBoolean("signed")) {
					all.put("book", book());
				}
			}
			case "depart" -> all.put("lamp", lamp());
			case "tunnel" -> all.put("cap", cap());
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.startsWith("switch")) {
			// рычаги стоят вплотную: берём тот, на который смотрят
			pull(s, player, spot.charAt(6) - '0', pos);
			return true;
		}
		switch (spot) {
			case "phone" -> {
				if (s.tap(player, id + spot)) {
					phone(s, step, player, pos);
				}
			}
			case "scheme" -> {
				if (s.tap(player, id + spot)) {
					s.ask(player, "route" + route(s), 1, pos);
				}
			}
			case "book" -> {
				if (s.tap(player, id + spot)) {
					s.ask(player, "duty", 4, pos, player.getScoreboardName());
				}
			}
			case "lamp" -> {
				if (!s.here().getBoolean("counted")) {
					if (s.tap(player, id + spot)) {
						s.ask(player, "board", 4, player.blockPosition());
					}
				} else if (!fire(player.getMainHandItem()) && !fire(player.getOffhandItem())) {
					s.tap(player, id + spot);
					s.tell(player, "train.dark");
				} else if (s.hold(player, id + spot, 50)) {
					s.level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 2.3, player.getZ(), 12, .2, .3, .2, .03);
					s.next();
				}
			}
			case "cap" -> {
				if (s.hold(player, id + spot, 20)) {
					Entity car = s.car("car", "rover", rover(), -90, false, 30);
					s.give(player, Links.key(car));
					s.leaf(player, "tih6");
					s.sound(pos, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1, .9f);
					s.next();
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private void phone(Scene s, String step, ServerPlayer player, BlockPos pos) {
		s.sound(pos, StoryInit.SWITCH, .7f, 1.3f);
		if (step.equals("call")) {
			s.ask(player, "time", 3, pos, time(s));
			return;
		}
		// через раз трубку берёт не Тихон
		if (s.add("calls") % 2 == 0 || s.here().getLong("rings") > 0) {
			s.here().putLong("rings", 0);
			s.here().putBoolean("his", true);
			s.ask(player, "time2", 3, pos);
			return;
		}
		int right = 4 - Integer.bitCount(s.get("levers") ^ ROUTES[route(s)]);
		s.radio(10, "tikhon", "train.right" + right);
		s.radio(90, "tikhon", "train.hint");
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		switch (step) {
			case "call" -> {
				s.radio(20, "tikhon", "train.time" + choice);
				s.radio(130, "tikhon", "train.duty");
				s.next();
			}
			case "scheme" -> {
				s.sound(player, StoryInit.PAPER, .8f, 1);
				s.next();
			}
			case "points" -> pointsAnswer(s, player, choice);
			case "depart" -> {
				switch (choice) {
					case 1 -> {
						s.here().putBoolean("counted", true);
						s.radio(20, "tikhon", "train.count42");
						s.radio(130, "tikhon", "train.lamp");
					}
					case 2 -> {
						s.radio(20, "tikhon", "train.count43");
						if (s.once("owed")) {
							s.debt(Shift.Sign.VISIT);
						}
					}
					default -> s.radio(20, "tikhon", choice == 0 ? "train.count41" : "train.count0");
				}
			}
			default -> {
			}
		}
	}

	private void pointsAnswer(Scene s, ServerPlayer player, int choice) {
		// схему, телефон и книгу можно открыть вперемешку: ответ относится к той бумаге, у которой человек стоит
		if (Scene.flat(player, book()) > 9) {
			if (s.here().getBoolean("his") && Scene.flat(player, phone()) < 9) {
				s.here().putBoolean("his", false);
				s.radio(20, "wire", "train.his" + choice);
				s.here().putLong("left", s.now - FLIP);
			}
			return;
		}
		s.sound(player, TwoInit.PENCIL, 1, 1);
		switch (choice) {
			case 1 -> {
				s.here().putBoolean("signed", true);
				s.clue(book(), "train.signed");
				s.radio(60, "tikhon", "train.signed");
			}
			case 0 -> {
				s.here().putBoolean("named", true);
				s.tell(player, "train.named");
				if (s.once("owed")) {
					s.debt(Shift.Sign.HUNT);
				}
			}
			default -> s.tell(player, choice == 2 ? "train.lykov" : "train.blank");
		}
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "call" -> phone();
			case "scheme" -> desk();
			case "points" -> lever(1);
			case "tunnel" -> cap();
			default -> lamp();
		};
	}

	@Override
	protected void clean(Scene s) {
		stop();
		open(s);
		Props.remove(s.level, "cap", cap(), 3);
	}

	@Override
	protected void reward(Scene s) {
		s.chapter.gift("rover");
		Links.unlock(s.level.getServer(), "rover");
		for (int i = 0; i < 4; i++) {
			Chapter.set(s.level, signal(i), true);
		}
		s.radio(60, "vera", "train.end1");
		s.radio(170, "semyon", "train.end2");
	}
}
