package ru.slaviki.horror.story.yule;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;
import ru.slaviki.horror.badge.Badges;
import ru.slaviki.horror.intruder.Director;
import ru.slaviki.horror.intruder.House;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.story.Errand;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.track.Tracks;

/**
 * Снеговик, который за ночь подходит к окну. На глазах не двигается никогда. Правило: сними с него ведро, и он обычный.
 * Не сняли - следующей ночью вернётся туда, где стоял.
 */
public final class Frosty {
	private static final int DAY = 5, REST = 4;
	/** Выходит, пока не так поздно; к рассвету он у окна, даже если ночь проспали */
	private static final int FROM = 13500, LATE = 20000, DAWN = 22500, MORNING = 25500;
	private static final double NEAR = 6, FAR = 40, STEP = 5;
	private static final double TALL = 1.7;

	private final Feast feast;
	/** home - где его слепили, at - где стоит сейчас, goal - куда идёт. at null - ничего не происходит */
	private BlockPos home, at, goal;
	private int turn, face;
	/** Сколько снега лежало под ним: уйдёт, и снег на месте */
	private int snow;
	private long night = -REST, next;

	Frosty(Feast feast) {
		this.feast = feast;
	}

	/** Этот ли снеговик сейчас ходит: к Intruder такой не поворачивается */
	public boolean leads(BlockPos pos) {
		return pos.equals(at);
	}

	/** Стоит не там, где его слепили */
	public boolean moved(BlockPos pos) {
		return pos.equals(at) && !at.equals(home);
	}

	public BlockPos at() {
		return at;
	}

	public BlockPos goal() {
		return goal;
	}

	void tick(ServerLevel level) {
		if (at == null) {
			long night = Feast.night(level);
			int hour = Feast.hour(level);
			// раз в несколько ночей и не в одну и ту же минуту
			if (night >= this.night + REST && hour > FROM && hour < LATE && Night.day(level.getDayTime()) >= DAY && level.random.nextInt(60) == 0
					&& Feast.calm(level) && Story.of(level).errand() != Errand.SNOWMEN) {
				begin(level);
			}
			return;
		}
		if (!ru.slaviki.horror.park.Atlas.live(level, at)) {
			return;
		}
		BlockState state = level.getBlockState(at);
		if (!whole(state)) {
			stop();       // раздели или его больше нет
			return;
		}
		long tonight = Feast.night(level);
		int hour = Feast.hour(level);
		if (tonight > night) {
			if (at.equals(home)) {
				stop();
			} else if (tonight > night + 1 || hour > DAWN) {
				back(level, state);
			}
			return;
		}
		if (at.equals(goal)) {
			return;
		}
		if (hour >= DAWN) {
			if (hour > MORNING) {
				goal = at;      // застали на полдороге: так и стоит
				feast.setDirty();
			} else if (free(level, goal, at) && !watched(level, goal)) {
				go(level, state, goal);
			}
		} else if (level.getGameTime() >= next) {
			BlockPos to = step(level);
			next = level.getGameTime() + 300 + level.random.nextInt(600);
			if (to != null) {
				go(level, state, to);
			}
			feast.setDirty();
		}
	}

	private static boolean whole(BlockState state) {
		return state.getBlock() instanceof SnowmanBlock && state.getValue(SnowmanBlock.DRESS) == SnowmanBlock.ALL;
	}

	/** Выбрать снеговика и окно. false - некому или некуда идти */
	public boolean begin(ServerLevel level) {
		Director director = Director.of(level.getServer());
		if (director == null || at != null) {
			return false;
		}
		for (ServerPlayer player : level.players()) {
			House house = player.isSpectator() ? null : director.home(player);
			if (house == null) {
				continue;
			}
			Vec3 center = house.bounds.getCenter();
			for (BlockPos one : SnowmanBlock.near(level, center, FAR + 12).stream().sorted(java.util.Comparator.comparingDouble(p -> p.getCenter().distanceToSqr(center))).toList()) {
				double far = one.getCenter().subtract(center).horizontalDistance();
				if (far < NEAR || far > FAR || !whole(level.getBlockState(one)) || house.contains(one)) {
					continue;
				}
				BlockPos to = window(level, house, one);
				if (to == null || to.closerThan(one, 3)) {
					continue;
				}
				home = at = one.immutable();
				goal = to;
				turn = level.getBlockState(one).getValue(SnowmanBlock.TURN);
				snow = 0;
				night = Feast.night(level);
				next = 0;
				feast.setDirty();
				return true;
			}
		}
		return false;
	}

	/** Место под окном лицом внутрь. Окна высоко, как у вышки, - встанет внизу и будет смотреть на неё */
	private BlockPos window(ServerLevel level, House house, BlockPos from) {
		BlockPos best = null;
		for (House.Opening one : house.openings) {
			for (double away : new double[]{1.5, .5}) {        // дальше от стены ставням есть где закрыться
				BlockPos to = BlockPos.containing(one.stand(away));
				if (one.kind() == House.Kind.WINDOW && free(level, to, from) && !house.contains(to) && (best == null || to.distSqr(from) < best.distSqr(from))) {
					best = to;
					face = SnowmanBlock.turn(to.getCenter(), one.center());
					break;
				}
			}
		}
		if (best != null) {
			return best;
		}
		BlockPos middle = BlockPos.containing(house.bounds.getCenter());
		for (int far = 0; far <= 12; far++) {
			for (int i = 0; i < 8; i++) {
				Vec3 way = Vec3.directionFromRotation(0, i * 45);
				BlockPos to = ground(level, middle.offset((int) Math.round(way.x * far), 0, (int) Math.round(way.z * far)));
				if (free(level, to, from) && !house.contains(to) && to.getY() <= house.bounds.minY + 1) {
					face = SnowmanBlock.turn(to.getCenter(), middle.getCenter());
					return to;
				}
			}
		}
		return null;
	}

