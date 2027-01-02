package ru.slaviki.horror.two.cases;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import ru.slaviki.horror.frost.News;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.ride.Vehicle;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.Yule;
import ru.slaviki.horror.track.Tracks.Shape;
import ru.slaviki.horror.two.Chapter;
import ru.slaviki.horror.two.Dummy;
import ru.slaviki.horror.two.Mission;
import ru.slaviki.horror.two.Props;
import ru.slaviki.horror.two.Scene;
import ru.slaviki.horror.two.Spots;
import ru.slaviki.horror.two.TwoInit;

/**
 * Дело 9. Тридцать первое.
 * Ёлка на площади тёмная. Восемь гирлянд вкручивают по кругу: горит только та, у которой горит сосед. Потом по скобам наверх, к звезде,
 * и сверху видно: на всех улицах стоят люди. Спустишься - улицы пустые.
 * С темноты до полуночи держат свет. Он гасит гирлянды там, где никого нет, дёргает рубильник на столбе, приходит каждый раз иначе.
 * Помогает всё, что горит: машины с мотором и фарами, свечи, костры. Силуэты прибывают по семь, встают кольцом и смотрят на ёлку.
 * Они не нападают. Если темнеет, подходят на шаг. В самую плохую минуту на проспекте загораются фары: Семён доехал.
 * Куранты. Двенадцать ударов на то, чтобы дойти до горсовета. У книги стоит он и держит вам карандаш.
 * Вписать его сторожем: он всю жизнь хотел, чтобы его записали по-настоящему. Отдать катушку: ему больше нечего здесь слушать.
 * Вычеркнуть живого: число сойдётся, все будут очень добры, и через три дня опять настанет тридцать первое.
 */
public final class Midnight extends Mission {
	private static final Place CITY = Place.ZARYANSK;
	static final int GARLANDS = 8, WAVE = 900, CROWD = 42, LONG = 3, DUSK = 12500, BELLS = 17850, STRIKE = 150, BEARS = 30;
	public static final int[] RING = {1, 0, 2, 3, 5, 4, 6, 7};
	private static final List<List<String>> VISITS = List.of(List.of("snuff", "carol", "peek"), List.of("fourth", "mimic", "stare"), List.of("power", "garland", "dash"),
			List.of("santa", "scarecrow", "peek"), List.of("double", "behind", "follow"), List.of("tally", "stare", "dash"));
	private static final List<String> ENDS = List.of("keeper", "voice", "cross");

	public Midnight() {
		super("midnight", 9, "wait", "garlands", "star", "hold", "book", "end");
	}

	// ---------- места ----------

	private static BlockPos tree(int x, int y, int z) {
		return Spots.local(CITY, "city_square", x, y, z);
	}

	private static BlockPos mid() {
		return tree(0, 0, 0);
	}

	private static BlockPos garland(int i) {
		return Spots.mark(CITY, "city_square", "garland" + i);
	}

	private static BlockPos star() {
		return Spots.mark(CITY, "city_square", "star");
	}

	private static BlockPos breaker() {
		return Spots.mark(CITY, "city_square", "breaker");
	}

	private static BlockPos book() {
		return Spots.mark(CITY, "city_council", "book");
	}

	private static BlockPos host() {
		return Spots.local(CITY, "city_council", 0, 1, 0);
	}

	private static BlockPos post() {
		return Spots.local(CITY, "city_gate", 1, 0, 6);
	}

	/** Огни на самой ёлке: по три с каждой стороны на каждом из семи ярусов */
	private static void needles(Scene s, boolean lit) {
		for (int tier = 0; tier < 7; tier++) {
			int r = 10 - tier, y = 4 + 3 * tier;
			for (int i = -1; i <= 1; i++) {
				for (BlockPos pos : List.of(tree(r, y, i), tree(-r, y, i), tree(i, y, r), tree(i, y, -r))) {
					quiet(s, pos, lit);
				}
			}
		}
	}

