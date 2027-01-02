package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.park.Place;
import ru.slaviki.horror.story.StoryInit;

/**
 * Окна: люди идут по улице посёлка, а в домах впереди по одному гаснет свет. В последнем, наоборот, загорается, и там накрыт стол:
 * кружек на одну больше, чем гостей.
 * Приёмы: угроза идёт впереди, а не сзади; приглашение страшнее погони.
 */
public final class WindowsAct extends Act {
	public static final String ID = "windows";
	private static final int LEAST = 3, MOST = 6, LAMPS = 24;
	private static final double NEAR = 30;
	private static final int WAITS = 20 * 60 * 2;

	/** Дом на улице и его лампы */
	private record Home(BoundingBox box, List<BlockPos> lamps) {
		Vec3 middle() {
			return box.getCenter().getCenter();
		}

		boolean has(BlockPos pos) {
			return box.isInside(pos);
		}
	}

	private final List<Home> street;
	private final Home last;
	private final BlockPos table;
	private final Vec3 yard;
	/** Что погасил или зажёг он сам, и как было */
	private final Map<BlockPos, BlockState> was = new HashMap<>();
	private int next, waited, guests;
	private boolean laid, hidden;

	private WindowsAct(Stage s, List<Home> street, Home last, BlockPos table, Vec3 yard) {
		super(ID, s.level(), s.target());
		this.street = street;
		this.last = last;
		this.table = table;
		this.yard = yard;
	}

	static double weight(Stage s) {
		return s.night() && s.outside() && Wheels.ridden(s.target()) == null && Ways.place(s.target().position()) != null ? 1.5 : 0;
	}

	static WindowsAct plan(Stage s) {
		Place place = Ways.place(s.target().position());
		if (place == null) {
			return null;
		}
		Vec3 from = s.target().position(), way = s.target().getKnownMovement().multiply(1, 0, 1);
		Vec3 look = way.lengthSqr() > .002 ? way.normalize() : Vec3.directionFromRotation(0, s.target().getYRot());
		List<Home> ahead = new ArrayList<>();
		for (BoundingBox box : Ways.source.houses(place)) {
			Vec3 to = box.getCenter().getCenter().subtract(from).multiply(1, 0, 1);
			if (to.length() > 9 && to.length() < 78 && to.normalize().dot(look) > .15 && box.getXSpan() > 3 && box.getZSpan() > 3) {
				ahead.add(new Home(box, lamps(s.level(), box)));
			}
		}
		ahead.sort(Comparator.comparingDouble(home -> home.middle().distanceTo(from)));
		// последний - самый дальний, где есть место для стола
		for (int i = ahead.size() - 1; i >= LEAST - 1; i--) {
			Home home = ahead.get(i);
			BlockPos table = table(s.level(), home.box);
			List<Home> dark = ahead.subList(0, i).stream().filter(one -> one.lamps.stream().anyMatch(pos -> lit(s.level().getBlockState(pos)))).limit(MOST).toList();
			if (table == null || dark.size() < LEAST - 1) {
				continue;
			}
			double wide = Math.max(home.box.getXSpan(), home.box.getZSpan()) / 2.;
			Vec3 yard = null;
			for (int k = 0; k < 4 && yard == null; k++) {
				yard = Stage.spot(s.level(), home.middle(), wide + 2, wide + 12, p -> home.has(BlockPos.containing(p)) || Sight.anyoneSees(s.level(), p) ? 0 : 1 + p.distanceTo(from) * .02 + s.random().nextDouble() * .4);
			}
			if (yard != null) {
				return new WindowsAct(s, dark, home, table, yard);
			}
		}
		return null;
	}