	/** Верх земли или снега в этой колонке, под навесом из листвы тоже */
	private static BlockPos ground(ServerLevel level, BlockPos at) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		return level.getBlockState(top.below()).is(Blocks.SNOW) ? top.below() : top;
	}

	/** Встанет ли здесь, ничего не сломав */
	private static boolean free(ServerLevel level, BlockPos to, BlockPos from) {
		return to.equals(from) || ru.slaviki.horror.park.Atlas.live(level, to) && Feast.empty(level, to) && Feast.empty(level, to.above()) && Block.canSupportCenter(level, to.below(), Direction.UP)
				&& !(level.getBlockState(to.below()).getBlock() instanceof SnowLayerBlock) && level.getEntities(null, new AABB(to).expandTowards(0, 1, 0)).isEmpty();
	}

	/** Видят его самого или место, куда он встанет; рядом с человеком он тоже не ходит */
	private boolean watched(ServerLevel level, BlockPos to) {
		return Feast.seen(level, at, TALL) || Feast.seen(level, to, TALL) || Sight.nearest(level, to.getCenter()) < 3;
	}

	/** Следующее место, на несколько шагов ближе к окну, но не через крышу. null - смотрят или некуда */
	private BlockPos step(ServerLevel level) {
		if (at.closerThan(goal, STEP)) {
			return free(level, goal, at) && !watched(level, goal) ? goal : null;
		}
		Vec3 way = goal.getCenter().subtract(at.getCenter()).multiply(1, 0, 1).normalize();
		for (int i = 0; i < 12; i++) {
			Vec3 turned = way.yRot((float) Math.toRadians(level.random.nextInt(2 * (15 + i * 5) + 1) - 15 - i * 5));
			BlockPos to = ground(level, at.offset((int) Math.round(turned.x * (STEP - i / 4)), 0, (int) Math.round(turned.z * (STEP - i / 4))));
			if (to.distSqr(goal) < at.distSqr(goal) && to.getY() <= Math.max(at.getY(), goal.getY()) + 2 && free(level, to, at) && !watched(level, to)) {
				return to;
			}
		}
		return null;
	}

	private void go(ServerLevel level, BlockState state, BlockPos to) {
		BlockPos from = at;
		put(level, state.setValue(SnowmanBlock.TURN, to.equals(goal) ? face : SnowmanBlock.turn(to.getCenter(), goal.getCenter())), to);
		Tracks.of(level).lay(level, Vec3.atBottomCenterOf(from), Vec3.atBottomCenterOf(to), Tracks.Shape.DRAG, .55);
		// за стеной слышно, как по снегу протащили тяжёлое
		for (BlockPos each : List.of(from, to)) {
			level.playSound(null, each, SoundEvents.SNOW_STEP, SoundSource.BLOCKS, 1.1f, .5f);
		}
	}

	private void put(ServerLevel level, BlockState state, BlockPos to) {
		BlockPos from = at;
		int under = level.getBlockState(to).is(Blocks.SNOW) ? level.getBlockState(to).getValue(SnowLayerBlock.LAYERS) : 0;
		at = to;        // сначала запомнить: снятый блок спросит, он ли это
		level.setBlock(from, snow > 0 ? Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, snow) : Blocks.AIR.defaultBlockState(), 3);
		level.setBlock(to, state, 3);
		snow = under;
		feast.setDirty();
	}

	/** Под утро он снова там, где его слепили, а от окна к нему ведут босые следы */
	private void back(ServerLevel level, BlockState state) {
		if (!ru.slaviki.horror.park.Atlas.live(level, home) || watched(level, home)) {
			return;
		}
		if (free(level, home, at)) {
			BlockPos from = at;
			put(level, state.setValue(SnowmanBlock.TURN, turn), home);
			Tracks.of(level).lay(level, Vec3.atBottomCenterOf(from), Vec3.atBottomCenterOf(home), Tracks.Shape.BARE, Tracks.HIS);
		}
		stop();
	}

	private void stop() {
		home = at = goal = null;
		snow = 0;
		feast.setDirty();
	}

	/** Ходившего сломали: внутри лоскут чужого пальто */
	void broken(ServerLevel level, BlockPos pos) {
		if (moved(pos)) {
			Block.popResource(level, pos, new ItemStack(Badges.SCRAP));
			stop();
		}
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putLong("Night", night);
		if (at != null) {
			tag.putLong("Home", home.asLong());
			tag.putLong("At", at.asLong());
			tag.putLong("Goal", goal.asLong());
			tag.putInt("Turn", turn);
			tag.putInt("Face", face);
			tag.putInt("Snow", snow);
		}
		return tag;
	}

	void load(CompoundTag tag) {
		night = tag.contains("Night") ? tag.getLong("Night") : -REST;
		if (tag.contains("At")) {
			home = BlockPos.of(tag.getLong("Home"));
			at = BlockPos.of(tag.getLong("At"));
			goal = BlockPos.of(tag.getLong("Goal"));
			turn = Math.floorMod(tag.getInt("Turn"), 8);
			face = Math.floorMod(tag.getInt("Face"), 8);
			snow = Math.clamp(tag.getInt("Snow"), 0, 8);
		}
	}
}