	/** Зажечь без щелчка: их сразу много */
	private static void quiet(Scene s, BlockPos pos, boolean lit) {
		if (ru.slaviki.horror.park.Atlas.live(s.level, pos)) {
			BlockState state = s.level.getBlockState(pos);
			if (state.is(StoryInit.GARLAND) && state.getValue(ru.slaviki.horror.story.yule.GarlandBlock.LIT) != lit) {
				s.level.setBlock(pos, state.setValue(ru.slaviki.horror.story.yule.GarlandBlock.LIT, lit), Block.UPDATE_CLIENTS);
			}
		}
	}

	private static boolean lit(Scene s, int i) {
		return (s.data().getInt("lit") >> i & 1) != 0;
	}

	private static void lit(Scene s, int i, boolean on) {
		int all = s.data().getInt("lit");
		s.data().putInt("lit", on ? all | 1 << i : all & ~(1 << i));
		Chapter.set(s.level, garland(i), on);
	}

	/** Сосед по кругу: RING - гирлянды в том порядке, в каком они висят */
	static boolean next(int mask, int i) {
		if (mask == 0) {
			return true;
		}
		for (int k = 0; k < GARLANDS; k++) {
			if (RING[k] == i) {
				return (mask >> RING[(k + 1) % GARLANDS] & 1) != 0 || (mask >> RING[(k + GARLANDS - 1) % GARLANDS] & 1) != 0;
			}
		}
		return false;
	}

	// ---------- ход ----------

	@Override
	protected void enter(Scene s, String step) {
		switch (step) {
			case "wait" -> {
				if (!s.data().contains("day")) {
					s.data().putLong("day", s.clock() < 6000 ? s.day() : s.day() + 1);
				}
				s.radio(60, "vera", s.data().getInt("tries") > 0 ? "midnight.again" : "midnight.call1");
				s.radio(170, "vera", "midnight.call2");
			}
			case "garlands" -> {
				s.data().putInt("lit", 0);
				News.topic("two.news.midnight");
				s.radio(40, "peak", "midnight.peak");
				s.radio(150, "vera", "midnight.ring");
			}
			case "star" -> s.radio(20, "vera", "midnight.star");
			case "hold" -> {
				s.radio(40, "vera", "midnight.hold1");
				s.radio(150, "vera", "midnight.hold2");
			}
			case "book" -> {
				s.here().putLong("rang", s.now);
				s.radio(20, "vera", "midnight.bells");
				s.hush(20 * 60 * 5);
				s.dismiss();
			}
			case "end" -> {
				s.hush(20 * 60 * 5);
				s.dismiss();
			}
			default -> {
			}
		}
	}

	@Override
	protected void tick(Scene s, String step) {
		switch (step) {
			case "wait" -> {
				if (s.every(40) && s.spent() > 100 && s.day() >= s.data().getLong("day") && s.clock() < DUSK) {
					s.next();
				}
			}
			case "garlands" -> {
				if (s.every(20) && s.loaded(mid()) && s.once("dark")) {
					needles(s, false);
					for (int i = 0; i < GARLANDS; i++) {
						quiet(s, garland(i), false);
					}
				}
			}
			case "star" -> above(s);
			case "hold" -> hold(s);
			case "book" -> bells(s);
			case "end" -> end(s);
			default -> {
			}
		}
	}

