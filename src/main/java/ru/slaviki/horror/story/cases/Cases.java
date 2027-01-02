package ru.slaviki.horror.story.cases;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.Memory;
import ru.slaviki.horror.story.Duty;
import ru.slaviki.horror.story.Errand;
import ru.slaviki.horror.story.Lead;
import ru.slaviki.horror.story.ParkMap;
import ru.slaviki.horror.story.Shift;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.trail.Trails;
import ru.slaviki.horror.story.trail.WaymarkBlock;
import ru.slaviki.horror.voice.Radios;

/** Одно дело на мир. Его вешки и места переживают смену поручения дня. */
public final class Cases extends SavedData {
	private enum Step { CLUE, SCENE, NIGHT, CLOSED }

	private final EnumSet<Case> closed = EnumSet.noneOf(Case.class);
	private Case active;
	private Step step = Step.CLOSED;
	private Duty duty = new Duty();
	private BlockPos from, broken;
	private boolean book, mistake, spent;
	private String readings = "";
	private long forecast = -1, warned = -1, helped = -1;

	public static Cases of(MinecraftServer s) {
		return s.overworld().getDataStorage().computeIfAbsent(new Factory<>(Cases::new, Cases::load, null), "slaviki_cases");
	}

	public boolean has(Gift g) {
		for (Case done : closed) {
			if (done.gift == g) {
				return true;
			}
		}
		return false;
	}

	public boolean returned(int who) {
		for (Case done : closed) {
			if (done.who == who) {
				return true;
			}
		}
		return false;
	}

	public int count() {
		return closed.size();
	}

	public boolean klimovHelps(long day) {
		if (helped == day || !has(Gift.MERCY)) {
			return false;
		}
		helped = day;
		setDirty();
		return true;
	}

	public boolean spare() {
		if (spent || !has(Gift.MERCY)) {
			return false;
		}
		spent = true;
		setDirty();
		return true;
	}

	private boolean available(Case next) {
		return !closed.contains(next) && (next != Case.KLIMOV || closed.size() == 4);
	}

	private void open(Case next, BlockPos pos) {
		active = next;
		step = Step.CLUE;
		from = pos.immutable();
		setDirty();
	}

	/** После удачного дежурства: следующая зацепка открытого дела. */
	public void clue(ServerLevel level, BlockPos tower) {
		if (level != level.getServer().overworld()) {
			return;
		}
		boolean more = active != null;
		if (active == null) {
			for (Case next : Case.values()) {
				if (available(next)) {
					open(next, tower);
					break;
				}
			}
		}
		if (active != null && step != Step.NIGHT) {
			String key = "case.slaviki_story." + action() + (more ? ".hint" : ".step");
			level.players().forEach(p -> p.displayClientMessage(Component.translatable(key), false));
		}
	}

	public void note(ServerPlayer reader, int id) {
		if (active != null || reader.isSpectator() || reader.serverLevel() != reader.serverLevel().getServer().overworld()) {
			return;
		}
		for (Case next : Case.values()) {
			if (available(next) && next.wrote(id)) {
				open(next, reader.blockPosition());
				return;
			}
		}
	}

	private String action() {
		return switch (active) {
			case RYABOV -> "skier";
			case ARSENYEVA -> readings.isEmpty() ? "relay" : "weather";
			case DOROHOV -> broken == null ? "power" : "line";
			case GUSHCHIN -> "supper";
			case KLIMOV -> book ? "book" : "grave";
		};
	}

	public CompoundTag goal(ServerLevel level, ServerPlayer reader) {
		if (active == null) {
			return null;
		}
		BlockPos here = reader == null || reader.level() != level ? from : reader.blockPosition();
		if (step == Step.NIGHT) {
			return Lead.make(mistake ? "visit" : "night", here, null, -1);
		}
		BlockPos to = switch (active) {
			case RYABOV -> duty.fork() == null ? from : duty.fork();
			case ARSENYEVA -> readings.isEmpty() ? relayPos(level, here) : tower(level, here, true);
			case DOROHOV -> broken == null ? tower(level, here, false) : broken;
			case GUSHCHIN, KLIMOV -> duty.places().where();
		};
		return Lead.make(action(), here, to, active == Case.GUSHCHIN ? level.getServer().getPlayerCount() : -1);
	}

	private static BlockPos relayPos(ServerLevel level, BlockPos here) {
		BlockPos near = ParkMap.nearestPos(level, here, Sites.RELAY, List.of(), 3200);
		return near != null ? near : Sites.find(level, Sites.RELAY);
	}

	private static BlockPos tower(ServerLevel level, BlockPos here, boolean terminal) {
		return Towers.of(level).all().stream().filter(t -> terminal ? !t.terminals.isEmpty() : t.generator != null)
				.min(Comparator.comparingDouble(t -> t.at().distSqr(here))).map(Towers.Tower::at).orElse(null);
	}

