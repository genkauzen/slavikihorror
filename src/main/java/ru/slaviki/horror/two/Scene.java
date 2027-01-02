package ru.slaviki.horror.two;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Voices;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.track.Tracks;

/** Всё, чем дело пользуется: люди, время, память, звук, рация, следы, он. Живёт один тик, хранить нельзя. */
public final class Scene {
	public final ServerLevel level;
	public final Chapter chapter;
	/** Живые и не наблюдатели, в обычном мире */
	public final List<ServerPlayer> crew;
	public final long now;
	final Run run;

	Scene(ServerLevel level, Chapter chapter, Run run) {
		this.level = level;
		this.chapter = chapter;
		this.run = run;
		now = level.getGameTime();
		crew = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
	}

	// ---------- ход дела ----------

	public String step() {
		return run.step();
	}

	public void next() {
		chapter.move(this, run.step + 1);
	}

	public void go(String step) {
		chapter.move(this, run.mission.steps.indexOf(step));
	}

	/** Память всего дела */
	public CompoundTag data() {
		chapter.setDirty();
		return run.data;
	}

	/** Память шага, пустая в начале каждого */
	public CompoundTag here() {
		chapter.setDirty();
		return run.here;
	}

	/** true ровно один раз за шаг */
	public boolean once(String key) {
		if (run.here.getBoolean("once." + key)) {
			return false;
		}
		here().putBoolean("once." + key, true);
		return true;
	}

	/** +1 к счётчику шага, возвращает новое значение */
	public int add(String key) {
		here().putInt(key, run.here.getInt(key) + 1);
		return run.here.getInt(key);
	}

	public int get(String key) {
		return run.here.getInt(key);
	}

	/** Прошло тиков с начала шага */
	public long spent() {
		return now - run.since;
	}

	/** Раз в столько тиков */
	public boolean every(int ticks) {
		return now % ticks == 0;
	}

	/** Ошибка: дело идёт дальше, а ближайшая ночь будет другой */
	public void debt(Shift.Sign sign) {
		chapter.debt(sign);
	}

	// ---------- люди ----------

	public List<ServerPlayer> near(BlockPos pos, double radius) {
		return crew.stream().filter(p -> flat(p, pos) <= radius).toList();
	}

	public ServerPlayer nearest(BlockPos pos, double radius) {
		return near(pos, radius).stream().min(Comparator.comparingDouble(p -> flat(p, pos))).orElse(null);
	}

	public List<ServerPlayer> near(Place place, double more) {
		return near(new BlockPos(place.x, 64, place.z), place.radius + more);
	}

	public static double flat(Entity who, BlockPos pos) {
		return Math.hypot(who.getX() - pos.getX() - .5, who.getZ() - pos.getZ() - .5);
	}

	/** Он здесь один: помощь вторых рук заменяет стопор */
	public boolean alone(BlockPos pos, double radius) {
		return near(pos, radius).size() < 2;
	}

	/** Держит ПКМ столько тиков. Полоска над рукой рисуется сама */
	public boolean hold(ServerPlayer player, String key, int need) {
		int ticks = Holds.press(player, key);
		player.displayClientMessage(Holds.bar(ticks / (double) need), true);
		if (ticks < need) {
			return false;
		}
		Holds.drop(player);
		return true;
	}

	/** То же, но отпустил - сделанное не пропадает: копится в памяти шага */
	public boolean slow(ServerPlayer player, String key, int need) {
		if (Holds.press(player, key) > 0) {
			here().putInt("slow." + key, run.here.getInt("slow." + key) + 4);
		}
		int done = run.here.getInt("slow." + key);
		player.displayClientMessage(Holds.bar(done / (double) need), true);
		return done >= need;
	}

	/** Первое нажатие, а не удержание */
	public boolean tap(ServerPlayer player, String key) {
		return Holds.press(player, key) == 0;
	}

	public boolean holding(ServerPlayer player, String key) {
		return Holds.on(player, key);
	}