	/** Сверху видно, кто собрался. Спустился - никого */
	private static void above(Scene s) {
		if (!s.every(10)) {
			return;
		}
		boolean up = s.near(mid(), 6).stream().anyMatch(p -> p.getY() > mid().getY() + 15);
		List<ArmorStand> far = Dummy.all(s.level, "far", mid(), 64);
		if (up && far.isEmpty()) {
			for (int i = 0; i < 20; i++) {
				int along = 24 + i / 4 * 4, side = i % 3 * 2 - 2;
				BlockPos at = switch (i % 4) {
					case 0 -> tree(along, 0, side);
					case 1 -> tree(-along, 0, side);
					case 2 -> tree(20 + side, 0, along);
					default -> tree(-20 + side, 0, -along);
				};
				BlockPos ground = s.ground(at.getX(), at.getZ());
				Dummy.shade(s.level, "far", ground.getBottomCenter(), Buran.yaw(ground, mid()), false);
			}
			if (s.once("seen")) {
				s.near(mid(), 6).forEach(p -> s.tell(p, "midnight.above"));
			}
		} else if (!up && !far.isEmpty()) {
			far.forEach(ArmorStand::discard);
		}
	}

	// ---------- держать свет ----------

	/** Сколько света нужно: чем больше ему оставили, тем больше */
	private static int need(Scene s) {
		return 6 + (s.chapter.has("voice.kept") ? 2 : 0) + (s.chapter.has("miscounted") ? 1 : 0) + (s.chapter.has("total.0") ? 1 : 0);
	}

	private static int light(Scene s) {
		if (s.now - s.here().getLong("fires") >= 100) {
			s.here().putLong("fires", s.now);
			int fires = 0;
			if (s.loaded(mid())) {
				for (BlockPos pos : BlockPos.betweenClosed(mid().offset(-14, 0, -14), mid().offset(14, 3, 14))) {
					BlockState state = s.level.getBlockState(pos);
					if ((state.getBlock() instanceof CandleBlock || state.getBlock() instanceof CampfireBlock) && state.getValue(CandleBlock.LIT)) {
						fires++;
					}
				}
			}
			s.here().putInt("fire", Math.min(4, fires));
		}
		int cars = (int) s.level.getEntitiesOfClass(Vehicle.class, new AABB(mid()).inflate(34), car -> car.engine() && car.lights()).stream().limit(4).count();
		boolean power = !s.here().getBoolean("cut");
		int strings = power ? Integer.bitCount(s.data().getInt("lit")) : 0;
		return strings + (power && s.chapter.has("city.0") ? 3 : 0) + 2 + cars * 3 + s.get("fire") + (s.here().getBoolean("semyon") ? 4 : 0);
	}

	private void hold(Scene s) {
		if (!s.every(20)) {
			return;
		}
		int clock = s.clock();
		long began = s.here().getLong("began");
		if (began == 0) {
			if (clock >= DUSK && clock < 16000 && !s.near(mid(), 40).isEmpty()) {
				s.here().putLong("began", s.now);
				s.here().putLong("night", s.day());
				s.here().putLong("snuffed", s.now);
				s.radio(0, "own", "midnight.begin");
			}
			return;
		}
		if (s.day() != s.here().getLong("night") || clock < DUSK) {
			lose(s);      // проспали
			return;
		}
		if (clock >= BELLS) {
			s.next();
			return;
		}
		long gone = s.now - began;
		List<ServerPlayer> guard = s.near(mid(), 34);
		crowd(s, (int) Math.min(CROWD, (gone / WAVE + 1) * 7));
		snuff(s, guard);
		int have = light(s), need = need(s);
		guard.forEach(p -> p.displayClientMessage(Component.translatable("two.see.midnight.light", have, need).withStyle(have < need ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GOLD), true));
		if (gone > WAVE * 2L && s.once("cuts")) {
			s.here().putBoolean("cut", true);
			s.sound(breaker(), TwoInit.LEVER, 3, .6f);
			s.sound(breaker(), StoryInit.BREAKER, 3, .7f);
			show(s, false);
			s.hear(mid(), 60, "midnight.cut");
		}
		int visit = (int) (gone / 1000);
		if (visit > s.get("visits") && !guard.isEmpty()) {
			s.here().putInt("visits", visit);
			s.haunt(guard.get(s.level.random.nextInt(guard.size())), true, VISITS.get((visit - 1 + s.data().getInt("tries") * 2) % VISITS.size()).toArray(String[]::new));
		}
		if (have >= need) {
			s.here().putInt("low", Math.max(0, s.get("low") - 1));
			return;
		}
		int low = s.add("low");
		guard.forEach(p -> s.murk(p, 22));
		if (low == 5) {
			s.near(mid(), 50).forEach(p -> s.tell(p, "midnight.closer"));
		}
		if (low % 5 == 0) {
			step(s);
		}
		if (low == BEARS * 2 / 3 && s.once("comes")) {
			semyon(s);
		}
		if (low >= BEARS) {
			lose(s);
		}
	}

