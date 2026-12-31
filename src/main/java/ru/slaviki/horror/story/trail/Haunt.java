package ru.slaviki.horror.story.trail;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.ParkMap;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.yule.Yule;
import ru.slaviki.horror.track.Tracks;

/**
 * Процарапанная метка на щите: сегодня он крутится у этого места. Карта не врёт: там его следы по кругу и вещь,
 * которую он кому-то принёс, но и он сам охотнее придёт к тому, кто туда сунулся.
 */
public final class Haunt {
	private static final int ONE_IN = 8;
	private static final double COMES = 40;

	private Haunt() {
	}

	/** Места, где сегодня уже кто-то был. Лежит в мире: перезапуск не повторяет находку */
	private static final class Seen extends SavedData {
		private final Set<Long> met = new HashSet<>();
		private long day = -1;

		static Seen of(ServerLevel level) {
			return level.getServer().overworld().getDataStorage().computeIfAbsent(new Factory<>(Seen::new, Seen::load, null), "slaviki_haunt");
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
			tag.putLong("Day", day);
			tag.putLongArray("Met", met.stream().mapToLong(Long::longValue).toArray());
			return tag;
		}

		private static Seen load(CompoundTag tag, HolderLookup.Provider registries) {
			Seen seen = new Seen();
			seen.day = tag.getLong("Day");
			for (long at : tag.getLongArray("Met")) {
				seen.met.add(at);
			}
			return seen;
		}
	}

	/** Первые дни карта чистая */
	public static boolean today(long seed, long day, int x, int z) {
		RandomSource random = RandomSource.create(seed ^ day * 0x9E3779B97F4A7C15L ^ BlockPos.asLong(x, 0, z));
		random.nextInt();
		return day > 2 && random.nextInt(ONE_IN) == 0;
	}

	public static void tick(ServerLevel level) {
		if (level.getGameTime() % 60 != 23 || level.players().isEmpty()) {
			return;
		}
		long day = Night.day(level.getDayTime());
		Seen seen = Seen.of(level);
		if (day != seen.day) {
			seen.day = day;
			seen.met.clear();
			seen.setDirty();
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (ParkMap.Mark mark : ParkMap.known(level)) {
				if (Math.hypot(mark.x() - player.getX(), mark.z() - player.getZ()) < COMES && today(level.getSeed(), day, mark.x(), mark.z())
						&& seen.met.add(BlockPos.asLong(mark.x(), 0, mark.z()))) {
					seen.setDirty();
					meet(level, player, mark);
				}
			}
		}
	}

	public static void meet(ServerLevel level, ServerPlayer player, ParkMap.Mark mark) {
		// три четверти круга и цепочка прочь: ходил, стоял, ушёл в лес
		double start = level.random.nextDouble() * Math.PI * 2;
		Vec3 last = null;
		for (int i = 0; i <= 9; i++) {
			double angle = start + i * Math.PI / 6, far = 11 + level.random.nextDouble() * 3;
			Vec3 at = new Vec3(mark.x() + Math.cos(angle) * far, 0, mark.z() + Math.sin(angle) * far);
			if (last != null) {
				Tracks.of(level).lay(level, last, at, Tracks.Shape.BARE, Tracks.HIS);
			}
			last = at;
		}
		Vec3 away = new Vec3(last.x - mark.x(), 0, last.z - mark.z()).normalize();
		Tracks.of(level).lay(level, last, last.add(away.scale(26)), Tracks.Shape.BARE, Tracks.HIS);
		if (level.random.nextInt(5) < 3) {
			BlockPos drop = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(last.x, 0, last.z));
			ItemStack toy = new ItemStack(StoryInit.TOY);
			toy.set(StoryInit.TOY_KIND, Yule.of(level.getServer()).nextToy(level.random));
			ItemEntity thing = new ItemEntity(level, drop.getX() + .5, drop.getY() + .2, drop.getZ() + .5, toy);
			thing.setDeltaMovement(Vec3.ZERO);
			level.addFreshEntity(thing);
		}
		Director director = Director.of(level.getServer());
		if (director != null) {
			director.rumor(player, player.position(), 6);
		}
		ru.slaviki.horror.story.Story story = ru.slaviki.horror.story.Story.of(level);
		story.board().scratched(level, story, mark);
	}
}
