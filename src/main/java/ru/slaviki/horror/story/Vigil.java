package ru.slaviki.horror.story;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import ru.slaviki.horror.intruder.DryWatch;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.OutcastAct;
import ru.slaviki.horror.intruder.SecondClickAct;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.intruder.path.Reach;
import ru.slaviki.horror.night.Night;

/**
 * Место за столом: одна история на мир, три вечера и утро. Сперва дверь щёлкает лишний раз, потом за замыкающим идёт ещё кто-то,
 * потом «Гущин» спрашивает, всех ли пересчитали. Ответ решает, сядет ли он за стол. Нет условий - ждёт молча, нигде об этом не говоря.
 */
public final class Vigil extends SavedData {
	/** Второй щелчок, сухая вахта, вопрос Гущина, лишний за столом, всё */
	public enum Step { CLICK, DRY, COUNT, SEATED, DONE }

	/** Чем кончилось: раскусили сразу, выгнали из-за стола, не ответили и он отстал */
	public enum End { NONE, EXPOSED, MENDED, LOST }

	private static final Logger LOG = LogUtils.getLogger();
	private static final int DAY = 24000;
	/** К эфиру уже привыкли: два первых сообщения всегда правда */
	private static final int LETTERS = 3;
	private static final int DAWN = 23200, DUSK = 11500;
	/** Рядом с вышкой, но не внутри: значит, вернулись не все */
	private static final int AROUND = 64;
	/** Вошли и огляделись; а если давно сидят дома, это уже не возвращение */
	private static final int SETTLED = 20 * 5, RETURNED = 20 * 60 * 5;
	/** Под землёй не меньше минуты: в погреб спускались не в шахту */
	private static final int BELOW = 60;
	/** Вышки нет, люк всегда закрыт, в шахту не ходят, играет один: через столько история идёт дальше без этого вечера */
	private static final int PATIENCE = DAY * 4;
	/** Сколько вечеров он спрашивает без ответа и сколько сидит за столом */
	private static final int ASKS = 2, SITS = 3;

	/** Щелчок, который напечатает терминал */
	private record Click(int tower, long time, int people) {
	}

	private Step step = Step.CLICK;
	private End end = End.NONE;
	/** Игровое время последней сцены, -1 - ещё не было */
	private long at = -1;
	/** С какого времени ждёт условий для нынешней ступени, -1 - ещё не ждёт */
	private long since = -1;
	private int tries;
	private Click click;
	/** Лист у развилки уже лежит */
	private boolean laid;
	/** День, утром которого сводка называет, сколько за столом; -1 - нечего называть */
	private long roll = -1;
	private boolean printed, spoken;
	/** Ночь, которую он простоит снаружи; -1 - не стоит */
	private long out = -1;
	/** Листы, которые вытолкнет лента терминала */
	private final List<String> slips = new ArrayList<>();

	// только на этот запуск
	private long outside = Long.MIN_VALUE / 2;
	private final Map<UUID, Integer> below = new HashMap<>();
	private BlockPos fork;
	private UUID last;
	/** Почему отложено: в дневник одно и то же не повторяет */
	private String said = "";