	/** Гаснет та гирлянда, у которой дольше всех никого не было, точнее - та, от которой все дальше всего */
	private static void snuff(Scene s, List<ServerPlayer> guard) {
		if (s.now - s.here().getLong("snuffed") < (s.chapter.has("voice.kept") ? 480 : 680)) {
			return;
		}
		s.here().putLong("snuffed", s.now);
		int worst = -1;
		double most = 5;
		for (int i = 0; i < GARLANDS; i++) {
			BlockPos pos = garland(i);
			double far = guard.stream().mapToDouble(p -> Scene.flat(p, pos)).min().orElse(99);
			if (lit(s, i) && far > most) {
				most = far;
				worst = i;
			}
		}
		if (worst >= 0) {
			lit(s, worst, false);
			BlockPos pos = garland(worst);
			s.sound(pos, SoundEvents.FIRE_EXTINGUISH, 1.2f, 1.3f);
			s.level.sendParticles(ParticleTypes.SMOKE, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 12, .2, .2, .2, .01);
			s.tracks(s.ground(pos.getX() + 3, pos.getZ() + 1), s.ground(pos.getX(), pos.getZ()), Shape.BARE, 0);
		}
	}

	/** Показать на ёлке, есть ли ток */
	private static void show(Scene s, boolean power) {
		needles(s, power);
		for (int i = 0; i < GARLANDS; i++) {
			quiet(s, garland(i), power && lit(s, i));
		}
		BlockPos pos = breaker();
		if (ru.slaviki.horror.park.Atlas.live(s.level, pos) && s.level.getBlockState(pos).getBlock() instanceof LeverBlock) {
			s.level.setBlock(pos, s.level.getBlockState(pos).setValue(LeverBlock.POWERED, power), Block.UPDATE_CLIENTS);
		}
	}

	// ---------- толпа ----------

	/** Силуэты кольцом вокруг ёлки. Пропали вместе с загрузкой - встают на те же места */
	private static void crowd(Scene s, int count) {
		if (!s.loaded(mid())) {
			return;
		}
		int now = Dummy.all(s.level, "crowd", mid(), 40).size();
		if (now >= count) {
			return;
		}
		double ring = s.data().contains("ring") ? s.data().getDouble("ring") : 19;
		for (int i = now; i < count; i++) {
			double angle = i * 2.399963, r = ring + i % 4 * 1.3;
			BlockPos at = s.ground((int) Math.round(mid().getX() + Math.cos(angle) * r), (int) Math.round(mid().getZ() + Math.sin(angle) * r));
			if (Math.abs(at.getY() - mid().getY()) > 3) {
				at = new BlockPos(at.getX(), mid().getY(), at.getZ());
			}
			Dummy.shade(s.level, "crowd", at.getBottomCenter(), Buran.yaw(at, mid()), false);
		}
		s.sound(mid(), TwoInit.CROWD, 2, 1);
		if (count > 7 && s.once("wave" + count)) {
			s.near(mid(), 40).forEach(p -> s.tell(p, "midnight.wave" + Math.min(3, count / 14)));
		}
	}

