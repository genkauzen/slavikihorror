package ru.slaviki.horror.two;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Atlas;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Lead;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;

/**
 * Вторая глава, одна на мир: какое главное дело идёт и на каком шаге, какие побочные открыты, что найдено и где были.
 * Начинается на следующее утро после победы в первой главе. Сама сюжета не знает, его пишут {@link Mission}.
 */
public final class Chapter extends SavedData {
	private static final Logger LOG = LogUtils.getLogger();
	/** Клетка разведанной карты и сколько их в стороне */
	public static final int CELL = 64, CELLS = 72;
	/** Передышка между главными делами и сколько побочных живёт сразу */
	private static final int REST = 20 * 60 * 4, SIDES = 3;
	/** До точки можно дотянуться, если кликнул не дальше этого от неё */
	static final double REACH = 1.6;
	private static final int HOT = 48, ROADS = 140, STRAY = 90;

	private boolean begun;
	private long wonSeen = -1, restUntil, debtDay = -1, awayUntil = -1;
	private Run main;
	private final Map<String, Run> side = new LinkedHashMap<>();
	private final Set<String> closed = new LinkedHashSet<>(), gifts = new LinkedHashSet<>(), places = new LinkedHashSet<>(), leaves = new LinkedHashSet<>(), clues = new LinkedHashSet<>();
	private final Set<Place> havens = new HashSet<>();
	private final Map<UUID, String> track = new HashMap<>();
	private final Map<UUID, Place> way = new HashMap<>();
	private final Deque<Shift.Sign> debts = new ArrayDeque<>();
	private final BitSet seen = new BitSet();
	private ListTag lines = new ListTag();
	/** Растёт от каждого сделанного шага: по нему строка цели зачёркивает старое */
	private int done;

	// ---------- до перезапуска ----------

	private record Line(long at, Component text, UUID to) {
	}

	private record Later(long at, Mission mission, Consumer<Scene> what) {
	}

	private record Pending(String mission, int step, int options, BlockPos at) {
	}

	private record Path(Place to, List<BlockPos> dots) {
	}

	private record Lamp(long at, BlockPos pos) {
	}

	private final List<Line> queue = new ArrayList<>();
	private final List<Lamp> lamps = new ArrayList<>();
	private final List<Later> laters = new ArrayList<>();
	private final Map<UUID, Pending> asked = new HashMap<>();
	private final Map<UUID, List<BlockPos>> hot = new HashMap<>();
	private final Map<UUID, Path> roads = new HashMap<>();
	private final Set<String> failed = new HashSet<>();