	/**
	 * Есть ли вещь у кого-то из тех, кто сейчас в игре, или лежит ли она на земле рядом с людьми. Друг ушёл домой с ключом,
	 * деталь сгорела в лаве - дело не должно встать, поэтому выданное один раз можно найти ещё раз.
	 */
	public boolean held(ItemStack wanted) {
		if (wanted.isEmpty()) {
			return true;
		}
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (player.getInventory().contains(one -> ItemStack.isSameItemSameComponents(one, wanted)) || ItemStack.isSameItemSameComponents(player.containerMenu.getCarried(), wanted)
					|| !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, player.getBoundingBox().inflate(48), one -> ItemStack.isSameItemSameComponents(one.getItem(), wanted)).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	public void give(ServerPlayer player, ItemStack stack) {
		if (!stack.isEmpty() && !player.addItem(stack)) {
			player.drop(stack, false);
		}
	}

	// ---------- время ----------

	public boolean dark() {
		return Night.daylight(level.getDayTime()) < .45f;
	}

	/** Тик суток, 0 - рассвет */
	public int clock() {
		return (int) Math.floorMod(level.getDayTime(), 24000L);
	}

	public long day() {
		return Night.day(level.getDayTime());
	}

	// ---------- слова ----------

	/** Строка в чат рации через delay тиков. who - ключ two.who.*, text - ключ two.radio.* */
	public void radio(int delay, String who, String text, Object... args) {
		chapter.say(now + delay, line(who, text, args), null);
	}

	public void radio(int delay, ServerPlayer to, String who, String text, Object... args) {
		chapter.say(now + delay, line(who, text, args), to.getUUID());
	}

	private static MutableComponent line(String who, String text, Object... args) {
		return Component.translatable("two.radio", Component.translatable("two.who." + who), Component.translatable("two.radio." + text, args));
	}

	/** Что человек увидел или понял: строка внизу экрана */
	public void tell(ServerPlayer player, String text, Object... args) {
		player.displayClientMessage(Component.translatable("two.see." + text, args), true);
	}

	/** То же, но в чат и всем, кто рядом: это улика, её захотят перечитать */
	public void clue(BlockPos pos, String text, Object... args) {
		near(pos, 24).forEach(p -> p.displayClientMessage(Component.translatable("two.see." + text, args), false));
		chapter.clue("two.see." + text);
	}

	/** Строка всем, кто рядом: в чат, её можно перечитать */
	public void hear(BlockPos pos, double radius, String text, Object... args) {
		near(pos, radius).forEach(p -> p.displayClientMessage(Component.translatable("two.see." + text, args), false));
	}

	/** Плашка на весь экран всем: two.end.ИМЯ и .line */
	public void plaque(String name) {
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			TwoNet.send(player, new TwoNet.Banner("case", Component.translatable("two.end." + name), Component.translatable("two.end." + name + ".line")));
		}
	}

	/** Вопрос с вариантами на бумаге. Ответ придёт в Mission.answer. options - ключи two.ask.ИМЯ.0, .1, ... */
	public void ask(ServerPlayer player, String name, int options, BlockPos at, Object... args) {
		chapter.ask(this, player, name, options, at, args);
	}

	/** Лист в журнал всем, открывается у нашедшего */
	public void leaf(ServerPlayer finder, String id) {
		chapter.leaf(finder, id);
	}

	/** Лист молча ложится в журнал */
	public void slip(String id) {
		chapter.slip(level, id);
	}

	/** Голос этого человека из рации, если он уже записан. Сам он себя не услышит, услышит тот, кто рядом: банк голосов иначе не умеет */
	public void ownVoice(ServerPlayer speaker) {
		level.players().stream().filter(p -> p != speaker && p.isAlive() && !p.isSpectator() && p.distanceToSqr(speaker) < 32 * 32).findFirst()
				.ifPresent(friend -> Voices.Bank.get().playBeside(level, speaker.getUUID(), EnumSet.of(Voices.Mood.CALM, Voices.Mood.CALL), speaker.getEyePosition(), friend, .5f));
	}

	// ---------- звук, снег, мгла ----------