	/** Рычаг на мачте можно щёлкнуть повторно, даже если связь уже есть. */
	public void relay(ServerPlayer reader) {
		ServerLevel level = reader.serverLevel();
		if (active != Case.ARSENYEVA || step == Step.NIGHT || level != level.getServer().overworld()) {
			return;
		}
		if (readings.isEmpty()) {
			step = Step.SCENE;
			readings = (10 + level.random.nextInt(90)) + " " + (10 + level.random.nextInt(90)) + " " + (10 + level.random.nextInt(90));
			setDirty();
		}
		reader.displayClientMessage(Component.translatable("case.slaviki_story.numbers", readings), true);
	}

	public boolean enter(ServerPlayer player, String line) {
		if (active != Case.ARSENYEVA || readings.isEmpty() || step == Step.NIGHT || player.isSpectator()
				|| player.serverLevel() != player.serverLevel().getServer().overworld() || !line.matches("[0-9]+ +[0-9]+ +[0-9]+")) {
			return false;
		}
		finish(!line.replaceAll(" +", " ").equals(readings));
		return true;
	}

	public boolean line(BlockPos post) {
		return active == Case.DOROHOV && step == Step.SCENE && broken != null && broken.equals(post);
	}

	/** Выбор на месте один для всей смены. */
	public boolean use(ServerPlayer player, BlockPos pos) {
		if (step != Step.SCENE || player.isSpectator() || !player.isAlive() || !player.canInteractWithBlock(pos, 2)
				|| player.serverLevel() != player.serverLevel().getServer().overworld()) {
			return false;
		}
		if (active == Case.RYABOV) {
			for (boolean his : new boolean[]{true, false}) {
				List<BlockPos> line = duty.trail(his);
				if (!line.isEmpty()) {
					BlockPos end = line.getLast();
					// Если на воде вешка не встала, засчитываем берег у конца лыжни.
					boolean shore = end.getY() == 0 && Math.hypot(pos.getX() - end.getX(), pos.getZ() - end.getZ()) < 7;
					if (shore || pos.equals(end) || !his && (pos.equals(end.above()) || pos.equals(end.above(2)))) {
						finish(!his);
						return true;
					}
				}
			}
			return false;
		}
		if (!duty.places().ready()) {
			return false;
		}
		ServerLevel level = player.serverLevel();
		BlockPos at = duty.places().where();
		if (active == Case.KLIMOV && book && pos.equals(at) && level.getBlockState(pos).is(Blocks.LECTERN)) {
			duty.places().crossOut(level, player, "case.slaviki_story.crossed");
			finish(false);
			return true;
		}
		if (active != Case.GUSHCHIN || !pos.equals(at.below()) || !level.getBlockState(pos).is(StoryInit.TABLE)) {
			return false;
		}
		// На одном столе помещается шесть. Большая компания может придвинуть ещё столы.
		int mugs = 0;
		for (BlockPos place : BlockPos.betweenClosed(at.offset(-3, 0, -3), at.offset(3, 0, 3))) {
			if (ru.slaviki.horror.park.Atlas.live(level, place) && level.getBlockState(place.below()).is(StoryInit.TABLE)
					&& level.getBlockState(place).getBlock() instanceof MugsBlock) {
				mugs += level.getBlockState(place).getValue(MugsBlock.COUNT);
			}
		}
		finish(mugs != level.getServer().getPlayerCount());
		return true;
	}

	public void spliced(BlockPos post) {
		if (line(post)) {
			finish(false);
		}
	}

	private void finish(boolean wrong) {
		if (step == Step.SCENE) {
			mistake = wrong;
			step = Step.NIGHT;
			setDirty();
		}
	}

	public void tick(ServerLevel level) {
		if (level != level.getServer().overworld() || active == null && !has(Gift.FORECAST) && !has(Gift.WARNING)) {
			return;
		}
		List<ServerPlayer> here = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
		if (here.isEmpty()) {
			return;
		}
		long time = Math.floorMod(level.getDayTime(), 24000L);
		boolean dark = time >= 12000 && time < 22700;
		if (step == Step.CLUE) {
			step = Step.SCENE;
			setDirty();
		}
		if (step == Step.SCENE) {
			scene(level, here);
		}
		if (step == Step.NIGHT && dark) {
			Shift.SIGN.invoker().heard(level, mistake ? Shift.Sign.VISIT : Shift.Sign.CALM,
					mistake ? here.get(level.random.nextInt(here.size())).getUUID() : null);
			Case done = active;
			close();
			if (done == Case.DOROHOV) {
				Towers towers = Towers.of(level);
				towers.all().forEach(t -> t.reserve *= 2);
				towers.setDirty();
			}
			here.forEach(p -> say(p, "return." + done.who));
		}
		if (dark) {
			radio(level, here, time);
		}
	}

