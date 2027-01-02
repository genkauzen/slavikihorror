package ru.slaviki.horror.story;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stat;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.tags.ItemTags;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.cases.Cases;

/** История мира: акт, дела, поручение дня, записки, три вещи и финал. Одна на всех игроков, лежит в Верхнем мире. */
public final class Story extends SavedData {
	public interface ActChanged {
		void changed(ServerLevel level, int act);
	}

	/** Начался новый акт (2, 3, 4) */
	public static final Event<ActChanged> ACT = EventFactory.createArrayBacked(ActChanged.class, all -> (level, act) -> {
		for (ActChanged each : all) {
			each.changed(level, act);
		}
	});
	private static final int STEP = 20;
	private static final int HELLO = 20 * 10;
	/** Столько записок хватает, чтобы понять, где замок */
	private static final int CLUES = 7;

	private int act = 1;
	private boolean won;
	private final Set<Task> done = EnumSet.noneOf(Task.class);
	/** Больше всего вышек, живших одновременно */
	private int most;
	private final Set<Integer> notes = new LinkedHashSet<>();
	private final Set<Relic> relics = EnumSet.noneOf(Relic.class);
	private final Map<Relic, UUID> placed = new EnumMap<>(Relic.class);
	/** Вернулись после провала, но отдать пока некому */
	private final List<Relic> owed = new ArrayList<>();
	private final Set<UUID> met = new HashSet<>();
	/** Плита в замке, как только её нашли */
	private BlockPos tomb;
	private final Finale finale = new Finale();
	private final Shift shift = new Shift();
	private final Duty duty = new Duty();
	private final Dossier dossier = new Dossier();
	private final Board board = new Board();
	private long wonDay = -1;
	private long postLineDay = -1;
	private boolean heardRestored;

	private Errand errand;
	private long errandDay;
	private int errandCount;
	private final Set<Integer> errandSeen = new HashSet<>();
	private final Deque<Errand> recent = new ArrayDeque<>();

	/** Какое побочное дело кому показано и что кому послано строкой цели; только на этот запуск, см. Goals */
	final Map<UUID, String> shown = new java.util.HashMap<>();
	final Map<UUID, CompoundTag> sent = new java.util.HashMap<>();

	long errandDay() {
		return errandDay;
	}

	public static Story of(ServerLevel level) {
		return of(level.getServer());
	}

