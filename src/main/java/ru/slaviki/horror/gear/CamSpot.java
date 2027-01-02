package ru.slaviki.horror.gear;

import java.util.Arrays;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import ru.slaviki.horror.story.GeneratorBlock;
import ru.slaviki.horror.story.RadioBlock;
import ru.slaviki.horror.story.Sites;
import ru.slaviki.horror.story.TerminalBlock;
import ru.slaviki.horror.story.Towers;

/**
 * Где стоит камера, словами: что рядом с ней (kind), что это за место (site) и сколько блоков до земли снаружи.
 * site начинается с '#', если это ключ перевода; иначе это имя метки, которое придумали сами игроки.
 */
public record CamSpot(String kind, String site, int height) {
	public static final CamSpot UNKNOWN = new CamSpot("", "", 0);
	/** Выше и ниже стольких блоков от земли - уже другой ярус */
	public static final int STOREY = 4;
	private static final int REACH = 5, TALL = 3;
	/** Кольцо, по которому меряется земля: шире кабины вышки и обычного дома */
	private static final int RING = 14, PROBES = 16;
	private static final double TOWER = 12, MARK = 20;

	public static CamSpot of(ServerLevel level, BlockPos pos) {
		int height = height(level, pos);
		String kind = kind(level, pos, height);
		return new CamSpot(kind, site(level, pos, kind, height), height);
	}

	/** Относительно земли вокруг, а не крыши над головой. Овраг под открытым небом подвалом не считается. */
	private static int height(ServerLevel level, BlockPos pos) {
		int[] ground = new int[PROBES];
		int count = 0;
		for (int i = 0; i < PROBES; i++) {
			double angle = Math.PI * 2 * i / PROBES;
			BlockPos at = pos.offset((int) Math.round(Math.cos(angle) * RING), 0, (int) Math.round(Math.sin(angle) * RING));
			if (ru.slaviki.horror.park.Atlas.live(level, at)) {
				ground[count++] = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
			}
		}
		if (count == 0) {
			return 0;
		}
		Arrays.sort(ground, 0, count);
		int height = pos.getY() - ground[count / 2];
		return height <= -STOREY && level.canSeeSky(pos.above()) ? -STOREY + 1 : height;
	}

	private static String kind(ServerLevel level, BlockPos pos, int height) {
		String best = "";
		int rank = Integer.MAX_VALUE;
		int logs = 0;
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-REACH, -TALL, -REACH), pos.offset(REACH, TALL, REACH))) {
			BlockState state = level.getBlockState(at);
			if (state.isAir()) {
				continue;
			}
			if (state.is(BlockTags.LOGS)) {
				logs++;
			}
			int found = rank(state);
			if (found < rank) {
				rank = found;
				best = KINDS[found];
			}
		}
		if (!best.isEmpty() && rank < DOOR) {
			return best;
		}
		if (height <= -STOREY) {
			return "cellar";
		}
		boolean open = level.canSeeSky(pos.above());
		if (open && height >= STOREY) {
			return "roof";
		}
		return !best.isEmpty() ? best : !open && logs < 6 ? "room" : logs >= 6 ? "forest" : "yard";
	}

	/** Чем раньше в списке, тем точнее говорит о месте */
	private static final String[] KINDS = {"generator", "radio", "bed", "stove", "fire", "workshop", "store", "door", "stairs", "water"};
	private static final int DOOR = 7;

	private static int rank(BlockState state) {
		var block = state.getBlock();
		return block instanceof GeneratorBlock ? 0
				: block instanceof TerminalBlock || block instanceof RadioBlock ? 1
				: block instanceof BedBlock ? 2
				: block instanceof AbstractFurnaceBlock ? 3
				: block instanceof CampfireBlock ? 4
				: block instanceof CraftingTableBlock ? 5
				: block instanceof ChestBlock || block instanceof BarrelBlock ? 6
				: block instanceof DoorBlock ? DOOR
				: block instanceof LadderBlock || block instanceof StairBlock ? 8
				: state.getFluidState().is(FluidTags.WATER) ? 9 : Integer.MAX_VALUE;
	}

	private static String site(ServerLevel level, BlockPos pos, String kind, int height) {
		GearState.Marker mark = null;
		double near = MARK * MARK;
		for (GearState.Marker marker : GearState.of(level.getServer()).markers()) {
			if (marker.name().isBlank() || !marker.pos().dimension().equals(level.dimension())) {
				continue;
			}
			double x = marker.pos().pos().getX() - pos.getX(), z = marker.pos().pos().getZ() - pos.getZ(), far = x * x + z * z;
			if (far < near) {
				near = far;
				mark = marker;
			}
		}
		if (mark != null) {
			return mark.name().strip();
		}
		Towers.Tower tower = Towers.of(level).near(pos, (int) TOWER);
		if (tower != null && level.dimension() == net.minecraft.world.level.Level.OVERWORLD && tall(level, tower.at())) {
			return "#tower";
		}
		for (String site : new String[]{Sites.CASTLE, Sites.CAMP, Sites.CRYPT, Sites.HUT, Sites.VILLAGE}) {
			if (Sites.inside(level, pos, site)) {
				return "#" + site;
			}
		}
		return kind.equals("bed") || kind.equals("stove") ? "#home" : "";
	}

	/** Генератор и рацию ставят и в обычном доме: вышкой зовём только то, что правда стоит высоко */
	private static boolean tall(ServerLevel level, BlockPos cabin) {
		return ru.slaviki.horror.park.Atlas.live(level, cabin) && height(level, cabin) >= 2 * STOREY;
	}

	/** Камеры, чьи места пора назвать заново: список на планшете обновится сам */
	static void name(TripodEntity camera) {
		if (camera.getLevel() instanceof ServerLevel level) {
			GearState.of(level.getServer()).spot(GlobalPos.of(level.dimension(), camera.getBlockPos()), of(level, camera.getBlockPos()));
		}
	}
}