	private void scene(ServerLevel level, List<ServerPlayer> here) {
		switch (active) {
			case RYABOV -> {
				if (duty.fork() == null) {
					duty.lay(level, from);
					setDirty();
				}
				duty.skier(level, this, here);
			}
			case DOROHOV -> {
				if (broken == null) {
					broken = duty.breakLine(level, this);
				} else if (ru.slaviki.horror.park.Atlas.live(level, broken) && !(level.getBlockState(broken).getBlock() instanceof WaymarkBlock)) {
					Towers.of(level).splice(level, broken);
					finish(true);
				} else if (Towers.of(level).all().stream().noneMatch(t -> broken.equals(t.severedAt))) {
					if (ru.slaviki.horror.park.Atlas.live(level, broken)) {
						Trails.cut(level, broken, false);
					}
					finish(true);
				}
			}
			case GUSHCHIN, KLIMOV -> {
				Errand task = active == Case.GUSHCHIN ? Errand.SUPPER : book ? Errand.BOOK : Errand.GRAVE;
				var place = duty.places();
				if (place.prepare(level, this, task, here) == null) {
					return;
				}
				BlockPos at = place.where();
				if (task == Errand.GRAVE && place.dug(level)) {
					book = true;
					duty = new Duty();
					setDirty();
				} else if (task == Errand.BOOK && !level.getBlockState(at).is(Blocks.LECTERN)
						|| task == Errand.SUPPER && !level.getBlockState(at.below()).is(StoryInit.TABLE)) {
					finish(true);
				}
			}
			case ARSENYEVA -> {
				// Ждём рычаг и строку с терминала.
			}
		}
	}

	private void close() {
		closed.add(active);
		active = null;
		step = Step.CLOSED;
		duty = new Duty();
		from = broken = null;
		book = mistake = false;
		readings = "";
		setDirty();
	}

	private void radio(ServerLevel level, List<ServerPlayer> here, long time) {
		long day = Story.day(level);
		if (has(Gift.FORECAST) && forecast != day && time < 13300 && here.stream().anyMatch(Duty::onAir)) {
			String kind = Memory.of(level).evening(level).name().toLowerCase(Locale.ROOT);
			here.stream().filter(Duty::onAir).forEach(p -> say(p, "forecast." + kind));
			forecast = day;
			setDirty();
		}
		if (!has(Gift.WARNING) || warned == day) {
			return;
		}
		Director director = Director.of(level.getServer());
		var body = director == null ? null : director.body();
		if (body != null && body.level() == level && body.mimic() != null) {
			for (ServerPlayer player : here) {
				if (body.distanceToSqr(player) < 400 && Radios.working(player) != null) {
					say(player, "warning");
					warned = day;
					setDirty();
				}
			}
		}
	}

	private static void say(ServerPlayer player, String key) {
		player.playNotifySound(StoryInit.SHIFT, SoundSource.VOICE, .9f, 1);
		player.displayClientMessage(Component.translatable("case.slaviki_story." + key), false);
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		for (Case done : closed) {
			tag.putBoolean(done.name(), true);
		}
		if (active != null) {
			tag.putString("Active", active.name());
			tag.putString("Step", step.name());
			tag.putLong("From", from.asLong());
			tag.put("Duty", duty.save());
			tag.putBoolean("Book", book);
			tag.putBoolean("Mistake", mistake);
			tag.putString("Readings", readings);
			if (broken != null) {
				tag.putLong("Broken", broken.asLong());
			}
		}
		tag.putBoolean("Spent", spent);
		tag.putLong("Forecast", forecast);
		tag.putLong("Warned", warned);
		tag.putLong("Helped", helped);
		return tag;
	}

	static Cases load(CompoundTag tag, HolderLookup.Provider registries) {
		Cases cases = new Cases();
		for (Case done : Case.values()) {
			if (tag.getBoolean(done.name())) {
				cases.closed.add(done);
			}
		}
		for (Case next : Case.values()) {
			if (next.name().equals(tag.getString("Active")) && cases.available(next)) {
				cases.active = next;
				cases.step = Step.CLUE;
				for (Step step : Step.values()) {
					if (step != Step.CLOSED && step.name().equals(tag.getString("Step"))) {
						cases.step = step;
					}
				}
				cases.from = BlockPos.of(tag.getLong("From"));
				cases.duty.load(tag.getCompound("Duty"));
				cases.book = tag.getBoolean("Book");
				cases.mistake = tag.getBoolean("Mistake");
				cases.readings = tag.getString("Readings");
				cases.broken = tag.contains("Broken") ? BlockPos.of(tag.getLong("Broken")) : null;
			}
		}
		cases.helped = tag.contains("Helped") ? tag.getLong("Helped") : -1;
		cases.spent = tag.getBoolean("Spent");
		cases.forecast = tag.contains("Forecast") ? tag.getLong("Forecast") : -1;
		cases.warned = tag.contains("Warned") ? tag.getLong("Warned") : -1;
		return cases;
	}
}