	public static Vigil of(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Vigil::new, Vigil::load, null), "slaviki_vigil");
	}

	public Step step() {
		return step;
	}

	public End end() {
		return end;
	}

	/** История кончилась: пропущенные листы лежат вместе с остальными */
	public boolean over() {
		return step == Step.DONE;
	}

	/** Лишний за столом в сводке этого дня */
	boolean guest(long day) {
		return step == Step.SEATED && roll >= 0 && day >= roll;
	}

	// ---------- раз в секунду ----------

	void tick(ServerLevel level, Story story) {
		long now = level.getDayTime();
		if (at > now) {
			at = now;       // время перевели назад: не ждать же его снова неделю
			since = -1;
			setDirty();
		}
		if (story.won() && step != Step.DONE) {
			finish(End.LOST);
		}
		if (story.finale().active()) {
			return;
		}
		morning(level, now);
		stands(level, now);
		if (!due(level, story)) {
			return;
		}
		if (since < 0 || since > now) {
			since = now;
			setDirty();
		}
		if (step != Step.COUNT && step != Step.SEATED && now - since >= PATIENCE) {
			long before = at;
			go(step == Step.CLICK ? Step.DRY : Step.COUNT, now);
			at = before;
			return;
		}
		switch (step) {
			case CLICK -> click(level, now);
			case DRY -> dry(level, story, now);
			default -> {
			}
		}
	}

	/** Второй акт, эфир уже знаком и с прошлой сцены минули сутки */
	private boolean due(ServerLevel level, Story story) {
		return step != Step.DONE && story.act() >= 2 && story.shift().count() >= LETTERS && (at < 0 || level.getDayTime() - at >= DAY);
	}

	private void go(Step next, long now) {
		LOG.info("Место за столом: {} -> {}", step, next);
		step = next;
		at = now;
		since = -1;
		tries = 0;
		setDirty();
	}

	private void finish(End how) {
		LOG.info("Место за столом: {} -> конец, {}", step, how);
		step = Step.DONE;
		end = how;
		setDirty();
	}

	/** Для команды и съёмки: начать с этой ступени, будто сутки уже прошли */
	boolean force(ServerLevel level, String name) {
		Step next = named(Step.class, name, null);
		if (next == null) {
			return false;
		}
		go(next, level.getDayTime());
		at = -1;
		end = End.NONE;
		out = -1;
		click = null;
		laid = false;
		slips.clear();
		roll = next == Step.SEATED ? Story.day(level) : -1;
		printed = spoken = false;
		if (next == Step.SEATED) {
			slips.add(Notes.SEAT);
		}
		return true;
	}

	private static List<ServerPlayer> people(ServerLevel level) {
		return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
	}

	// ---------- второй щелчок ----------

	private void click(ServerLevel level, long now) {
		long time = Math.floorMod(now, DAY), tick = level.getGameTime();
		List<ServerPlayer> all = people(level);
		Towers.Tower tower = all.isEmpty() ? null : gathered(level, all);
		if (tower == null) {
			outside = tick;
			return;
		}
		if (time < DUSK || time > DAWN - 1200 || tick - outside < SETTLED || tick - outside > RETURNED || tick / 20 % 5 != 0) {
			return;
		}
		Director director = Director.of(level.getServer());
		ServerPlayer one = all.stream().min(Comparator.comparingDouble(p -> p.distanceToSqr(tower.at().getCenter()))).orElse(null);
		if (director == null || one == null || director.body() != null) {
			return;
		}
		String problem = director.play(SecondClickAct.ID, one, false);
		if (problem == null) {
			outside = Long.MIN_VALUE / 2;       // спугнули - ждёт следующего возвращения, а не приходит через минуту снова
		} else if (!problem.equals(said)) {
			said = problem;
			LOG.info("Второй щелчок отложен: {}", problem);
		}
	}

	/** Вышка со связью, где собрались все, кто поблизости; далеко ушедшие не в счёт, но одного из группы мало. null - не собрались */
	private static Towers.Tower gathered(ServerLevel level, List<ServerPlayer> all) {
		for (Towers.Tower tower : Towers.of(level).all()) {
			if (tower.terminals.isEmpty() || !tower.talks() || !ru.slaviki.horror.park.Atlas.live(level, tower.at())) {
				continue;
			}
			int in = Towers.inside(level, tower).size();
			long near = all.stream().filter(p -> Math.hypot(p.getX() - tower.at().getX(), p.getZ() - tower.at().getZ()) < AROUND).count();
			if (in >= Math.min(2, all.size()) && in == near) {
				return tower;
			}
		}
		return null;
	}

	/** Дверь щёлкнула второй раз. Утром это напечатает терминал: сколько было людей, столько и осталось */
	public void clicked(ServerLevel level, Towers.Tower tower, int people) {
		if (step != Step.CLICK) {
			return;
		}
		click = new Click(tower.id, level.getDayTime(), Math.clamp(people, 1, 6));
		go(Step.DRY, level.getDayTime());
	}

	// ---------- сухая вахта ----------

	private void dry(ServerLevel level, Story story, long now) {
		if (!laid) {
			lay(level, story);
		}
		if (last != null) {
			// пошёл следом: сцена была, только если дошёл
			if (DryWatch.beside(level, last)) {
				last = null;
				go(Step.COUNT, now);
			} else if (!DryWatch.walks(level)) {
				last = null;
			}
			return;
		}
		List<ServerPlayer> all = people(level);
		for (ServerPlayer player : all) {
			int was = below.getOrDefault(player.getUUID(), 0);
			if (under(level, player)) {
				below.put(player.getUUID(), was + 1);
				continue;
			}
			if (was == 0 || !level.canSeeSky(player.blockPosition().above())) {
				continue;       // на лестнице наверх: ещё не вышел
			}
			below.remove(player.getUUID());
			if (was >= BELOW && closing(level, player, all) && (laid || now - since >= DAY) && DryWatch.clue(level, player) != null
					&& DryWatch.follow(level, player) == null) {
				last = player.getUUID();
				return;
			}
		}
	}

	private static boolean under(ServerLevel level, ServerPlayer player) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - player.getBlockY() > 8;
	}

	/** Замыкающий: внизу никого, а впереди кто-то есть */
	private static boolean closing(ServerLevel level, ServerPlayer player, List<ServerPlayer> all) {
		return all.stream().anyMatch(p -> p != player && p.distanceTo(player) < 96)
				&& all.stream().noneMatch(p -> p != player && under(level, p) && Math.hypot(p.getX() - player.getX(), p.getZ() - player.getZ()) < 96);
	}

	/** Лист ложится на развилке, через которую уже ходили, и только когда там никого */
	private void lay(ServerLevel level, Story story) {
		if (story.notes().contains(Notes.id(Notes.FORK))) {
			laid = true;
			setDirty();
			return;
		}
		if (fork == null || level.getGameTime() / 20 % 5 == 0) {
			for (ServerPlayer player : people(level)) {
				if (under(level, player) && !level.canSeeSky(player.blockPosition()) && forks(level, player.blockPosition())) {
					fork = player.blockPosition();
				}
			}
		}
		if (fork == null || !level.isPositionEntityTicking(fork) || !level.getFluidState(fork).isEmpty() || Sight.nearest(level, Vec3.atBottomCenterOf(fork)) < 12
				|| Sight.anyoneSees(level, Vec3.atBottomCenterOf(fork))) {
			return;
		}
		sheet(level, Vec3.atBottomCenterOf(fork).add(0, .1, 0), Notes.FORK);
		laid = true;
		setDirty();
	}

	/** Отсюда расходятся хотя бы три хода. В открытой пещере дорога везде, и это не развилка */
	static boolean forks(ServerLevel level, BlockPos at) {
		List<Double> ways = Reach.around(level, at, 7).stream().filter(s -> s.steps() >= 6 && s.at().distanceTo(Vec3.atBottomCenterOf(at)) > 3.5)
				.map(s -> Math.atan2(s.at().z - at.getZ() - .5, s.at().x - at.getX() - .5)).sorted().toList();
		int gaps = 0;
		for (int i = 0; i < ways.size(); i++) {
			double next = i + 1 < ways.size() ? ways.get(i + 1) : ways.getFirst() + Math.PI * 2;
			gaps += next - ways.get(i) > Math.toRadians(45) ? 1 : 0;
		}
		return gaps >= 3;
	}

	private static void sheet(ServerLevel level, Vec3 at, String place) {
		ItemStack stack = new ItemStack(StoryInit.NOTE);
		stack.set(StoryInit.NOTE_PLACE, place);
		ItemEntity sheet = new ItemEntity(level, at.x, at.y, at.z, stack, 0, 0, 0);
		sheet.setUnlimitedLifetime();
		level.addFreshEntity(sheet);
	}

	// ---------- вопрос Гущина ----------

	/** Что сегодня вместо обычного сообщения: 0 - первый вопрос, 1 - вопрос из-за стола, -1 - ничего. streak - сколько лжи подряд, см. Shift */
	int letter(ServerLevel level, Story story, long day, int streak) {
		boolean asks = step == Step.COUNT && due(level, story) || step == Step.SEATED && roll >= 0 && day >= roll;
		if (!asks || streak <= -3) {
			return -1;      // четвёртой лжи подряд не бывает и ради этого
		}
		if (tries >= (step == Step.COUNT ? ASKS : SITS)) {
			finish(End.LOST);
			return -1;
		}
		tries++;
		at = level.getDayTime();
		setDirty();
		return step == Step.COUNT ? 0 : 1;
	}

	/** true - ему сказали «принято»: этой ночью он получил своё и никого не тронет */
	boolean answered(ServerLevel level, Story story, boolean took) {
		long day = Story.day(level);
		if (step != Step.COUNT && step != Step.SEATED) {
			return false;
		}
		roll = day + 1;
		printed = spoken = false;
		setDirty();
		if (took) {
			if (step == Step.COUNT) {
				go(Step.SEATED, level.getDayTime());
				slips.add(Notes.SEAT);
			}
			story.extra(level);
			return true;
		}
		finish(step == Step.COUNT ? End.EXPOSED : End.MENDED);
		if (end == End.EXPOSED) {
			roll = -1;      // за стол не садился: и называть нечего
		}
		out = day;
		return false;
	}

	/** Не приняли: до рассвета стоит под окнами, ближе не подходит */
	private void stands(ServerLevel level, long now) {
		if (out < 0) {
			return;
		}
		if (Night.day(now) != out || Math.floorMod(now, DAY) > DAWN - 1200) {
			out = -1;
			setDirty();
			return;
		}
		Director director = Director.of(level.getServer());
		if (Night.daylight(now) > .5f || level.getGameTime() / 20 % 5 != 0 || director == null || director.body() != null) {
			return;
		}
		for (ServerPlayer player : people(level)) {
			if (director.play(OutcastAct.ID, player, false) == null) {
				return;
			}
		}
	}

	/** Дошёл и встал под окнами: второй раз за ночь не придёт. Спугнули по дороге - попробует ещё */
	public void stood() {
		out = -1;
		setDirty();
	}

	// ---------- утро ----------

	private void morning(ServerLevel level, long now) {
		if (click != null && now >= Math.floorDiv(click.time, DAY) * DAY + DAWN) {
			Towers.Tower tower = Towers.of(level).all().stream().filter(t -> t.id == click.tower).findFirst().orElse(null);
			if (tower == null || tower.talks()) {
				if (tower != null) {
					print(level, tower, click.time, "#click_" + click.people + " " + clock(click.time));
				}
				slips.add(Notes.CLICK);
				click = null;
				setDirty();
			}
		}
		if (roll >= 0 && Night.day(now) == roll && !printed) {
			Towers.Tower tower = desk(level);
			if (tower != null) {
				int people = people(level).size() + (guest(roll) ? 1 : 0);
				print(level, tower, now, "#roll " + people);
				printed = true;
				setDirty();
			}
		}
		if (!slips.isEmpty()) {
			Towers.Tower tower = desk(level);
			if (tower != null) {
				String place = slips.removeFirst();
				setDirty();
				if (!Story.of(level).notes().contains(Notes.id(place))) {
					BlockPos at = tower.at();
					BlockState state = level.getBlockState(at);
					BlockPos front = state.hasProperty(DeviceBlock.FACING) ? at.relative(state.getValue(DeviceBlock.FACING)) : at.above();
					sheet(level, Vec3.atCenterOf(front), place);
				}
			}
		}
	}

	/** Включённый терминал, рядом с которым кто-то есть */
	private static Towers.Tower desk(ServerLevel level) {
		return Towers.of(level).all().stream().filter(t -> !t.terminals.isEmpty() && t.talks() && ru.slaviki.horror.park.Atlas.live(level, t.at()) && Sight.nearest(level, t.at().getCenter()) < 32).findFirst().orElse(null);
	}

	private static void print(ServerLevel level, Towers.Tower tower, long time, String line) {
		Towers.of(level).write(level, tower, time, "", line);
		if (ru.slaviki.horror.park.Atlas.live(level, tower.at())) {
			level.playSound(null, tower.at(), StoryInit.TAPE, SoundSource.BLOCKS, 1, 1);
		}
	}

	private static String clock(long time) {
		int minutes = (int) (Math.floorMod(time + 6000, DAY) * 60L / 1000);
		return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
	}

	/** Утренняя сводка: читает станция, один раз. true - пора и ещё не читала */
	boolean speaks(long day) {
		return roll >= 0 && day == roll && !spoken;
	}

	void spoke() {
		spoken = true;
		setDirty();
	}

	// ---------- сохранение ----------

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putString("Step", step.name());
		tag.putString("End", end.name());
		tag.putLong("At", at);
		tag.putLong("Since", since);
		tag.putInt("Tries", tries);
		if (click != null) {
			tag.putInt("ClickTower", click.tower);
			tag.putLong("ClickTime", click.time);
			tag.putInt("ClickPeople", click.people);
		}
		tag.putBoolean("Laid", laid);
		tag.putLong("Roll", roll);
		tag.putBoolean("Printed", printed);
		tag.putBoolean("Spoken", spoken);
		tag.putLong("Out", out);
		ListTag list = new ListTag();
		slips.forEach(place -> list.add(StringTag.valueOf(place)));
		tag.put("Slips", list);
		return tag;
	}

	static Vigil load(CompoundTag tag, HolderLookup.Provider registries) {
		Vigil vigil = new Vigil();
		vigil.step = named(Step.class, tag.getString("Step"), Step.CLICK);
		vigil.end = named(End.class, tag.getString("End"), End.NONE);
		vigil.at = tag.getLong("At");
		vigil.since = tag.getLong("Since");
		vigil.tries = tag.getInt("Tries");
		if (tag.contains("ClickTower")) {
			vigil.click = new Click(tag.getInt("ClickTower"), tag.getLong("ClickTime"), tag.getInt("ClickPeople"));
		}
		vigil.laid = tag.getBoolean("Laid");
		vigil.roll = tag.getLong("Roll");
		vigil.printed = tag.getBoolean("Printed");
		vigil.spoken = tag.getBoolean("Spoken");
		vigil.out = tag.getLong("Out");
		for (Tag each : tag.getList("Slips", Tag.TAG_STRING)) {
			vigil.slips.add(each.getAsString());
		}
		return vigil;
	}

	private static <E extends Enum<E>> E named(Class<E> type, String name, E otherwise) {
		return EnumSet.allOf(type).stream().filter(each -> each.name().equals(name)).findFirst().orElse(otherwise);
	}
}