	/** Стало темнее: все разом делают шаг */
	private static void step(Scene s) {
		double ring = Math.max(10, (s.data().contains("ring") ? s.data().getDouble("ring") : 19) - 1.5);
		s.data().putDouble("ring", ring);
		for (ArmorStand one : Dummy.all(s.level, "crowd", mid(), 40)) {
			Vec3 in = mid().getBottomCenter().subtract(one.position()).multiply(1, 0, 1);
			if (in.length() > 10) {
				one.setPos(one.position().add(in.normalize().scale(1.5)));
			}
		}
		s.sound(mid(), SoundEvents.SNOW_STEP, 3, .5f);
	}

	/** Он всё-таки доехал: две фары по проспекту с запада */
	private static void semyon(Scene s) {
		s.here().putBoolean("semyon", true);
		s.radio(0, "semyon", "midnight.semyon1");
		s.radio(120, "semyon", "midnight.semyon2");
		BlockPos from = tree(-44, 0, 0);
		s.sound(from, TwoInit.TRAIN_HORN, 4, 1.8f);
		for (int i = 0; i < 2; i++) {
			BlockPos at = tree(-20, 0, i * 2 - 1);
			BlockPos ground = s.ground(at.getX(), at.getZ());
			Props.block(s.level, "semyon", Blocks.OCHRE_FROGLIGHT.defaultBlockState(), ground.getBottomCenter().add(0, 1, 0), new Vector3f(-.25f), new Vector3f(.5f), true);
			if (s.level.getBlockState(ground.above()).isAir()) {
				s.level.setBlock(ground.above(), Blocks.LIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	private static void clear(Scene s) {
		for (String kind : List.of("crowd", "far", "host")) {
			Dummy.remove(s.level, kind, mid(), 90);
		}
		Dummy.remove(s.level, "host", host(), 8);
		Props.remove(s.level, "semyon", tree(-20, 0, 0), 10);
		for (int i = 0; i < 2; i++) {
			BlockPos at = tree(-20, 0, i * 2 - 1);
			if (ru.slaviki.horror.park.Atlas.live(s.level, at)) {
				BlockPos light = s.ground(at.getX(), at.getZ()).above();
				if (s.level.getBlockState(light).is(Blocks.LIGHT)) {
					s.level.removeBlock(light, false);
				}
			}
		}
		s.data().remove("ring");
	}

	/** Свет не удержали: он ничего не делает, просто год начинается сначала */
	private static void lose(Scene s) {
		s.gust(mid(), 60);
		clear(s);
		show(s, false);
		s.data().putInt("lit", 0);
		s.near(mid(), 60).forEach(p -> {
			p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0, false, false));
			s.tell(p, "midnight.lost");
		});
		s.radio(120, "own", "midnight.lost1");
		s.radio(230, "vera", "midnight.lost2");
		s.debt(Shift.Sign.VISIT);
		again(s);
	}

	private static void again(Scene s) {
		s.data().putInt("tries", s.data().getInt("tries") + 1);
		s.data().putLong("day", s.day() + LONG);
		s.go("wait");
	}

	// ---------- куранты и книга ----------

	private void bells(Scene s) {
		long t = s.now - s.here().getLong("rang");
		if (s.every(40)) {
			crowd(s, CROWD);
			if (s.loaded(host()) && Dummy.all(s.level, "host", host(), 6).isEmpty()) {
				Dummy.put(s.level, "host", host().getBottomCenter(), Buran.yaw(host(), book()), false);
			}
			Dummy.face(s.level, "crowd", mid(), 40, book().getCenter());
			if (!s.near(book(), 9).isEmpty() && s.once("meets")) {
				s.clue(book(), "midnight.host");
			}
		}
		if (t > 0 && t % STRIKE == 0) {
			int strike = s.add("strike");
			if (strike > 12) {
				s.hear(mid(), 120, "midnight.late");
				lose(s);
				return;
			}
			s.sound(mid().above(20), TwoInit.CHIMES, 8, 1);
			s.near(mid(), 120).forEach(p -> s.tell(p, "midnight.strike", strike));
		}
	}

	@Override
	protected void answer(Scene s, String step, ServerPlayer player, int choice) {
		if (!step.equals("book")) {
			return;
		}
		if (s.here().getBoolean("sure." + player.getUUID())) {
			s.here().putBoolean("sure." + player.getUUID(), false);
			if (choice == 0) {
				finish(s, 2);
			}
			return;
		}
		if (choice == 2) {
			s.here().putBoolean("sure." + player.getUUID(), true);
			s.ask(player, "sure", 2, book());
		} else if (choice == 1 && !s.chapter.has("voice.given")) {
			s.hear(book(), 12, "midnight.noreel");
		} else {
			finish(s, choice);
		}
	}

	private static void finish(Scene s, int end) {
		s.data().putInt("end", end);
		s.sound(book(), TwoInit.PENCIL, 2, .8f);
		s.sound(mid().above(20), TwoInit.CHIMES, 8, .8f);
		s.hear(book(), 200, "midnight.wrote" + end);
		s.next();
	}

	// ---------- три конца ----------

	private void end(Scene s) {
		switch (s.data().getInt("end")) {
			case 0 -> keeper(s, s.spent());
			case 1 -> voice(s, s.spent());
			default -> cross(s, s.spent());
		}
	}

	/** Говорит он сам: не рация и не чужой голос */
	private static void he(Scene s, String line, Object... args) {
		s.hear(mid(), 200, "midnight.he", Component.translatable("two.see.midnight." + line, args));
	}

	private static void salute(Scene s) {
		Yule.of(s.level.getServer()).celebrate(mid());
	}

	private static void city(Scene s, boolean lit) {
		for (int i = 0; i < 5; i++) {
			Census.light(s, i, lit);
		}
	}

	/** Расходятся по одному, последний придерживает остальным калитку */
	private static boolean leave(Scene s, int every) {
		if (!s.every(every)) {
			return false;
		}
		List<ArmorStand> left = Dummy.all(s.level, "crowd", mid(), 40);
		if (left.isEmpty()) {
			return true;
		}
		ArmorStand one = left.stream().max(Comparator.comparingDouble(stand -> stand.distanceToSqr(mid().getCenter()))).orElseThrow();
		s.level.sendParticles(ParticleTypes.WHITE_ASH, one.getX(), one.getY() + 1, one.getZ(), 30, .25, .7, .25, .01);
		s.sound(one.blockPosition(), SoundEvents.SNOW_STEP, .8f, .9f);
		one.discard();
		return false;
	}

	/** Вписали: теперь он жилец, единственный настоящий в этой книге */
	private void keeper(Scene s, long t) {
		if (t == 60) {
			he(s, "keeper1");
		} else if (t == 160) {
			he(s, "keeper2");
			Dummy.remove(s.level, "host", host(), 8);
			s.sound(host(), SoundEvents.WOODEN_DOOR_OPEN, 1.5f, .8f);
		} else if (t == 200) {
			s.sound(host(), SoundEvents.WOODEN_DOOR_CLOSE, 1.5f, .8f);
			s.hear(mid(), 200, "midnight.keeper.door");
			Dummy.face(s.level, "crowd", mid(), 40, Spots.mark(CITY, "city_gate", "pass").getCenter());
		} else if (t == 280) {
			show(s, true);
			city(s, true);
			s.radio(0, "vera", "midnight.keeper.vera1");
		} else if (t == 360) {
			salute(s);
		}
		if (t > 360 && t < 900) {
			leave(s, 11);
		}
		if (t == 620) {
			s.radio(0, "vera", "midnight.keeper.vera2");
		} else if (t == 760) {
			s.radio(0, "vera", "midnight.keeper.vera3");
		} else if (t >= 900) {
			// не «ровно»: на выделенном сервере время идёт и без людей
			close(s);
		}
	}

	/** Отдали катушку: ему больше нечего здесь слушать */
	private void voice(Scene s, long t) {
		ServerPlayer giver = s.crew.stream().filter(p -> s.data().hasUUID("giver") ? s.data().getUUID("giver").equals(p.getUUID()) : s.chapter.has("mute." + p.getUUID())).findFirst().orElse(null);
		if (t == 60) {
			he(s, "voice1");
			s.sound(book(), StoryInit.TAPE, 2, .8f);
			if (giver != null) {
				s.data().putUUID("giver", giver.getUUID());
				s.chapter.unmute();      // запрет снят, иначе банк голосов промолчит
				s.ownVoice(giver);
			}
		} else if (t == 170) {
			s.hear(mid(), 200, "midnight.voice.all");
			s.sound(mid(), TwoInit.CROWD, 4, 1.2f);
			if (giver != null) {
				Dummy.face(s.level, "crowd", mid(), 40, giver.getEyePosition());
			}
		} else if (t == 280) {
			he(s, "voice2");
		} else if (t == 380) {
			s.gust(mid(), 60);
			clear(s);
			s.tracks(s.ground(book().getX() - 4, book().getZ()), s.ground(book().getX() - 40, book().getZ() - 20), Shape.BOOT, 0);
			s.hear(mid(), 200, "midnight.voice.gone");
			s.data().putBoolean("back", s.chapter.has("voice.given"));
			s.chapter.unmute();
		} else if (t == 480) {
			if (s.data().getBoolean("back")) {
				s.hear(mid(), 200, "midnight.voice.back");
			}
			show(s, true);
			salute(s);
		} else if (t == 600) {
			s.radio(0, "semyon", "midnight.voice.semyon");
		} else if (t == 740) {
			s.radio(0, "vera", "midnight.voice.vera");      // обрывается на полуслове: её голос он тоже уносит
			s.sound(tree(-60, 10, 0), TwoInit.TRAIN_HORN, 6, .9f);
		} else if (t >= 880) {
			close(s);
		}
	}

	/** Вычеркнули живого: число сошлось */
	private void cross(Scene s, long t) {
		if (t == 50) {
			s.radio(0, "vera", "midnight.cross.vera1");
		} else if (t == 130) {
			he(s, "cross1");
			show(s, true);
			city(s, true);
		} else if (t == 200) {
			salute(s);
			s.hear(mid(), 200, "midnight.cross.crowd");
		} else if (t == 330) {
			he(s, "cross2");
			s.crew.stream().findAny().ifPresent(p -> Dummy.face(s.level, "crowd", mid(), 40, p.getEyePosition()));
		} else if (t == 470) {
			s.radio(0, "kolya", "midnight.cross.boy");
		} else if (t >= 600) {
			s.gust(mid(), 70);
			clear(s);
			show(s, false);
			city(s, false);
			s.plaque("cross");
			s.chapter.gift("end.cross");
			News.topic("two.news.end.cross");
			s.debt(Shift.Sign.HUNT);
			s.debt(Shift.Sign.VISIT);
			s.radio(160, "vera", "midnight.cross.vera2");
			s.data().putInt("lit", 0);
			again(s);
		}
	}

	private static void close(Scene s) {
		String name = ENDS.get(s.data().getInt("end"));
		clear(s);
		s.plaque(name);
		s.next();
	}

	// ---------- руки ----------

	@Override
	protected Map<String, BlockPos> spots(Scene s, String step) {
		Map<String, BlockPos> all = new LinkedHashMap<>();
		switch (step) {
			case "garlands", "hold" -> {
				for (int i = 0; i < GARLANDS; i++) {
					if (!lit(s, i)) {
						all.put("garland" + i, garland(i));
					}
				}
				if (s.here().getBoolean("cut")) {
					all.put("breaker", breaker());
				}
			}
			case "star" -> all.put("star", star());
			case "book" -> all.put("book", book());
			default -> {
			}
		}
		return all;
	}

	@Override
	protected boolean use(Scene s, String step, ServerPlayer player, String spot, BlockPos pos) {
		if (spot.startsWith("garland")) {
			int i = spot.charAt(7) - '0', mask = s.data().getInt("lit");
			if (step.equals("garlands") && !next(mask, i)) {
				s.tap(player, id + spot);
				s.tell(player, "midnight.cold");
				return true;
			}
			if (s.hold(player, id + spot, step.equals("garlands") ? 26 : 18)) {
				lit(s, i, true);
				if (step.equals("garlands")) {
					s.near(mid(), 30).forEach(p -> s.tell(p, "midnight.toy" + i));
					if (s.data().getInt("lit") == (1 << GARLANDS) - 1) {
						s.next();
					}
				} else if (s.here().getBoolean("cut")) {
					quiet(s, pos, false);
				}
			}
			return true;
		}
		switch (spot) {
			case "breaker" -> {
				if (s.hold(player, id + spot, 24)) {
					s.here().putBoolean("cut", false);
					show(s, true);
					s.sound(pos, TwoInit.LEVER, 2, .9f);
					s.hear(mid(), 60, "midnight.power");
				}
			}
			case "star" -> {
				if (s.hold(player, id + spot, 36)) {
					Chapter.set(s.level, star(), true);
					show(s, true);
					Dummy.remove(s.level, "far", mid(), 70);
					s.clue(mid(), "midnight.star");
					s.next();
				}
			}
			case "book" -> {
				if (s.tap(player, id + spot)) {
					s.here().putBoolean("sure." + player.getUUID(), false);
					s.sound(player, StoryInit.PAPER, 1, .7f);
					s.ask(player, "final", 3, pos);
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	protected BlockPos target(Scene s, String step, ServerPlayer reader) {
		return switch (step) {
			case "wait" -> null;
			case "garlands" -> {
				List<BlockPos> near = new ArrayList<>();
				for (int i = 0; i < GARLANDS; i++) {
					if (!lit(s, i) && next(s.data().getInt("lit"), i)) {
						near.add(garland(i));
					}
				}
				yield near.stream().min(Comparator.comparingDouble(pos -> reader == null ? 0 : pos.distSqr(reader.blockPosition()))).orElse(mid());
			}
			case "star" -> star();
			case "hold" -> s.here().getBoolean("cut") ? breaker() : mid();
			case "book" -> book();
			default -> mid();
		};
	}

	@Override
	protected int[] count(Scene s, String step) {
		return switch (step) {
			case "garlands", "hold" -> new int[]{Integer.bitCount(s.data().getInt("lit")), GARLANDS};
			default -> null;
		};
	}

	@Override
	protected void clean(Scene s) {
		clear(s);
	}

	@Override
	protected void reward(Scene s) {
		// перемотка командой: считаем, что вписали сторожем
		String name = ENDS.get(Math.min(1, s.data().getInt("end")));
		s.chapter.ungift("end.cross");
		for (String old : ENDS) {
			s.chapter.ungift("end." + old);
		}
		s.chapter.gift("end." + name);
		s.chapter.ungift("voice.kept");
		s.chapter.unmute();
		News.topic("two.news.end." + name);
		if (name.equals("keeper")) {
			s.chapter.haven(CITY, true);
			if (ru.slaviki.horror.park.Atlas.live(s.level, post())) {
				Dummy.remove(s.level, "keeper", post(), 6);
				Dummy.put(s.level, "keeper", post().getBottomCenter(), 90, false);
			}
			s.radio(200, "vera", "midnight.keeper.end");
		} else {
			s.chapter.away(s.day() + 7);
			s.radio(200, "peak", "midnight.voice.end");
		}
		s.slip(name.equals("keeper") ? "vera8" : "vera9");
	}
}
