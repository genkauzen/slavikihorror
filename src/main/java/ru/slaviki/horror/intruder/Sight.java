package ru.slaviki.horror.intruder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.SlavikiHorror;
import ru.slaviki.horror.api.Thin;
import ru.slaviki.horror.night.Frost;

/** Честный взгляд, один для Intruder и для игроков: стекло и решётки прозрачны, стены, глухие двери и густая листва - нет */
public final class Sight {
	public static final TagKey<Block> SEE_THROUGH = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(SlavikiHorror.MOD_ID, "see_through"));
	/** Столько блоков пышной листвы на пути уже ничего не показывают */
	private static final int DENSE = 2;
	/** Дальше не видно ничего */
	private static final double FAR = 200;

	private Sight() {
	}

	public static boolean clear(BlockGetter level, Vec3 from, Vec3 to) {
		return clear(level, from, to, DENSE);
	}

	/** dense - сколько блоков листвы закрывают взгляд */
	public static boolean clear(BlockGetter level, Vec3 from, Vec3 to, int dense) {
		if (from.distanceToSqr(to) > FAR * FAR) {
			return false;
		}
		int[] leaves = {0};
		long[] chunk = {Long.MIN_VALUE};
		return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
			// взгляд не должен загружать, а тем более создавать землю между далёкими людьми
			long here = net.minecraft.world.level.ChunkPos.asLong(pos);
			if (here != chunk[0] && world instanceof net.minecraft.server.level.ServerLevel server) {
				if (!ru.slaviki.horror.park.Atlas.live(server, pos)) {
					return false;
				}
				chunk[0] = here;
			}
			BlockState state = world.getBlockState(pos);
			if (state.isAir()) {
				return null;
			}
			if (state.getBlock() instanceof LeavesBlock) {
				return ++leaves[0] >= dense ? false : null;
			}
			if (world instanceof Level where && Frost.on(where, pos, state)) {
				return false;       // иней
			}
			if (seeThrough(state) || state.getCollisionShape(world, pos).isEmpty()) {
				return null;
			}
			// полка и штанга шкафа нужны прицелу, взгляду они не мешают
			var shape = state.getBlock() instanceof ru.slaviki.horror.home.WardrobeBlock ? state.getCollisionShape(world, pos) : state.getShape(world, pos);
			return shape.clip(from, to, pos.immutable()) != null ? false : null;
		}, world -> true);
	}

	/** Листва, высокая трава, кусты и цветы — то, что скрывает силуэт и шуршит */
	public static boolean isFoliage(BlockState state) {
		Block block = state.getBlock();
		return block instanceof LeavesBlock
				|| block instanceof TallGrassBlock
				|| block instanceof DoublePlantBlock
				|| block instanceof SweetBerryBushBlock
				|| state.is(BlockTags.REPLACEABLE_BY_TREES)
				|| state.is(BlockTags.FLOWERS);
	}

	/** Сколько различных блоков листвы, травы, кустов и цветов пересекает луч */
	public static int foliage(Level level, Vec3 from, Vec3 to) {
		if (from.distanceToSqr(to) > FAR * FAR) {
			return 0;
		}
		int[] count = {0};
		long[] chunk = {Long.MIN_VALUE};
		long[] last = {Long.MIN_VALUE};
		return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
			long here = net.minecraft.world.level.ChunkPos.asLong(pos);
			if (here != chunk[0] && world instanceof ServerLevel server) {
				if (!ru.slaviki.horror.park.Atlas.live(server, pos)) {
					return count[0];
				}
				chunk[0] = here;
			}
			long packed = pos.asLong();
			if (packed == last[0]) {
				return null;
			}
			last[0] = packed;
			BlockState state = world.getBlockState(pos);
			if (state.isAir()) {
				return null;
			}
			if (isFoliage(state)) {
				return ++count[0] >= 8 ? count[0] : null;
			}
			return null;
		}, world -> count[0]);
	}

	/** У дверей с окошком прозрачен только верх */
	public static boolean seeThrough(BlockState state) {
		return state.is(SEE_THROUGH) && !(state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER);
	}

	/** Игрок смотрит в сторону точки не дальше angle градусов от прицела, и между ними ничего нет */
	public static boolean looks(Player player, Vec3 point, double angle) {
		if (player.isSpectator() || !player.isAlive() || player.isSleeping()) {
			return false;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 to = point.subtract(eye);
		double distance = to.length();
		if (distance > 128) {
			return false;
		}
		return (distance < .5 || player.getViewVector(1).dot(to) / distance > Math.cos(Math.toRadians(angle))) && clear(player.level(), eye, point);
	}

	/** Человек и правда разглядел это лицо: смотрит туда, ничего не мешает, и света хватает. light - 0..1 в этой точке. */
	public static boolean notices(Player player, Vec3 face, float light) {
		double far = 6 + 46 * light;
		return player.getEyePosition().distanceToSqr(face) < far * far && looks(player, face, 38);
	}

	/** Видит ли кто-нибудь фигуру ростом 4 блока, стоящую здесь. Темнота не в счёт: лучше перестраховаться. */
	public static boolean anyoneSees(Level level, Vec3 feet) {
		for (Player player : level.players()) {
			for (double y : new double[]{.4, 1.8, 3.3}) {
				if (looks(player, feet.add(0, y, 0), 65)) {
					return true;
				}
			}
		}
		return level instanceof ServerLevel server && ru.slaviki.horror.gear.Watch.films(server, feet);      // включённая камера - тоже глаз
	}

	/** Видна ли из точки хоть часть фигуры, стоящей здесь: голова, плечи, бёдра, колени, и слева, и справа. Куда смотрит человек, не важно. */
	public static boolean figure(BlockGetter level, Vec3 eye, Vec3 feet) {
		Vec3 to = feet.subtract(eye).multiply(1, 0, 1);
		Vec3 side = to.lengthSqr() < .01 ? new Vec3(1, 0, 0) : new Vec3(-to.z, 0, to.x).normalize().scale(.4);
		for (double y : new double[]{3.3, 2.7, 1.6, .5}) {
			for (int i = -1; i <= 1; i += 2) {
				if (clear(level, eye, feet.add(side.x * i, y, side.z * i), 1)) {
					return true;
				}
			}
		}
		return false;
	}

	public static double nearest(Level level, Vec3 pos) {
		double best = Double.MAX_VALUE;
		for (Player player : level.players()) {
			if (!player.isSpectator()) {
				best = Math.min(best, player.position().distanceTo(pos));
			}
		}
		return best;
	}

	/** Место, где он может стоять хотя бы сложившись */
	public static boolean standable(Level level, BlockPos feet) {
		BlockState ground = level.getBlockState(feet.below());
		return (ground.isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP) || ground.getBlock() instanceof Thin thin && thin.floor(ground))
				&& free(level, feet) && free(level, feet.above());
	}

	/** Клетка ступней. Пол вагона чуть ниже целого блока, и простое округление дало бы клетку самого пола */
	public static BlockPos feet(BlockGetter level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof Thin thin && thin.floor(state) ? pos.above() : pos;
	}

	private static boolean free(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.getFluidState().isEmpty() && (state.getBlock() instanceof LeavesBlock || state.getCollisionShape(level, pos).isEmpty()
				|| state.getBlock() instanceof Thin thin && thin.hollow(state));
	}
}