	public static Chapter of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Chapter::new, Chapter::load, null), TwoInit.ID);
	}

	// ---------- что спрашивают другие части ----------

	public boolean begun() {
		return begun;
	}

	/** Идёт ли это дело на этом шаге */
	public boolean at(String mission, String step) {
		return runs().stream().anyMatch(run -> run.mission.id.equals(mission) && run.step().equals(step));
	}

	/** Отметка в памяти нынешнего шага дела */
	public boolean marked(String mission, String key) {
		return runs().stream().anyMatch(run -> run.mission.id.equals(mission) && run.here.getBoolean(key));
	}

	/** Подарок закрытого дела, например car_radio или finder */
	public boolean has(String gift) {
		return gifts.contains(gift);
	}

	public boolean closed(String mission) {
		return closed.contains(mission);
	}

	/** Тёплый дом: сюда он не входит, пока держит котёл */
	public static boolean haven(ServerLevel level, BlockPos pos) {
		Chapter chapter = of(level.getServer());
		if (chapter.havens.isEmpty() || level != level.getServer().overworld()) {
			return false;
		}
		Place place = Atlas.place(pos.getX(), pos.getZ());
		return place != null && chapter.havens.contains(place);
	}

	/** Сюда он не ломится: ни в двери, ни в окна, ни к камерам. Кедровка, котельная в ночь мороза и площадь под светом ёлки */
	public static boolean safe(ServerLevel level, BlockPos pos) {
		return haven(level, pos) || ru.slaviki.horror.two.cases.Heat.holds(level, pos);
	}

	/** Котёл остановили или затопили снова */
	public void haven(Place place, boolean warm) {
		if (warm ? havens.add(place) : havens.remove(place)) {
			setDirty();
		}
	}

	public void gift(String gift) {
		gifts.add(gift);
		setDirty();
	}

	public void ungift(String gift) {
		if (gifts.remove(gift)) {
			setDirty();
		}
	}

	/** Голос вернулся ко всем, кто его отдавал, даже если их сейчас нет в игре */
	public void unmute() {
		if (gifts.removeIf(gift -> gift.startsWith("mute."))) {
			setDirty();
		}
	}

	/** Этот человек отдал голос: он не пишет в терминал и не говорит в рацию, а Intruder больше не говорит им */
	public static boolean mute(MinecraftServer server, UUID who) {
		return server != null && of(server).gifts.contains("mute." + who);
	}

	/** Может ли он говорить голосом этого человека и ходить с его лицом. После конца «отдали голос» - ничьим */
	public static boolean copies(MinecraftServer server, UUID who) {
		return server == null || !of(server).gifts.contains("end.voice") && !mute(server, who);
	}

	/** Вторая глава кончилась так, что он не приходит: сидит сторожем или ушёл на несколько дней */
	public static boolean free(ServerLevel level) {
		Chapter chapter = of(level.getServer());
		return chapter.gifts.contains("end.keeper") || Night.day(level.getDayTime()) < chapter.awayUntil;
	}

	/** Ушёл из леса до этого дня */
	public void away(long day) {
		awayUntil = day;
		setDirty();
	}

	/** Линия на карте журнала */
	public void line(int x1, int z1, int x2, int z2) {
		CompoundTag tag = new CompoundTag();
		tag.putIntArray("At", new int[]{x1, z1, x2, z2});
		lines.add(tag);
		setDirty();
	}

	// ---------- ход ----------

	/** null - начать нечего */
	Run start(ServerLevel level, Mission mission) {
		if (mission == null) {
			return null;
		}
		Run run = new Run(mission);
		run.since = level.getGameTime();
		begun = true;
		if (mission.number > 0) {
			if (main != null) {
				guard(level, main, s -> main.mission.clean(s));
			}
			main = run;
		} else {
			side.put(mission.id, run);
		}
		closed.remove(mission.id);
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			TwoNet.send(player, new TwoNet.Banner("case", Component.translatable("two.case." + mission.id), Component.translatable("two.case." + mission.id + ".line")));
		}
		setDirty();
		return run;
	}

	private Mission following() {
		return Missions.all().stream().filter(mission -> mission.number > 0 && !closed.contains(mission.id)).findFirst().orElse(null);
	}

	void move(Scene s, int step) {
		Run run = s.run;
		if (step < 0 || run != main && side.get(run.mission.id) != run) {
			return;      // дело уже закрыли или перемотали
		}
		done++;
		for (ServerPlayer player : s.level.getServer().getPlayerList().getPlayers()) {
			player.playNotifySound(TwoInit.CHIME, SoundSource.PLAYERS, .5f, 1);
		}
		if (step >= run.mission.steps.size()) {
			close(s);
			return;
		}
		run.step = step;
		run.since = s.now;
		run.here = new CompoundTag();
		run.entered = false;
		asked.values().removeIf(ask -> ask.mission.equals(run.mission.id));
		setDirty();
	}

	private void close(Scene s) {
		Mission mission = s.run.mission;
		closed.add(mission.id);
		guard(s.level, s.run, mission::reward);
		guard(s.level, s.run, mission::clean);
		if (s.run == main) {
			main = null;
			restUntil = s.now + REST;
		} else {
			side.remove(mission.id);
			track.values().removeIf(mission.id::equals);
		}
		for (ServerPlayer player : s.level.getServer().getPlayerList().getPlayers()) {
			TwoNet.send(player, new TwoNet.Banner("done", Component.translatable("two.case." + mission.id), Component.translatable("two.case." + mission.id + ".done")));
		}
		setDirty();
	}

	/** Одно сломанное дело не должно закрыть мир друзьям */
	private void guard(ServerLevel level, Run run, Consumer<Scene> what) {
		try {
			what.accept(new Scene(level, this, run));
		} catch (RuntimeException e) {
			if (failed.add(run.mission.id + run.step)) {
				LOG.error("Дело {} споткнулось на шаге {}", run.mission.id, run.step(), e);
			}
		}
	}

	void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (!begun) {
			if (now % 100 == 0) {
				dawn(level);
			}
			return;
		}
		if (level.players().isEmpty()) {
			return;
		}
		if (main == null && now % 100 == 0 && now >= restUntil && Math.floorMod(level.getDayTime(), 24000L) < 10000) {
			start(level, following());
		}
		for (Run run : runs()) {
			if (!run.entered) {
				run.entered = true;
				guard(level, run, s -> run.mission.enter(s, run.step()));
			}
			if (run.entered) {
				guard(level, run, s -> run.mission.tick(s, run.step()));
			}
		}
		speak(level, now);
		burn(level, now);
		if (now % 10 == 0) {
			level.players().forEach(player -> {
				glow(level, player);
				CarRadio.check(this, player);
			});
		}
		if (now % 40 == 7) {
			level.players().forEach(player -> walk(level, player));
			pay(level);
		}
		if (now % 200 == 13 && side.size() < SIDES) {
			for (Mission mission : Missions.all()) {
				if (mission.number == 0 && !closed.contains(mission.id) && !side.containsKey(mission.id) && mission.offered(new Scene(level, this, new Run(mission)))) {
					start(level, mission);
					break;
				}
			}
		}
		if (now % 20 == 0) {
			setDirty();
		}
	}

	/** Глава начинается наутро после победы; мир, где победили давно, ждёт следующего утра */
	private void dawn(ServerLevel level) {
		if (!Atlas.on() || !Story.won(level) || level.players().isEmpty()) {
			return;
		}
		long day = Night.day(level.getDayTime());
		if (wonSeen < 0) {
			wonSeen = day;
			setDirty();
		} else if (day > wonSeen && Math.floorMod(level.getDayTime(), 24000L) < 9000) {
			start(level, following());
		}
	}

	private List<Run> runs() {
		List<Run> all = new ArrayList<>(side.values());
		if (main != null) {
			all.addFirst(main);
		}
		return all;
	}

	private void speak(ServerLevel level, long now) {
		if (!laters.isEmpty()) {
			List<Later> due = laters.stream().filter(later -> later.at <= now).toList();
			laters.removeAll(due);
			for (Later later : due) {
				runs().stream().filter(run -> run.mission == later.mission).forEach(run -> guard(level, run, later.what));
			}
		}
		if (queue.isEmpty()) {
			return;
		}
		List<Line> due = queue.stream().filter(line -> line.at <= now).sorted(Comparator.comparingLong(Line::at)).toList();
		queue.removeAll(due);
		for (Line line : due) {
			// ни у кого нет рации - сюжет всё равно слышно, он не должен молчать из-за забытого предмета
			boolean deaf = level.players().stream().noneMatch(this::hears);
			for (ServerPlayer player : level.players()) {
				if ((line.to == null || line.to.equals(player.getUUID())) && (deaf || line.to != null || hears(player))) {
					player.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .7f, 1);
					player.displayClientMessage(line.text, false);
				}
			}
		}
	}

	private boolean hears(ServerPlayer player) {
		return Shift.hears(player) || gifts.contains("car_radio") && player.isPassenger();
	}

	void say(long at, Component text, UUID to) {
		queue.add(new Line(at, text, to));
	}

	void later(long at, Mission mission, Consumer<Scene> what) {
		laters.add(new Later(at, mission, what));
	}

	/** Зажечь лампу в нужный тик. Не зависит от шага дела: посёлок догорает, даже если дело уже пошло дальше */
	public void light(ServerLevel level, BlockPos pos, long at) {
		lamps.add(new Lamp(at, pos));
	}

	private void burn(ServerLevel level, long now) {
		for (Lamp lamp : lamps.stream().filter(one -> one.at <= now).toList()) {
			lamps.remove(lamp);
			set(level, lamp.pos, true);
		}
	}

	/** Лампа красного камня или уличный фонарь; соседей не трогаем, иначе лампа без сигнала погаснет */
	public static void set(ServerLevel level, BlockPos pos, boolean lit) {
		if (!ru.slaviki.horror.park.Atlas.live(level, pos)) {
			return;
		}
		var state = level.getBlockState(pos);
		if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) != lit) {
			level.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
			level.playSound(null, pos, lit ? TwoInit.HOUSE : StoryInit.BREAKER, SoundSource.BLOCKS, lit ? 1.2f : .8f, 1);
		}
	}

	void debt(Shift.Sign sign) {
		debts.add(sign);
		setDirty();
	}

	/** Вечером он вспоминает одну ошибку */
	private void pay(ServerLevel level) {
		long day = Night.day(level.getDayTime());
		int clock = (int) Math.floorMod(level.getDayTime(), 24000L);
		if (debts.isEmpty() || debtDay == day || clock < 13500 || clock > 20000) {
			return;
		}
		debtDay = day;
		Shift.Sign sign = debts.poll();
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (!here.isEmpty()) {
			Shift.SIGN.invoker().heard(level, sign, sign == Shift.Sign.VISIT ? here.get(level.random.nextInt(here.size())).getUUID() : null);
		}
		setDirty();
	}

	// ---------- точки, которые можно трогать ----------

	private void glow(ServerLevel level, ServerPlayer player) {
		List<BlockPos> near = new ArrayList<>();
		for (Run run : runs()) {
			guard(level, run, s -> run.mission.spots(s, run.step()).values().stream().filter(pos -> pos.closerToCenterThan(player.position(), HOT)).forEach(near::add));
		}
		for (Leaf leaf : Leaf.ALL) {
			if (leaf.place() != null && !leaves.contains(leaf.id()) && leaf.at().closerToCenterThan(player.position(), HOT / 2.)) {
				near.add(leaf.at());
			}
		}
		if (!near.equals(hot.put(player.getUUID(), near))) {
			TwoNet.send(player, new TwoNet.Hot(near.subList(0, Math.min(64, near.size()))));
		}
	}

	/** true - нажатие ушло в сюжет */
	boolean use(ServerPlayer player, BlockPos pos, double reach) {
		if (!begun || player.isSpectator() || !player.isAlive() || player.serverLevel() != player.server.overworld()) {
			return false;
		}
		ServerLevel level = player.serverLevel();
		boolean[] taken = {false};
		for (Run run : runs()) {
			guard(level, run, s -> {
				var near = run.mission.spots(s, run.step()).entrySet().stream().filter(spot -> spot.getValue().distSqr(pos) <= reach * reach)
						.min(Comparator.comparingDouble(spot -> spot.getValue().distSqr(pos))).orElse(null);
				taken[0] = near != null && run.mission.use(s, run.step(), player, near.getKey(), near.getValue());
			});
			if (taken[0]) {
				return true;
			}
		}
		for (Leaf leaf : Leaf.ALL) {
			if (leaf.place() != null && !leaves.contains(leaf.id()) && leaf.at().distSqr(pos) <= REACH * REACH) {
				leaf(player, leaf.id());
				return true;
			}
		}
		return false;
	}

	void chat(ServerPlayer player, String text) {
		for (Run run : runs()) {
			guard(player.server.overworld(), run, s -> run.mission.chat(s, run.step(), player, text));
		}
	}

	void ask(Scene s, ServerPlayer player, String name, int options, BlockPos at, Object... args) {
		asked.put(player.getUUID(), new Pending(s.run.mission.id, s.run.step, options, at));
		CompoundTag tag = new CompoundTag();
		tag.putString("Name", name);
		tag.putInt("Count", options);
		ListTag list = new ListTag();
		for (Object arg : args) {
			list.add(StringTag.valueOf(String.valueOf(arg)));
		}
		tag.put("Args", list);
		TwoNet.send(player, new TwoNet.Ask(tag));
	}

	void leaf(ServerPlayer finder, String id) {
		Leaf leaf = Leaf.get(id);
		if (leaf == null) {
			return;
		}
		if (leaves.add(id)) {
			setDirty();
			for (ServerPlayer player : finder.server.getPlayerList().getPlayers()) {
				if (player != finder) {
					player.displayClientMessage(Component.translatable("two.see.leaf", finder.getDisplayName(), Component.translatable("leaf.slaviki_two." + id)), false);
				}
			}
		}
		TwoNet.send(finder, new TwoNet.Open(id));
	}

	/** Лист сам оказался в журнале: экран ни у кого не открывается */
	void slip(ServerLevel level, String id) {
		if (Leaf.get(id) != null && leaves.add(id)) {
			setDirty();
			for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
				player.displayClientMessage(Component.translatable("two.see.slip", Component.translatable("leaf.slaviki_two." + id)), false);
				player.playNotifySound(StoryInit.PAPER, SoundSource.PLAYERS, .7f, 1);
			}
		}
	}

	void clue(String key) {
		clues.remove(key);
		clues.add(key);
		setDirty();
	}

	void act(ServerPlayer player, int op, int arg, String text) {
		ServerLevel level = player.server.overworld();
		if (!begun) {
			return;
		}
		switch (op) {
			case TwoNet.VIEW -> {
			}
			case TwoNet.TRACK -> {
				if (!side.containsKey(text) || text.equals(track.remove(player.getUUID()))) {
					break;
				}
				track.put(player.getUUID(), text);
			}
			case TwoNet.WAY -> {
				if (arg < 0 || arg >= Place.values().length || Place.values()[arg] == way.get(player.getUUID())) {
					way.remove(player.getUUID());
				} else {
					way.put(player.getUUID(), Place.values()[arg]);
				}
				setDirty();
			}
			case TwoNet.ANSWER -> {
				Pending ask = asked.remove(player.getUUID());
				if (ask == null || arg < 0 || arg >= ask.options || !player.isAlive() || !ask.at.closerToCenterThan(player.position(), 9)) {
					return;
				}
				runs().stream().filter(run -> run.mission.id.equals(ask.mission) && run.step == ask.step)
						.forEach(run -> guard(level, run, s -> run.mission.answer(s, run.step(), player, arg)));
				return;
			}
			case TwoNet.MAP -> {
				for (Run run : runs()) {
					guard(level, run, s -> run.mission.map(s, run.step(), player));
				}
			}
			default -> {
				return;
			}
		}
		TwoNet.send(player, new TwoNet.View(view(player)));
	}

	void left(ServerPlayer player) {
		hot.remove(player.getUUID());
		roads.remove(player.getUUID());
		asked.remove(player.getUUID());
		Holds.drop(player);
	}

	// ---------- карта ----------

	private void walk(ServerLevel level, ServerPlayer player) {
		if (player.isSpectator()) {
			return;
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				int x = Math.floorDiv(player.getBlockX() + dx * 72, CELL) + CELLS / 2, z = Math.floorDiv(player.getBlockZ() + dz * 72, CELL) + CELLS / 2;
				if (x >= 0 && z >= 0 && x < CELLS && z < CELLS) {
					seen.set(z * CELLS + x);
				}
			}
		}
		Place here = Atlas.place(player.getBlockX(), player.getBlockZ());
		if (here != null && places.add(here.id())) {
			for (ServerPlayer friend : level.players()) {
				if (friend.distanceToSqr(player) < 160 * 160) {
					TwoNet.send(friend, new TwoNet.Banner("place", Component.translatable("two.place." + here.id()), Component.translatable("two.place." + here.id() + ".line")));
				}
			}
		}
		if (here != null && here == way.get(player.getUUID())) {
			way.remove(player.getUUID());
		}
		lead(player, goal(level, player));
	}

	/** Дорога к цели. Считается заново, только когда сменилось место или человек ушёл в сторону */
	private void lead(ServerPlayer player, CompoundTag goal) {
		Place to = goal == null || !goal.contains("X") ? null : Atlas.place(goal.getInt("X"), goal.getInt("Z"));
		if (to != null && Math.hypot(player.getX() - to.x, player.getZ() - to.z) < Math.max(ROADS, to.radius + 20)) {
			to = null;
		}
		Path old = roads.get(player.getUUID());
		if (to == null) {
			if (old != null) {
				roads.remove(player.getUUID());
				TwoNet.send(player, new TwoNet.Road(List.of()));
			}
			return;
		}
		if (old != null && old.to == to && old.dots.stream().anyMatch(dot -> Scene.flat(player, dot) < STRAY)) {
			return;
		}
		// с бездорожья ближайшая точка дороги может быть далеко: второй раз за минуту не пересчитываем
		if (old != null && old.to == to && player.level().getGameTime() % 400 > 40) {
			return;
		}
		Path path = new Path(to, Atlas.route(player.blockPosition(), to));
		roads.put(player.getUUID(), path);
		TwoNet.send(player, TwoNet.road(path.dots));
	}

	// ---------- строка цели и журнал ----------

	public int done() {
		return done;
	}

	/** Главная строка; null - глава не идёт */
	public CompoundTag goal(ServerLevel level, ServerPlayer reader) {
		if (!begun) {
			return null;
		}
		BlockPos here = reader == null || reader.level() != level ? level.getSharedSpawnPos() : reader.blockPosition();
		Place to = reader == null ? null : way.get(reader.getUUID());
		CompoundTag tag;
		if (to != null) {
			tag = Lead.make("way." + to.id(), here, new BlockPos(to.x, 64, to.z), -1);
		} else if (main != null) {
			tag = goal(level, main, reader, here);
		} else {
			tag = Lead.make(following() == null ? "over" : "rest", here, null, -1);
		}
		tag.putString("Kind", "two");
		return tag;
	}

	/** Побочное, за которым следит этот человек; null - ни за каким */
	public CompoundTag side(ServerLevel level, ServerPlayer reader) {
		Run run = reader == null ? null : side.get(track.getOrDefault(reader.getUUID(), ""));
		if (run == null) {
			return null;
		}
		CompoundTag tag = goal(level, run, reader, reader.blockPosition());
		tag.putString("Kind", "two");
		return tag;
	}

	private CompoundTag goal(ServerLevel level, Run run, ServerPlayer reader, BlockPos here) {
		CompoundTag[] tag = {Lead.make(run.mission.id + "." + run.step(), here, null, -1)};
		guard(level, run, s -> {
			tag[0] = Lead.make(run.mission.id + "." + run.step(), here, run.mission.target(s, run.step(), reader), -1);
			int[] count = run.mission.count(s, run.step());
			if (count != null) {
				tag[0].putInt("Have", count[0]);
				tag[0].putInt("Goal", count[1]);
			}
		});
		return tag[0];
	}

	CompoundTag view(ServerPlayer reader) {
		ServerLevel level = reader.server.overworld();
		CompoundTag tag = new CompoundTag();
		tag.putBoolean("Begun", begun);
		tag.put("Goal", goal(level, reader));
		if (main != null) {
			tag.putString("Main", main.mission.id);
			tag.putInt("Step", main.step);
			tag.putInt("Steps", main.mission.steps.size());
		}
		ListTag sides = new ListTag();
		for (Run run : side.values()) {
			CompoundTag one = goal(level, run, reader, reader.blockPosition());
			one.putString("Case", run.mission.id);
			one.putBoolean("Tracked", run.mission.id.equals(track.get(reader.getUUID())));
			sides.add(one);
		}
		tag.put("Side", sides);
		tag.put("Closed", strings(closed));
		tag.put("Leaves", strings(leaves));
		tag.put("Clues", strings(clues));
		tag.put("Places", strings(places));
		tag.putLongArray("Seen", seen.toLongArray());
		tag.putInt("Way", way.containsKey(reader.getUUID()) ? way.get(reader.getUUID()).ordinal() : -1);
		ListTag drawn = lines.copy();
		if (!drawn.isEmpty() && drawn.size() > 1 && reader.level() == level) {
			// третью линию никто не ловил
			CompoundTag third = new CompoundTag();
			third.putIntArray("At", new int[]{Place.NIZHNIE.x, Place.NIZHNIE.z, reader.getBlockX(), reader.getBlockZ()});
			third.putBoolean("His", true);
			drawn.add(third);
		}
		tag.put("Lines", drawn);
		ListTag friends = new ListTag();
		for (ServerPlayer friend : level.players()) {
			if (friend != reader && !friend.isSpectator()) {
				CompoundTag one = new CompoundTag();
				one.putString("Name", friend.getScoreboardName());
				one.putInt("X", friend.getBlockX());
				one.putInt("Z", friend.getBlockZ());
				friends.add(one);
			}
		}
		tag.put("Friends", friends);
		return tag;
	}

	// ---------- команды ----------

	/** Следующий шаг, а если дел нет - следующее дело */
	String skip(ServerLevel level) {
		if (main == null) {
			Run run = start(level, following());
			return run == null ? "дел больше нет" : status();
		}
		guard(level, main, s -> move(s, main.step + 1));
		return status();
	}

	String jump(ServerLevel level, String id, String step) {
		Mission mission = Missions.get(id);
		if (mission == null) {
			return "нет такого дела: " + id;
		}
		if (mission.number > 0) {
			// всё, что раньше, считается сделанным, с наградами
			for (Mission old : Missions.all()) {
				if (old.number > 0 && old.number < mission.number && closed.add(old.id)) {
					guard(level, new Run(old), old::reward);
				}
			}
		}
		Run run = start(level, mission);
		run.step = Math.max(0, mission.steps.indexOf(step));
		return status();
	}

	/** Отладка: что сейчас можно тронуть; spot не пуст - подойти и тронуть */
	String poke(ServerPlayer player, String spot) {
		ServerLevel level = player.server.overworld();
		StringBuilder all = new StringBuilder();
		for (Run run : runs()) {
			guard(level, run, s -> run.mission.spots(s, run.step()).forEach((name, pos) -> {
				if (name.equals(spot)) {
					player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + 1.5, 180, 20);
					run.mission.use(s, run.step(), player, name, pos);
				}
				all.append(name).append(' ').append(pos.toShortString()).append("; ");
			}));
		}
		return all.isEmpty() ? "трогать нечего" : all.toString();
	}

	void reset(ServerLevel level) {
		for (Run run : runs()) {
			guard(level, run, run.mission::clean);
		}
		begun = false;
		wonSeen = awayUntil = -1;
		main = null;
		side.clear();
		for (Set<?> set : List.of(closed, gifts, places, leaves, clues, havens)) {
			set.clear();
		}
		track.clear();
		way.clear();
		debts.clear();
		queue.clear();
		laters.clear();
		lamps.clear();
		lines = new ListTag();
		setDirty();
	}

	String status() {
		return (begun ? "идёт" : "не началась") + ", главное: " + (main == null ? "нет" : main.mission.id + "." + main.step() + " (" + (main.step + 1) + " из " + main.mission.steps.size() + ") " + main.here)
				+ ", побочные: " + side.keySet() + ", закрыты: " + closed + ", подарки: " + gifts + ", долгов: " + debts.size();
	}

	// ---------- сохранение ----------

	private static ListTag strings(Set<String> all) {
		ListTag list = new ListTag();
		all.forEach(one -> list.add(StringTag.valueOf(one)));
		return list;
	}

	private static void read(CompoundTag tag, String key, Set<String> into) {
		for (Tag one : tag.getList(key, Tag.TAG_STRING)) {
			into.add(one.getAsString());
		}
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putBoolean("Begun", begun);
		tag.putLong("WonSeen", wonSeen);
		tag.putLong("Rest", restUntil);
		tag.putLong("DebtDay", debtDay);
		tag.putLong("Away", awayUntil);
		tag.putInt("Done", done);
		if (main != null) {
			tag.put("Main", main.save());
		}
		ListTag sides = new ListTag();
		side.values().forEach(run -> sides.add(run.save()));
		tag.put("Side", sides);
		tag.put("Closed", strings(closed));
		tag.put("Gifts", strings(gifts));
		tag.put("Places", strings(places));
		tag.put("Leaves", strings(leaves));
		tag.put("Clues", strings(clues));
		ListTag warm = new ListTag();
		havens.forEach(place -> warm.add(StringTag.valueOf(place.name())));
		tag.put("Havens", warm);
		ListTag owed = new ListTag();
		debts.forEach(sign -> owed.add(StringTag.valueOf(sign.name())));
		tag.put("Debts", owed);
		tag.putLongArray("Seen", seen.toLongArray());
		tag.put("Lines", lines.copy());
		CompoundTag tracks = new CompoundTag(), ways = new CompoundTag();
		track.forEach((id, mission) -> tracks.putString(id.toString(), mission));
		way.forEach((id, place) -> ways.putString(id.toString(), place.name()));
		tag.put("Track", tracks);
		tag.put("Ways", ways);
		return tag;
	}

	static Chapter load(CompoundTag tag, HolderLookup.Provider registries) {
		Chapter chapter = new Chapter();
		chapter.begun = tag.getBoolean("Begun");
		chapter.wonSeen = tag.contains("WonSeen") ? tag.getLong("WonSeen") : -1;
		chapter.restUntil = tag.getLong("Rest");
		chapter.debtDay = tag.contains("DebtDay") ? tag.getLong("DebtDay") : -1;
		chapter.awayUntil = tag.contains("Away") ? tag.getLong("Away") : -1;
		chapter.done = tag.getInt("Done");
		chapter.main = tag.contains("Main") ? Run.load(tag.getCompound("Main")) : null;
		for (Tag one : tag.getList("Side", Tag.TAG_COMPOUND)) {
			Run run = Run.load((CompoundTag) one);
			if (run != null) {
				chapter.side.put(run.mission.id, run);
			}
		}
		read(tag, "Closed", chapter.closed);
		read(tag, "Gifts", chapter.gifts);
		read(tag, "Places", chapter.places);
		read(tag, "Leaves", chapter.leaves);
		read(tag, "Clues", chapter.clues);
		for (Tag one : tag.getList("Havens", Tag.TAG_STRING)) {
			Place place = place(one.getAsString());
			if (place != null) {
				chapter.havens.add(place);
			}
		}
		for (Tag one : tag.getList("Debts", Tag.TAG_STRING)) {
			for (Shift.Sign sign : Shift.Sign.values()) {
				if (sign.name().equals(one.getAsString())) {
					chapter.debts.add(sign);
				}
			}
		}
		chapter.seen.or(BitSet.valueOf(tag.getLongArray("Seen")));
		chapter.lines = tag.getList("Lines", Tag.TAG_COMPOUND).copy();
		CompoundTag tracks = tag.getCompound("Track"), ways = tag.getCompound("Ways");
		for (String id : tracks.getAllKeys()) {
			chapter.track.put(UUID.fromString(id), tracks.getString(id));
		}
		for (String id : ways.getAllKeys()) {
			Place place = place(ways.getString(id));
			if (place != null) {
				chapter.way.put(UUID.fromString(id), place);
			}
		}
		return chapter;
	}

	private static Place place(String name) {
		for (Place place : Place.values()) {
			if (place.name().equals(name)) {
				return place;
			}
		}
		return null;
	}
}
