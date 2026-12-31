package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.home.SlowDoors;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.yule.GarlandBlock;

/**
 * Гирлянда гаснет по одной лампе в его сторону. Когда загорается снова, дверь или ставни открыты, а если открывать нечего, за стеклом он.
 * Приёмы: ожидание сильнее удара; ненадёжное знакомое.
 */
public final class GarlandAct extends WindowAct {
	public static final String ID = "garland";
	private static final int LEAST = 4, MOST = 40, BLIND = 60;
	private final List<BlockPos> lamps;
	private final int every;
	/** Что погасил он сам: только это и зажигает обратно */
	private final List<BlockPos> dark = new ArrayList<>();
	private int out;
	private boolean opened;

	private GarlandAct(Stage s, House.Opening place, List<BlockPos> lamps) {
		super(ID, s, place);
		// дальняя от него гаснет первой, темнота идёт к окну
		this.lamps = lamps.stream().sorted(Comparator.comparingDouble(p -> -p.getCenter().distanceTo(place.center()))).toList();
		every = Math.max(3, Math.min(14, 120 / this.lamps.size()));
	}

	private static List<BlockPos> lit(Stage s) {
		List<BlockPos> found = new ArrayList<>();
		var box = s.house().bounds.inflate(2);
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			BlockState state = s.level().getBlockState(pos);
			if (state.getBlock() instanceof GarlandBlock && state.getValue(CopperBulbBlock.LIT) && found.size() < MOST) {
				found.add(pos.immutable());
			}
		}
		return found;
	}

	static double weight(Stage s) {
		return s.inside() && s.night() && lit(s).size() >= LEAST && window(s, 14, o -> true) != null ? 1.2 * Math.max(.5, s.drawn()) : 0;
	}

	static GarlandAct plan(Stage s) {
		List<BlockPos> lamps = s.house() == null ? List.of() : lit(s);
		House.Opening place = lamps.size() < LEAST ? null : window(s, 16, o -> true);
		return place == null ? null : new GarlandAct(s, place, lamps);
	}

	private void set(BlockPos pos, boolean on) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof GarlandBlock && state.getValue(CopperBulbBlock.LIT) != on) {
			level.setBlock(pos, state.setValue(CopperBulbBlock.LIT, on), 3);
			Towers.of(level).string(List.of(pos), on);
		}
	}

	private boolean on(BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof GarlandBlock && state.getValue(CopperBulbBlock.LIT);
	}

	@Override
	protected boolean shows() {
		return false;
	}

	@Override
	protected void broken() {
		dark.forEach(pos -> set(pos, true));
		dark.clear();
	}

	@Override
	protected boolean cue() {
		return at > 40;
	}

	@Override
	protected void play() {
		if (out < lamps.size()) {
			wall();
			if (out > 0 && on(lamps.get(out - 1))) {
				off();        // лампу зажгли обратно: заметили, и он отступает
				return;
			}
			if (at % every == 0) {
				BlockPos pos = lamps.get(out++);
				set(pos, false);
				dark.add(pos);
				level.playSound(null, pos, StoryInit.LIGHT_SWITCH_CLICK, SoundSource.BLOCKS, .35f, 1.7f);
				if (out == 1) {
					wake();
					scared(.15f);
				}
				if (out == lamps.size()) {
					next();
				}
			}
			return;
		}
		if (at == 12) {
			opened = open();
			scared(.2f);
		}
		if (opened) {
			wall();
		} else {
			front(0, .1);
			me.look(target.getEyePosition(), 10);
		}
		if (at == BLIND) {
			broken();
			scared(.35f);
			if (!opened) {
				sting(watcher(30));
			}
		}
		if (at > BLIND + (opened ? 4 : 18)) {
			off();
		}
	}

	/** Дверь этого дома, а если она открыта или железная - ставни. false - открывать нечего */
	private boolean open() {
		for (House.Opening one : house.openings) {
			if (one.kind() == House.Kind.DOOR && level.getBlockState(one.pos()).getBlock() instanceof DoorBlock && SlowDoors.open(level, one.pos(), me, 40)) {
				return true;
			}
		}
		for (House.Opening one : house.openings) {
			BlockPos pos = one.pos().relative(one.out());
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof ShutterBlock && !state.getValue(ShutterBlock.OPEN)) {
				level.setBlock(pos, state.setValue(ShutterBlock.OPEN, true), 3);
				return true;
			}
		}
		return false;
	}
}
