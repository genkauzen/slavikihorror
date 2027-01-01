package ru.slaviki.horror.story;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Дверь для тестов из другого пакета */
public final class StoryTestAccess {
	private StoryTestAccess() {
	}

	/** Найденная вещь пропала: null - плита вернёт её через сутки и не раньше, иначе что не так */
	public static String lostRelic(ServerPlayer player) {
		long now = player.level().getGameTime();
		Story story = new Story();
		BlockPos slab = player.blockPosition();
		story.laid(player.serverLevel(), player, Relic.BELL, slab);
		if (story.lost(now + 90000) != null) {
			return "вернула вещь, которая лежит на плите";
		}
		story.finished(player.serverLevel(), false);
		story.returned(Relic.BELL, player.serverLevel());
		if (story.lost(now + 20000) != null) {
			return "вернула слишком рано";
		}
		return story.lost(now + 24001 + 5) == Relic.BELL ? null : "не вернула потерянную вещь";
	}

	/** Оборвать линию у первой живой вышки с тропой: номер столбика или 0 */
	public static int snap(net.minecraft.server.level.ServerLevel level, Towers.Tower tower) {
		new Duty().snap(level, new Story());
		return tower.severed;
	}

	/** Дырка в календаре: день без дела или то же дело ближе чем через неделю. null - всё в порядке */
	public static String december() {
		var last = new java.util.HashMap<Errand, Integer>();
		for (int day = 1; day <= 31; day++) {
			Errand plan = December.plan(day);
			if (plan == null) {
				return "пустой день " + day;
			}
			Integer before = last.put(plan, day);
			if (before != null && day - before < 7) {
				return plan + " в дни " + before + " и " + day;
			}
		}
		return null;
	}

	/** Поставить место дня прямо здесь */
	public static BlockPos place(net.minecraft.server.level.ServerLevel level, Errand errand, ServerPlayer player, boolean again) {
		Story story = Story.of(level);
		story.set(errand, Story.day(level));
		story.duty().twist(again);
		for (int i = 0; i < 40 && !story.duty().places().ready(); i++) {
			story.duty().places().here(player.blockPosition().offset(3, 0, 3));
			story.duty().places().tick(level, story, errand, java.util.List.of(player));
		}
		return story.duty().places().ready() ? story.duty().places().where() : null;
	}

	public static void second(net.minecraft.server.level.ServerLevel level, ServerPlayer player) {
		Story story = Story.of(level);
		story.duty().places().tick(level, story, story.errand(), java.util.List.of(player));
	}

	public static int span(net.minecraft.server.level.ServerLevel level, Towers.Tower tower) {
		return Duty.span(level, tower).size();
	}

	// ---------- место за столом ----------

	/** Второй акт, эфир уже знаком, история на этой ступени */
	public static Vigil vigil(net.minecraft.server.level.ServerLevel level, Vigil.Step step) {
		Story story = new Story();
		level.getDataStorage().set("slaviki_story", story);
		net.minecraft.nbt.CompoundTag shift = story.shift().save();
		shift.putInt("Count", 3);
		story.shift().load(shift);
		story.setAct(level, 2);
		net.minecraft.nbt.CompoundTag tag = new Vigil().save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
		tag.putString("Step", step.name());
		Vigil vigil = Vigil.load(tag, level.registryAccess());
		level.getDataStorage().set("slaviki_vigil", vigil);
		return vigil;
	}