	public void sound(BlockPos pos, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, pos, sound, SoundSource.BLOCKS, volume, pitch);
	}

	public void sound(ServerPlayer only, SoundEvent sound, float volume, float pitch) {
		only.playNotifySound(sound, SoundSource.BLOCKS, volume, pitch);
	}

	/** Мгла: дальше far блоков не видно. Держится две секунды, поэтому звать раз в секунду */
	public void murk(ServerPlayer player, float far) {
		TwoNet.send(player, new TwoNet.Murk(far, 40));
	}

	/** Порыв снега: на три секунды закрывает всё, под ним что-то меняется */
	public void gust(BlockPos pos, double radius) {
		near(pos, radius).forEach(p -> {
			TwoNet.send(p, new TwoNet.Murk(3, 50));
			sound(p, TwoInit.GUST, 1, .9f);
		});
	}

	/** Выполнится через столько тиков, если дело ещё идёт и мир не закрыли. Ход дела на это вешать нельзя, только звук и вид */
	public void later(int delay, Consumer<Scene> what) {
		chapter.later(now + delay, run.mission, what);
	}

	/** Следы по снегу от точки к точке */
	public void tracks(BlockPos from, BlockPos to, Tracks.Shape shape, double side) {
		Vec3 a = from.getBottomCenter(), b = to.getBottomCenter();
		Vec3 way = b.subtract(a).multiply(1, 0, 1).normalize();
		Vec3 off = new Vec3(way.z, 0, -way.x).scale(side);
		if (ru.slaviki.horror.park.Atlas.live(level, from) && ru.slaviki.horror.park.Atlas.live(level, to)) {
			Tracks.of(level).lay(level, a.add(off), b.add(off), shape, shape == Tracks.Shape.BARE ? Tracks.HIS : shape == Tracks.Shape.DRAG ? .6 : Tracks.HUMAN);
		}
	}

	/** Первый свободный блок над землёй */
	public BlockPos ground(int x, int z) {
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
	}

	public boolean loaded(BlockPos pos) {
		return ru.slaviki.horror.park.Atlas.live(level, pos) && level.isPositionEntityTicking(pos);
	}

	// ---------- он ----------

	/** Позвать его: берёт первый трюк, для которого есть место. force - можно и днём, и у чужого дома. true - вышел */
	public boolean haunt(ServerPlayer player, boolean force, String... tricks) {
		Director director = Director.of(level.getServer());
		if (player == null || director == null || director.body() != null || Chapter.free(level)) {
			return false;
		}
		for (String trick : tricks) {
			if (director.play(trick, player, false) == null) {
				return true;
			}
		}
		for (String trick : tricks) {
			if (force && director.play(trick, player, true) == null) {
				return true;
			}
		}
		return false;
	}

	/** Он сейчас на сцене и ближе radius */
	public boolean hunted(BlockPos pos, double radius) {
		Director director = Director.of(level.getServer());
		return director != null && director.body() != null && director.body().level() == level && flat(director.body(), pos) < radius;
	}

	/** Не приходить столько тиков: в это время говорит сюжет */
	public void hush(int ticks) {
		Director director = Director.of(level.getServer());
		if (director != null) {
			director.pause(ticks);
		}
	}

	/** Он занят сюжетом в другом месте: увести со сцены */
	public void dismiss() {
		Director director = Director.of(level.getServer());
		if (director != null && director.body() != null) {
			gust(director.body().blockPosition(), 48);      // пропадает под снегом, а не на глазах
			director.dismiss();
		}
	}

	// ---------- машины ----------

	/** Машина дела: поставить один раз и помнить. null - не загружена или части ride нет */
	public Entity car(String key, String kind, BlockPos pos, float yaw, boolean broken, double fuel) {
		if (!Links.ready()) {
			return null;
		}
		if (run.data.hasUUID(key)) {
			Entity car = Links.find(level, run.data.getUUID(key));
			return car != null ? car : Links.nearest(level, pos, 48, kind);
		}
		if (!loaded(pos)) {
			return null;
		}
		Entity car = Links.spawn(level, kind, pos, yaw, broken, fuel, false);
		if (car != null) {
			data().putUUID(key, car.getUUID());
		}
		return car;
	}
}