	public static Story of(MinecraftServer server) {
		Story story = server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Story::new, Story::load, null), "slaviki_story");
		if (story.shift.cases == null) {
			story.shift.cases = Cases.of(server);
		}
		return story;
	}

	/** Текущий акт, 1-4. После победы остаётся 4, см. {@link #won}. */
	public static int act(ServerLevel level) {
		return of(level).act;
	}

	public static boolean won(ServerLevel level) {
		return of(level).won;
	}

	public static long day(ServerLevel level) {
		return Night.day(level.getServer().overworld().getDayTime());
	}

	public int act() {
		return act;
	}

	public boolean won() {
		return won;
	}

	public Shift shift() {
		return shift;
	}

	public Duty duty() {
		return duty;
	}

	public Dossier dossier() {
		return dossier;
	}

	public Board board() {
		return board;
	}

	public boolean placed(Relic relic) {
		return placed.containsKey(relic);
	}

	public Finale finale() {
		return finale;
	}

	public Set<Relic> relics() {
		return Collections.unmodifiableSet(relics);
	}

	public Collection<Integer> notes() {
		return Collections.unmodifiableSet(notes);
	}

	/** Есть ли что искать по поручению. Журнал его вышки и листы замка не в счёт: где попало их не найти */
	public boolean notesLeft() {
		return Notes.left(notes);
	}

	public Errand errand() {
		return errand;
	}

	public int progressToday() {
		return errandCount;
	}

	public boolean errandDone() {
		return errand != null && errandCount >= errand.goal;
	}

	public boolean done(Task task) {
		return done.contains(task);
	}

	public int progress(Task task) {
		return done.contains(task) ? task.goal : Math.min(task.goal, switch (task) {
			case THREE_TOWERS -> most;
			case THREE_THINGS -> relics.size();
			case LAY_THINGS -> placed.size();
			default -> 0;
		});
	}

	// ---------- время ----------

	void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (server.getTickCount() % STEP != 0) {
			return;
		}
		long today = day(level);
		if (!heardRestored) {
			heardRestored = true;
			if (dossier.heard().isEmpty()) {
				boolean changed = false;
				for (Towers.Tower tower : Towers.of(level).all()) {
					changed |= dossier.hearAll(ParkMap.around(level, tower.at()));
				}
				if (changed) {
					setDirty();
				}
			}
		}
		if (errand == null || errandDay != today) {
			choose(level, today);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && player.level() == level) {
				look(level, player);
				if (player.tickCount > HELLO) {
					greet(player);
				}
			}
		}
		most = Math.max(most, (int) Math.min(99, Towers.of(level).living()));
		if (most >= Task.THREE_TOWERS.goal) {
			finish(level, Task.THREE_TOWERS);
		}
		if (act >= 3 && !done.contains(Task.HEAR_SECTOR) && notes.size() >= CLUES && Sites.find(level, Sites.CASTLE) != null) {
			finish(level, Task.HEAR_SECTOR);
		}
		if ((done.contains(Task.THREE_TOWERS) || done.contains(Task.HEAR_SECTOR)) && !notes.contains(65)) {
			give(level, 65);
		}
		long nonTower = dossier.been().stream().filter(p -> !p.kind().equals(Sites.TOWERS)).map(Dossier.Place::kind).distinct().count();
		if (nonTower >= 3) {
			finish(level, Task.THREE_PLACES);
		}
		if (notes.contains(15) || notes.contains(18)) {
			finish(level, Task.KNOW_RULES);
		}
		if (shift.helpers() >= 1) {
			finish(level, Task.TRUSTED);
		}
		if (won && postLineDay < 0 && shift.echoDay() >= 0 && today > shift.echoDay()) {
			Towers.Tower live = Towers.of(level).all().stream().filter(Towers.Tower::talks).findFirst().orElse(null);
			if (live != null) {
				postLineDay = today;
				Towers.of(level).write(level, live, "Кукушка", "Спасибо за помощь. Передайте вашему: шапку забыл.");
				setDirty();
			}
		}
		if (tomb != null) {
			finale.tick(level, this, tomb, STEP);
			sweep(level);
		}
		shift.tick(level, this);
		duty.tick(level, this);
		board.tick(level, this);
		Cases.of(server).tick(level);
		Vigil.of(server).tick(level, this);
		pay(server);
		advance(level);
		if (finale.active()) {
			setDirty();
		}
	}

	/** Когда вещь последний раз видели у кого-то в сумке; только на этот запуск */
	private final java.util.Map<Relic, Long> carried = new java.util.EnumMap<>(Relic.class);

	/** Вещь найдена, но её сутки нет ни у кого из тех, кто в игре: сгорела, утонула или её хозяин больше не играет */
	Relic lost(long now) {
		for (Relic relic : relics) {
			if (!placed.containsKey(relic) && carried.getOrDefault(relic, started) + 24000 < now) {
				return relic;
			}
		}
		return null;
	}

	void returned(Relic relic, ServerLevel level) {
		carried.put(relic, level.getGameTime());
	}

	private long started = Long.MAX_VALUE / 2;

	/** Что видно по самому игроку: где он стоит и что несёт */
	private void look(ServerLevel level, ServerPlayer player) {
		started = Math.min(started, level.getGameTime());
		for (Relic relic : relics) {
			if (player.getInventory().contains(stack -> stack.is(relic.item()))) {
				carried.put(relic, level.getGameTime());
			}
		}
		for (Relic relic : Relic.values()) {
			if (!relics.contains(relic) && player.getInventory().contains(stack -> stack.is(relic.item()))) {
				relics.add(relic);
				setDirty();
				tell(level, "relic_" + relic.property.getName());
				if (relics.size() == Relic.values().length) {
					finish(level, Task.THREE_THINGS);
				}
			}
		}
		if (dossier.look(level, player.blockPosition())) {
			setDirty();
		}
		Towers.Tower tower = Towers.of(level).near(player.blockPosition(), 10);
		if (tower != null) {
			finish(level, Task.FIND_TOWER);
			if (Math.abs(player.getY() - tower.at().getY()) <= 5) {
				if (errand == Errand.CHECK_TOWER) {
					count(level, 1);
				}
				if (errand == Errand.TWO_TOWERS && errandSeen.add(tower.id)) {
					count(level, 1);
				}
			}
			if (errand == Errand.FIREWOOD && !errandDone() && firewood(level, tower) >= errand.goal) {
				count(level, errand.goal);
			}
		}
		if (!done.contains(Task.SEARCH_CAMP) && Sites.inside(level, player.blockPosition(), Sites.CAMP)) {
			finish(level, Task.SEARCH_CAMP);
		}
		if (!done.contains(Task.FIND_CASTLE) && Sites.inside(level, player.blockPosition(), Sites.CASTLE)) {
			finish(level, Task.FIND_CASTLE);
			Sites.piece(level, player.blockPosition(), Sites.CASTLE).prune(level);     // один раз: листва из соседних кусков мира в зале
		}
	}

	/** Сколько брёвен лежит в сундуках и бочках у вышки */
	private static int firewood(ServerLevel level, Towers.Tower tower) {
		int count = 0;
		BlockPos at = tower.at();
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				var chunk = level.getChunkSource().getChunkNow((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity entity : chunk.getBlockEntities().values()) {
					if (entity instanceof Container box && entity.getBlockPos().distSqr(at) < 32 * 32) {
						for (int i = 0; i < box.getContainerSize(); i++) {
							ItemStack stack = box.getItem(i);
							count += stack.is(ItemTags.LOGS) ? stack.getCount() : 0;
						}
					}
				}
			}
		}
		return count;
	}

	private void advance(ServerLevel level) {
		if (act < Task.ACTS) {
			boolean allNeeded = done.containsAll(Task.needed(act));
			if (day(level) >= Task.firstDay(act + 1) + (allNeeded ? 0 : Task.PATIENCE)) {
				if (!allNeeded) {
					tell(level, "act_by_time");
				}
				setAct(level, act + 1);
			}
		}
	}

	/** Для команды и тестов: перейти к акту, не проверяя дела */
	public void setAct(ServerLevel level, int next) {
		act = Math.clamp(next, 1, Task.ACTS);
		setDirty();
		tell(level, "act_" + act);
		ACT.invoker().changed(level, act);
	}

	/** Отметить дело. Уже отмеченное не считается второй раз; дело будущего акта засчитывается заранее. */
	public void finish(ServerLevel level, Task task) {
		if (!done.add(task)) {
			return;
		}
		setDirty();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			player.displayClientMessage(Component.translatable("message.slaviki_story.task", Component.translatable("task.slaviki_story." + task.id())), true);
			player.playNotifySound(StoryInit.PENCIL, SoundSource.PLAYERS, .7f, 1);
			Reward.task(player, task);
		}
	}

	private static void tell(ServerLevel level, String key) {
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			player.displayClientMessage(Component.translatable("message.slaviki_story." + key), true);
		}
	}

	// ---------- поручение дня ----------

	/** Какие дела смены уже выпадали */
	private final Set<Errand> given = new HashSet<>();

	private void choose(ServerLevel level, long today) {
		Towers towers = Towers.of(level);
		Errand plan = December.plan(today);
		if (plan != null && !plan.fits(level, this, towers)) {
			// сегодня не выйдет (нет вышки, раций): даём то место, где ещё не были
			plan = java.util.Arrays.stream(Errand.values()).filter(each -> each.duty && !given.contains(each) && each.fits(level, this, towers)).findFirst().orElse(null);
		}
		if (plan != null) {
			set(plan, today);
			return;
		}
		List<Errand> fit = new ArrayList<>(List.of(Errand.values()));
		fit.removeIf(each -> !each.fits(level, this, towers));
		List<Errand> fresh = fit.stream().filter(each -> !recent.contains(each)).toList();
		List<Errand> from = fresh.isEmpty() ? fit : fresh;
		// дело смены - почти каждый день, хлопоты - передышка между ними
		List<Errand> duties = from.stream().filter(each -> each.duty).toList();
		if (!duties.isEmpty() && level.random.nextInt(100) < 75) {
			from = duties;
		}
		set(from.get(level.random.nextInt(from.size())), today);
	}

	/** Для тестов и команды */
	public void set(Errand next, long today) {
		errand = next;
		errandDay = today;
		errandCount = 0;
		errandSeen.clear();
		duty.clear();
		duty.twist(!given.add(next));
		recent.remove(next);
		recent.addLast(next);
		while (recent.size() > 6) {
			recent.removeFirst();
		}
		setDirty();
	}

	/** Провод сращён рукой */
	public void spliced(ServerLevel level) {
		if (errand == Errand.LINE) {
			count(level, 1);
		}
	}

	/** Кто-то посмотрел снимки */
	public void photo(ServerLevel level) {
		if (errand == Errand.PHOTO) {
			count(level, 1);
		}
	}

	void count(ServerLevel level, int amount) {
		if (errand == null || errandDone() || amount <= 0) {
			return;
		}
		errandCount = Math.min(errand.goal, errandCount + amount);
		setDirty();
		if (errandDone()) {
			for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
				player.displayClientMessage(Component.translatable("message.slaviki_story.errand_done"), true);
				player.playNotifySound(StoryInit.PENCIL, SoundSource.PLAYERS, .7f, 1);
				Reward.errand(player, errand);
			}
		}
	}

	/** Из обычной статистики игры */
	public void stat(ServerPlayer player, Stat<?> stat, int amount) {
		if (errand != null && !errandDone() && errand.counts(player.serverLevel(), stat)) {
			count(player.serverLevel(), amount);
		}
	}

	void shutter(ServerPlayer player) {
		if (errand == Errand.CLOSE_SHUTTERS && Errand.dusk(player.serverLevel())) {
			count(player.serverLevel(), 1);
		}
	}

	// ---------- вышки ----------

	void refuelled(ServerPlayer player) {
		if (errand == Errand.REFUEL) {
			count(player.serverLevel(), 1);
		}
	}

	void started(ServerPlayer player, Towers.Tower tower) {
		finish(player.serverLevel(), Task.FIND_TOWER);
		finish(player.serverLevel(), Task.START_GENERATOR);
	}

	void wrote(ServerPlayer player, String line) {
		wrote(player, line, null);
	}

	void wrote(ServerPlayer player, String line, Towers.Tower tower) {
		shift.wrote(line);
		setDirty();
		finish(player.serverLevel(), Task.LEAVE_LINE);
		if (won) {
			finish(player.serverLevel(), Task.LAST_LINE);
		}
		if (errand == Errand.WRITE_LINE) {
			count(player.serverLevel(), 1);
		}
		board.wrote(player.serverLevel(), this, tower, line);
	}

	/** Пришла ли уже лента с чужого поста */
	boolean posted() {
		return postLineDay >= 0;
	}

	void terminalOpened(ServerPlayer player, Towers.Tower tower) {
		ServerLevel level = player.serverLevel();
		if (won && postLineDay >= 0 && !done.contains(Task.FOREIGN_POST)) {
			give(player, 67);
			finish(level, Task.FOREIGN_POST);
		}
	}

	/** Живой терминал открыт: с третьего акта на нём проступает сектор замка и заносится в журнал */
	boolean sector(ServerLevel level) {
		if (act < 3) {
			return false;
		}
		finish(level, Task.HEAR_SECTOR);
		boolean added = false;
		for (String kind : List.of(Sites.CASTLE, Sites.HUT, Sites.CRYPT)) {
			BlockPos at = Sites.find(level, kind);
			if (at != null) {
				added |= dossier.hear(new Dossier.Place(kind, at.getX(), at.getZ()));
			}
		}
		if (added) {
			setDirty();
		}
		return true;
	}

	// ---------- записки ----------

	/** Выдать конкретную записку одному игроку (и отметить найденной). */
	public void give(ServerPlayer player, int id) {
		if (id < 0 || id >= Notes.COUNT) {
			return;
		}
		boolean fresh = notes.add(id);
		if (fresh) {
			setDirty();
		}
		ItemStack note = new ItemStack(StoryInit.NOTE);
		note.set(StoryInit.NOTE_ID, id);
		if (!player.addItem(note)) {
			player.drop(note, false);
		}
		player.playNotifySound(StoryInit.PAPER, SoundSource.PLAYERS, .7f, 1);
		player.displayClientMessage(Component.translatable("message.slaviki_story.note_got", Component.translatable("note.slaviki_story." + id + ".title")), true);
		finish(player.serverLevel(), Task.READ_NOTE);
		if (id == 15 || id == 18) {
			finish(player.serverLevel(), Task.KNOW_RULES);
		}
	}

	/** Выдать конкретную записку всем живым игрокам (раз в мир). */
	public void give(ServerLevel level, int id) {
		if (id < 0 || id >= Notes.COUNT) {
			return;
		}
		notes.add(id);
		setDirty();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			ItemStack note = new ItemStack(StoryInit.NOTE);
			note.set(StoryInit.NOTE_ID, id);
			if (!player.addItem(note)) {
				player.drop(note, false);
			}
			player.playNotifySound(StoryInit.PAPER, SoundSource.PLAYERS, .7f, 1);
			player.displayClientMessage(Component.translatable("message.slaviki_story.note_got", Component.translatable("note.slaviki_story." + id + ".title")), true);
		}
		finish(level, Task.READ_NOTE);
		if (id == 15 || id == 18) {
			finish(level, Task.KNOW_RULES);
		}
	}

	/** Следующая по порядку записка для этого места; она сразу считается найденной */
	public int nextNote(ServerPlayer player, String place) {
		int id = Notes.next(notes, place, Vigil.of(player.server).over());
		if (id < 0) {
			// всё собрано: попадётся уже знакомый лист, а не тот, до которого не дошли
			return List.copyOf(notes).get(player.getRandom().nextInt(notes.size()));
		}
		ServerLevel level = player.serverLevel();
		notes.add(id);
		setDirty();
		finish(level, Task.READ_NOTE);
		if (id == 15 || id == 18) {
			finish(level, Task.KNOW_RULES);
		}
		if (errand == Errand.FIND_NOTE) {
			count(level, 1);
		}
		return id;
	}

	// ---------- три вещи и финал ----------

	/** Та самая плита в замке? На чужие саркофаги вещи не кладут. */
	public boolean isTomb(ServerLevel level, BlockPos pos) {
		if (tomb == null && level == level.getServer().overworld() && Sites.inside(level, pos, Sites.CASTLE)) {
			setTomb(pos);
		}
		return pos.equals(tomb);
	}

	public void setTomb(BlockPos pos) {
		tomb = pos == null ? null : pos.immutable();
		setDirty();
	}

	public BlockPos tomb() {
		return tomb;
	}

	void laid(ServerLevel level, ServerPlayer player, Relic relic, BlockPos pos) {
		relics.add(relic);
		placed.put(relic, player.getUUID());
		setDirty();
		if (placed.size() == Relic.values().length) {
			finish(level, Task.LAY_THINGS);
			begin(level);
		}
	}

	/** Вещь сняли с плиты. false - её сюда не клали (земля на поляне). */
	boolean taken(ServerLevel level, Relic relic, BlockPos pos) {
		boolean own = pos.equals(tomb) && placed.remove(relic) != null;
		setDirty();
		return own;
	}

	boolean begin(ServerLevel level) {
		ServerLevel overworld = level.getServer().overworld();
		if (finale.active() || won || tomb == null || !Finale.dark(overworld)) {
			return false;
		}
		finale.begin(overworld, tomb);
		setDirty();
		return true;
	}

	void died(ServerPlayer player) {
		if (finale.active() && tomb != null) {
			finale.died(player.serverLevel(), player, tomb);
			setDirty();
		}
	}

	/** Ночь кончилась */
	void finished(ServerLevel level, boolean victory) {
		if (victory) {
			won = true;
			wonDay = day(level);
			finish(level, Task.SEE_DAWN);
		} else {
			done.remove(Task.LAY_THINGS);
			// каждая вещь - тому, кто её клал, а если его нет, первому встречному
			for (Relic relic : placed.keySet()) {
				ServerPlayer owner = level.getServer().getPlayerList().getPlayer(placed.get(relic));
				if (owner == null || !hand(owner, relic)) {
					owed.add(relic);
				}
			}
		}
		placed.clear();
		sweep(level);
		setDirty();
	}

	/** Плита показывает то, что на ней на самом деле лежит. Если она не загружена, поправится при загрузке. */
	void sweep(ServerLevel level) {
		if (tomb == null || !ru.slaviki.horror.park.Atlas.live(level, tomb)) {
			return;
		}
		BlockState state = level.getBlockState(tomb);
		if (state.getBlock() instanceof SarcophagusBlock) {
			BlockState fixed = state;
			for (Relic relic : Relic.values()) {
				fixed = fixed.setValue(relic.property, placed.containsKey(relic) || won);
			}
			if (fixed != state) {
				level.setBlock(tomb, fixed, 3);
			}
		}
	}

	private static boolean hand(ServerPlayer player, Relic relic) {
		if (!player.isAlive() || player.isSpectator()) {
			return false;
		}
		ItemStack stack = new ItemStack(relic.item());
		if (!player.addItem(stack)) {
			player.drop(stack, false);
		}
		player.displayClientMessage(Component.translatable("message.slaviki_story.returned"), false);
		return true;
	}

	private void pay(MinecraftServer server) {
		if (owed.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (owed.removeIf(relic -> hand(player, relic))) {
				setDirty();
			}
		}
	}

	/** Первый раз в этом мире: журнал находится в кармане, когда человек уже осмотрелся */
	private void greet(ServerPlayer player) {
		if (met.add(player.getUUID())) {
			setDirty();
			ItemStack book = new ItemStack(StoryInit.JOURNAL);
			if (!player.addItem(book)) {
				player.drop(book, false);
			}
		}
	}

	// ---------- для журнала ----------

	/** День, когда среди людей весь вечер простоял чужой, и никто не решился */
	private long extra = -1;

	public void extra(ServerLevel level) {
		extra = day(level);
		setDirty();
	}

	public CompoundTag view(ServerLevel any) {
		return view(any, null);
	}

	public CompoundTag view(ServerLevel any, ServerPlayer reader) {
		ServerLevel level = any.getServer().overworld();
		CompoundTag tag = new CompoundTag();
		long day = day(level);
		tag.putInt("Act", act);
		tag.putBoolean("Won", won);
		if (wonDay >= 0) {
			tag.putLong("WonDay", wonDay);
		}
		tag.putLong("Day", day);
		ListTag tasks = new ListTag();
		for (Task task : Task.of(won ? 5 : act)) {
			CompoundTag t = new CompoundTag();
			t.putString("Id", task.id());
			t.putInt("Have", progress(task));
			t.putInt("Goal", task.goal);
			t.putBoolean("Need", task.needed);
			tasks.add(t);
		}
		tag.put("Tasks", tasks);
		// хвосты: до 2 незавершённых обязательных дел из прошлых актов
		ListTag tails = new ListTag();
		for (int prev = 1; prev < act && tails.size() < 2; prev++) {
			for (Task task : Task.needed(prev)) {
				if (!done.contains(task) && tails.size() < 2) {
					CompoundTag t = new CompoundTag();
					t.putString("Id", task.id());
					t.putInt("Have", progress(task));
					t.putInt("Goal", task.goal);
					tails.add(t);
				}
			}
		}
		tag.put("Tails", tails);
		boolean neededDone = act < Task.ACTS && done.containsAll(Task.needed(act));
		if (neededDone) {
			tag.putInt("Wait", Task.firstDay(act + 1));
			if (day < Task.firstDay(act + 1)) {
				tag.putInt("Early", Task.firstDay(act + 1));
			}
		} else if (act < Task.ACTS && day >= Task.firstDay(act + 1)) {
			tag.putInt("AutoDay", Task.firstDay(act + 1) + Task.PATIENCE);
		}
		BlockPos here = reader == null || reader.level() != level ? level.getSharedSpawnPos() : reader.blockPosition();
		if (errand != null) {
			tag.putString("Errand", errand.id());
			tag.putInt("ErrandHave", errandCount);
			tag.putInt("ErrandGoal", errand.goal);
			BlockPos to = reader == null || errandDone() || reader.level() != level ? null : duty.target(level, errand, reader);
			if (to != null) {
				tag.putInt("ErrandWay", Sites.way(reader.blockPosition(), to));
				tag.putInt("ErrandFar", Math.max(5, (int) Math.round(Math.hypot(reader.getX() - to.getX(), reader.getZ() - to.getZ()) / 5) * 5));
				tag.putInt("ErrandX", to.getX());
				tag.putInt("ErrandZ", to.getZ());
			}
		}
		tag.putIntArray("Notes", notes.stream().sorted().toList());
		// в том порядке, как находили: свежее журнал показывает первым
		tag.putIntArray("Found", new ArrayList<>(notes));
		if (act == 1 && !done.contains(Task.FIND_TOWER)) {
			BlockPos towers = Sites.find(level, Sites.TOWERS);
			if (towers != null) {
				tag.putInt("Way", Sites.way(level.getSharedSpawnPos(), towers));
			}
		}
		if (act >= 3 && !done.contains(Task.FIND_CASTLE) && (done.contains(Task.HEAR_SECTOR) || notes.size() >= CLUES)) {
			// без побочных эффектов: HEAR_SECTOR засчитывается в tick()
			BlockPos castle = Sites.find(level, Sites.CASTLE);
			if (castle != null) {
				tag.putInt("Castle", Sites.way(level.getSharedSpawnPos(), castle));
				tag.putInt("Far", Math.round((float) Math.sqrt(castle.distSqr(level.getSharedSpawnPos())) / 100) * 100);
				tag.putInt("CastleX", castle.getX());
				tag.putInt("CastleZ", castle.getZ());
			}
		}
		// Сводка: три вещи, сеть, зацепки, ящик, помощники
		ListTag relicList = new ListTag();
		for (Relic relic : Relic.values()) {
			CompoundTag r = new CompoundTag();
			r.putString("Id", relic.property.getName());
			String site = Lead.relicSite(relic);
			boolean placeKnown = done.contains(Task.HEAR_SECTOR) || dossier.knows(site) || relicNoteRead(relic);
			int state = placed.containsKey(relic) || won ? 4
					: relics.contains(relic) && lost(level.getGameTime()) == relic ? 3
					: relics.contains(relic) ? 2
					: placeKnown ? 1 : 0;
			r.putInt("State", state);
			if (state == 1) {
				BlockPos at = Sites.find(level, site);
				if (at != null) {
					r.putInt("Way", Sites.way(here, at));
					r.putInt("Far", Math.max(5, (int) Math.round(Math.hypot(here.getX() - at.getX(), here.getZ() - at.getZ()) / 25) * 25));
					r.putInt("X", at.getX());
					r.putInt("Z", at.getZ());
				}
			}
			relicList.add(r);
		}
		tag.put("Relics", relicList);
		Towers towers = Towers.of(level);
		tag.putInt("LiveTowers", (int) Math.min(99, towers.living()));
		BlockPos dark = Lead.knownDarkTower(this, towers, here);
		if (dark != null) {
			tag.putInt("NetWay", Sites.way(here, dark));
			tag.putInt("NetFar", Math.max(5, (int) Math.round(Math.hypot(here.getX() - dark.getX(), here.getZ() - dark.getZ()) / 25) * 25));
			tag.putInt("NetX", dark.getX());
			tag.putInt("NetZ", dark.getZ());
			tag.putBoolean("NetDark", true);
		} else {
			BlockPos nextTower = Lead.unvisitedTower(level, this, here);
			if (nextTower != null) {
				tag.putInt("NetWay", Sites.way(here, nextTower));
				tag.putInt("NetFar", Math.max(5, (int) Math.round(Math.hypot(here.getX() - nextTower.getX(), here.getZ() - nextTower.getZ()) / 25) * 25));
				tag.putInt("NetX", nextTower.getX());
				tag.putInt("NetZ", nextTower.getZ());
				tag.putBoolean("NetDark", false);
			}
		}
		tag.putInt("NotesCount", Math.min(CLUES, notes.size()));
		tag.putBoolean("CastleKnown", done.contains(Task.HEAR_SECTOR) || notes.size() >= CLUES);
		tag.putInt("Helpers", shift.helpers());
		CompoundTag cache = shift.activeCache(day);
		if (cache != null) {
			tag.put("Cache", cache);
		}
		tag.put("Lead", Goals.main(level, this, reader));
		CompoundTag side = Goals.side(level, this, reader);
		if (side != null) {
			tag.put("Side", side);
		}
		tag.putBoolean("NetDone", done.contains(Task.THREE_TOWERS));
		tag.put("Board", board.view(level, this, reader));
		tag.putBoolean("Extra", extra >= 0 && extra == day - 1);
		tag.putBoolean("Shift", shift.any());
		tag.putBoolean("Roster", shift.roster());
		tag.putIntArray("Air", shift.air());
		tag.putIntArray("CrewBlamed", shift.blamed());
		tag.putIntArray("CrewRight", shift.right());
		Cases cases = Cases.of(level.getServer());
		for (int who = 0; who <= Shift.KLIMOV; who++) {
			if (cases.returned(who)) {
				tag.putBoolean("Returned" + who, true);
			}
		}
		tag.putInt("HereX", here.getX());
		tag.putInt("HereZ", here.getZ());
		tag.put("Places", dossier.view(level, this, here));
		CompoundTag lastDeath = ru.slaviki.horror.home.DeathTrack.journalTag(level, reader);
		if (lastDeath != null) {
			tag.put("LastDeath", lastDeath);
		}
		tag.putBoolean("ShiftNew", reader != null && shift.waiting(level, reader));
		if (finale.active()) {
			tag.putBoolean("Finale", true);
		} else if (finale.retryDay() > day) {
			tag.putLong("Retry", finale.retryDay());
		}
		return tag;
	}

	private boolean relicNoteRead(Relic relic) {
		return switch (relic) {
			case LEDGER -> notes.contains(17) || notes.contains(18);
			case SOIL -> notes.contains(14) || notes.contains(18) || notes.contains(37);
			case BELL -> notes.contains(18) || notes.contains(22);
		};
	}

	// ---------- сохранение ----------

	private static ListTag names(Collection<? extends Enum<?>> all) {
		ListTag list = new ListTag();
		all.forEach(each -> list.add(StringTag.valueOf(each.name())));
		return list;
	}

	private static <E extends Enum<E>> void names(CompoundTag tag, String key, Class<E> type, Collection<E> into) {
		for (Tag each : tag.getList(key, Tag.TAG_STRING)) {
			for (E value : type.getEnumConstants()) {
				if (value.name().equals(each.getAsString())) {
					into.add(value);
				}
			}
		}
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putInt("Act", act);
		tag.putBoolean("Won", won);
		tag.putInt("Most", most);
		tag.put("Done", names(done));
		tag.put("Relics", names(relics));
		tag.put("Owed", names(owed));
		tag.put("Recent", names(recent));
		tag.put("Given", names(given));
		CompoundTag laid = new CompoundTag();
		placed.forEach((relic, id) -> laid.putUUID(relic.name(), id));
		tag.put("Placed", laid);
		tag.putIntArray("Notes", new ArrayList<>(notes));
		ListTag ids = new ListTag();
		met.forEach(id -> ids.add(NbtUtils.createUUID(id)));
		tag.put("Met", ids);
		if (tomb != null) {
			tag.putLong("Tomb", tomb.asLong());
		}
		if (errand != null) {
			tag.putString("Errand", errand.name());
			tag.putLong("ErrandDay", errandDay);
			tag.putInt("ErrandCount", errandCount);
			tag.putIntArray("ErrandSeen", new ArrayList<>(errandSeen));
		}
		tag.putLong("Extra", extra);
		if (wonDay >= 0) {
			tag.putLong("WonDay", wonDay);
		}
		if (postLineDay >= 0) {
			tag.putLong("PostLineDay", postLineDay);
		}
		tag.put("Finale", finale.save());
		tag.put("Shift", shift.save());
		tag.put("Duty", duty.save());
		tag.put("Been", dossier.save());
		tag.put("Heard", dossier.saveHeard());
		tag.put("Board", board.save());
		return tag;
	}

	public static Story load(CompoundTag tag, HolderLookup.Provider registries) {
		Story story = new Story();
		story.act = Math.clamp(tag.getInt("Act"), 1, Task.ACTS);
		story.won = tag.getBoolean("Won");
		story.most = tag.getInt("Most");
		story.extra = tag.contains("Extra") ? tag.getLong("Extra") : -1;
		names(tag, "Done", Task.class, story.done);
		names(tag, "Relics", Relic.class, story.relics);
		names(tag, "Owed", Relic.class, story.owed);
		names(tag, "Recent", Errand.class, story.recent);
		names(tag, "Given", Errand.class, story.given);
		CompoundTag laid = tag.getCompound("Placed");
		for (Relic relic : Relic.values()) {
			if (laid.hasUUID(relic.name())) {
				story.placed.put(relic, laid.getUUID(relic.name()));
			}
		}
		for (int id : tag.getIntArray("Notes")) {
			story.notes.add(id);
		}
		tag.getList("Met", Tag.TAG_INT_ARRAY).forEach(id -> story.met.add(NbtUtils.loadUUID(id)));
		story.tomb = tag.contains("Tomb") ? BlockPos.of(tag.getLong("Tomb")) : null;
		List<Errand> errand = new ArrayList<>();
		ListTag one = new ListTag();
		one.add(StringTag.valueOf(tag.getString("Errand")));
		CompoundTag wrap = new CompoundTag();
		wrap.put("E", one);
		names(wrap, "E", Errand.class, errand);
		if (!errand.isEmpty()) {
			story.errand = errand.getFirst();
			story.errandDay = tag.getLong("ErrandDay");
			story.errandCount = tag.getInt("ErrandCount");
			for (int id : tag.getIntArray("ErrandSeen")) {
				story.errandSeen.add(id);
			}
		}
		story.finale.load(tag.getCompound("Finale"));
		story.shift.load(tag.getCompound("Shift"));
		story.duty.load(tag.getCompound("Duty"));
		story.dossier.load(tag.getList("Been", Tag.TAG_COMPOUND));
		if (tag.contains("Heard", Tag.TAG_LIST)) {
			story.dossier.loadHeard(tag.getList("Heard", Tag.TAG_COMPOUND));
		}
		if (tag.contains("Board", Tag.TAG_COMPOUND)) {
			story.board.load(tag.getCompound("Board"));
		}
		story.wonDay = tag.contains("WonDay") ? tag.getLong("WonDay") : -1;
		story.postLineDay = tag.contains("PostLineDay") ? tag.getLong("PostLineDay") : -1;
		return story;
	}
}