	/** Как после выхода из мира: и история, и ступень читаются заново */
	public static Vigil again(net.minecraft.server.level.ServerLevel level) {
		Vigil was = Vigil.of(level.getServer());
		net.minecraft.nbt.CompoundTag tag = was.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
		Vigil vigil = Vigil.load(tag, level.registryAccess());
		if (!vigil.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()).equals(tag)) {
			throw new IllegalStateException("после загрузки другое: " + tag);
		}
		level.getDataStorage().set("slaviki_vigil", vigil);
		level.getDataStorage().set("slaviki_story", Story.load(Story.of(level).save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess()));
		return vigil;
	}

	public static Vigil vigil(net.minecraft.server.level.ServerLevel level, net.minecraft.nbt.CompoundTag tag) {
		return Vigil.load(tag, level.registryAccess());
	}

	public static void evening(net.minecraft.server.level.ServerLevel level) {
		Story.of(level).shift().tick(level, Story.of(level));
	}

	public static void second(net.minecraft.server.level.ServerLevel level) {
		Vigil.of(level.getServer()).tick(level, Story.of(level));
	}

	public static int letter(net.minecraft.server.level.ServerLevel level, int streak) {
		return Vigil.of(level.getServer()).letter(level, Story.of(level), Story.day(level), streak);
	}

	public static boolean guest(net.minecraft.server.level.ServerLevel level) {
		return Vigil.of(level.getServer()).guest(Story.day(level));
	}

	public static boolean speaks(net.minecraft.server.level.ServerLevel level) {
		return Vigil.of(level.getServer()).speaks(Story.day(level));
	}

	/** Последнее сообщение эфира так, как оно лежит в сохранении */
	public static net.minecraft.nbt.CompoundTag saved(net.minecraft.server.level.ServerLevel level) {
		var log = Story.of(level).shift().save().getList("Log", 10);
		return log.getCompound(log.size() - 1);
	}

	public static net.minecraft.nbt.CompoundTag shift(net.minecraft.server.level.ServerLevel level) {
		return Story.of(level).shift().save();
	}

	public static boolean forks(net.minecraft.server.level.ServerLevel level, BlockPos at) {
		return Vigil.forks(level, at);
	}

	public static int note(java.util.Collection<Integer> found, String place, boolean told) {
		return Notes.next(found, place, told);
	}

	// ---------- 1.3.0: доска, слухи, эпилог ----------

	public static void tick(net.minecraft.server.level.ServerLevel level) {
		Story story = Story.of(level);
		long today = Story.day(level);
		if (story.errand() == null) {
			story.set(Errand.BREAD, today);
		}
		story.board().tick(level, story);
		story.tick(level.getServer());
	}

	public static boolean sector(net.minecraft.server.level.ServerLevel level) {
		return Story.of(level).sector(level);
	}

	public static void boardTick(net.minecraft.server.level.ServerLevel level) {
		Story story = Story.of(level);
		story.board().tick(level, story);
	}

	public static void boardNight(net.minecraft.server.level.ServerLevel level, Shift.Sign sign) {
		Story story = Story.of(level);
		story.board().night(level, story, sign, null);
	}

	public static void loadBoard(net.minecraft.server.level.ServerLevel level, net.minecraft.nbt.CompoundTag tag) {
		Story.of(level).board().load(tag);
	}

	public static net.minecraft.nbt.CompoundTag saveBoard(net.minecraft.server.level.ServerLevel level) {
		return Story.of(level).board().save();
	}

	public static void markWon(net.minecraft.server.level.ServerLevel level) {
		Story.of(level).finished(level, true);
	}

	public static void setSlot(net.minecraft.server.level.ServerLevel level, boolean far, Outing outing) {
		net.minecraft.nbt.CompoundTag tag = Story.of(level).board().save();
		net.minecraft.nbt.CompoundTag slot = new net.minecraft.nbt.CompoundTag();
		slot.putString("Id", outing.name());
		slot.putInt("Goal", outing.goal);
		slot.putLong("Since", Story.day(level));
		tag.put(far ? "Far" : "Near", slot);
		Story.of(level).board().load(tag);
	}

	/** Как после перезагрузки мира: история и ретранслятор читаются из сохранённого */
	public static void reloadWinter(net.minecraft.server.level.ServerLevel level) {
		var registries = level.registryAccess();
		level.getDataStorage().set("slaviki_story", Story.load(Story.of(level).save(new net.minecraft.nbt.CompoundTag(), registries), registries));
		var relay = level.getDataStorage().get(new net.minecraft.world.level.saveddata.SavedData.Factory<>(Relay::new, Relay::load, null), "slaviki_relay");
		if (relay != null) {
			level.getDataStorage().set("slaviki_relay", Relay.load(relay.save(new net.minecraft.nbt.CompoundTag(), registries), registries));
		}
	}

	public static void hear(net.minecraft.server.level.ServerLevel level, String kind, int x, int z) {
		Story.of(level).dossier().hear(new Dossier.Place(kind, x, z));
	}

	public static void been(net.minecraft.server.level.ServerLevel level, String kind, int x, int z) {
		Story.of(level).dossier().add(new Dossier.Place(kind, x, z));
	}

	public static boolean knows(net.minecraft.server.level.ServerLevel level, String kind) {
		return Story.of(level).dossier().knows(kind);
	}

	public static boolean heardAt(net.minecraft.server.level.ServerLevel level, String kind, int x, int z) {
		return Story.of(level).dossier().heard().stream().anyMatch(p -> p.kind().equals(kind) && p.x() == x && p.z() == z);
	}

	public static void wellLit(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
		Story story = Story.of(level);
		story.board().wellLit(level, story, pos);
	}

	public static void zipArrived(net.minecraft.server.level.ServerLevel level, ServerPlayer player) {
		Story story = Story.of(level);
		story.board().zipArrived(level, story, player);
	}

	public static void zipRigged(net.minecraft.server.level.ServerLevel level) {
		Story story = Story.of(level);
		story.board().zipRigged(level, story);
	}

	public static void scratched(net.minecraft.server.level.ServerLevel level) {
		Story story = Story.of(level);
		story.board().scratched(level, story, null);
	}

	public static void giveNote(net.minecraft.server.level.ServerLevel level, int id) {
		Story.of(level).give(level, id);
	}
}