	/** Лампы, которые умеют гаснуть сами. Факел и костёр - чужое тепло, их он не трогает */
	private static List<BlockPos> lamps(ServerLevel level, BoundingBox box) {
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
			if (found.size() >= LAMPS) {
				break;
			}
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && lamp(level.getBlockState(pos))) {
				found.add(pos.immutable());
			}
		}
		return found;
	}

	private static boolean lamp(BlockState state) {
		return state.hasProperty(BlockStateProperties.LIT) && !(state.getBlock() instanceof CampfireBlock) && !(state.getBlock() instanceof net.minecraft.world.level.block.AbstractFurnaceBlock)
				&& state.setValue(BlockStateProperties.LIT, true).getLightEmission() > 6;
	}

	private static boolean lit(BlockState state) {
		return lamp(state) && state.getValue(BlockStateProperties.LIT);
	}

	/** Стол в доме: готовый со свободным верхом или место на полу, где он встанет. Возвращает клетку стола */
	private static BlockPos table(ServerLevel level, BoundingBox box) {
		BlockPos free = null;
		double best = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(box.minX() + 1, box.minY(), box.minZ() + 1, box.maxX() - 1, box.maxY() - 1, box.maxZ() - 1)) {
			if (!ru.slaviki.horror.park.Atlas.live(level, pos) || !level.getBlockState(pos.above()).isAir()) {
				continue;
			}
			if (level.getBlockState(pos).is(StoryInit.TABLE)) {
				return pos.immutable();
			}
			double far = pos.distSqr(box.getCenter());
			if (far < best && level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP) && !level.canSeeSky(pos)) {
				best = far;
				free = pos.immutable();
			}
		}
		return free;
	}

	@Override
	public Vec3 stage() {
		return yard;
	}

	@Override
	public List<Vec3> entries() {
		return Ways.edges(level, yard, 14);
	}

	@Override
	protected boolean shared() {
		return true;
	}

	/** Для тестов: сколько домов уже погасло и накрыт ли стол */
	int darkened() {
		return next;
	}

	BlockPos table() {
		return laid ? table : null;
	}

	private void set(BlockPos pos, boolean on) {
		BlockState state = level.getBlockState(pos);
		if (lamp(state) && state.getValue(BlockStateProperties.LIT) != on) {
			was.putIfAbsent(pos, state);
			level.setBlock(pos, state.setValue(BlockStateProperties.LIT, on), 2 | 16);
		}
	}

	@Override
	protected void run() {
		me.steps(Intruder.Steps.SILENT);
		if (!hidden) {
			if (sneak(yard, Intruder.WALK, 1.4, true) || at > 20 * 25) {
				hidden = true;
				next();
			}
		} else {
			me.getNavigation().stop();
			me.look(last.middle(), 5);
			if (cornered(6)) {
				scared(.45f);
				leave(Intruder.RUN);
				return;
			}
			if (stared(18)) {
				return;
			}
		}
		if (next < street.size()) {
			dims();
			return;
		}
		if (!laid) {
			if (++waited > 50) {
				lay();
			}
			return;
		}
		waited++;
		boolean in = level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && last.has(p.blockPosition()));
		guests = in ? guests + 1 : 0;
		if (guests == 30) {
			// пришли к столу. Снаружи один раз стучат, как стучит хозяин, когда гости уже расселись
			scared(.45f);
			ends("пришли к столу");
			sound(IntruderSounds.KNOCK_WOOD, last.middle(), 1.3f, .8f);
			level.players().stream().filter(p -> last.has(p.blockPosition())).findFirst().ifPresent(p -> prey = p);
		}
		if (guests > 90) {
			leave(Intruder.CREEP);
		} else if (waited > WAITS && !in) {
			ends("не зашли");
			leave(Intruder.CREEP);
		}
	}

	/** Следующий дом гаснет, когда к нему подошли или долго на него смотрят */
	private void dims() {
		Home home = street.get(next);
		ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).min(Comparator.comparingDouble(p -> p.position().distanceToSqr(home.middle()))).orElse(null);
		double far = near == null ? 999 : near.position().distanceTo(home.middle());
		waited++;
		boolean looks = near != null && Sight.looks(near, home.middle(), 50);
		if (far > 110) {
			ends("ушли с улицы");
			leave(Intruder.CREEP);
			return;
		}
		if (waited < 45 || far > NEAR && !(looks && waited > 110) && waited < 20 * 14) {
			return;
		}
		home.lamps.forEach(pos -> set(pos, false));
		BlockPos at = home.lamps.isEmpty() ? home.box.getCenter() : home.lamps.getFirst();
		level.playSound(null, at, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, 1.4f, .8f);
		scared(.09f);
		next++;
		waited = 0;
	}

	private void lay() {
		if (!level.getBlockState(table).is(StoryInit.TABLE)) {
			if (!level.getBlockState(table).isAir()) {
				fail();
				return;
			}
			level.setBlock(table, StoryInit.TABLE.defaultBlockState(), 3);
		}
		int people = (int) level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.position().distanceTo(last.middle()) < 90).count();
		level.setBlock(table.above(), MugsBlock.of(Math.min(MugsBlock.MOST, people + 1), people + 1), 3);
		for (BlockPos pos : last.lamps) {
			set(pos, true);
			was.remove(pos);      // этот свет он оставляет: звал в гости
		}
		if (last.lamps.isEmpty()) {
			// ламп в доме нет - ставит свечу на пол у стола
			for (BlockPos pos : List.of(table.north(), table.south(), table.east(), table.west())) {
				if (level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)) {
					level.setBlock(pos, Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, 3).setValue(net.minecraft.world.level.block.CandleBlock.LIT, true), 3);
					break;
				}
			}
		}
		level.playSound(null, table, SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, 1.2f, 1.2f);
		scared(.15f);
		laid = true;
		waited = 0;
	}

	/** Ушёл - и окна снова светятся, будто ничего не было */
	@Override
	protected void undo() {
		was.forEach((pos, state) -> {
			if (level.getBlockState(pos).is(state.getBlock())) {
				level.setBlock(pos, state, 2 | 16);
			}
		});
		was.clear();
	}
}
