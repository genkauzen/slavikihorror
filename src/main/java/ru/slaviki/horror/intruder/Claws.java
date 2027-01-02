package ru.slaviki.horror.intruder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.home.ClawBlock;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.Tea;
import ru.slaviki.horror.story.StoryInit;

/** Что остаётся от него на вещах: борозды на стволах, дверях и стенах, чужая вещь на пороге. Дом от этого не портится, см. ClawBlock. */
final class Claws {
	/** На дереве держатся неделю, на доме день-полтора: жить среди царапин никто не должен */
	private static final int TREE = 7 * ClawBlock.DAY, HOUSE = ClawBlock.DAY * 5 / 4;
	/** Столько отметин на одном доме сразу */
	private static final int LIMIT = 2;
	/** Столько в лесу на пятачке */
	private static final int THICK = 3;

	private Claws() {
	}

	/** Уходит от дерева, двери или стены, у которой стоял: изредка остаются борозды. Только если их появления никто не увидит */
	static boolean parting(ServerLevel level, Vec3 from) {
		BlockPos feet = BlockPos.containing(from);
		for (int far = 1; far <= 2; far++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				// стена в far шагах, отметина - в воздухе перед ней
				if (carve(level, feet.relative(side, far - 1), side.getOpposite())) {
					return true;
				}
			}
		}
		return false;
	}

	/** Ствол недалеко от точки, борозды на той стороне, что к ней повёрнута */
	static boolean tree(ServerLevel level, Vec3 around, double min, double max) {
		for (int i = 0; i < 60; i++) {
			double angle = level.random.nextDouble() * Math.PI * 2, far = min + level.random.nextDouble() * (max - min);
			BlockPos column = BlockPos.containing(around.x + Math.cos(angle) * far, around.y, around.z + Math.sin(angle) * far);
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos.MutableBlockPos trunk = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).mutable().move(0, -1, 0);
			for (int down = 0; down < 40 && level.getBlockState(trunk).is(BlockTags.LOGS); down++) {
				trunk.move(0, -1, 0);
			}
			BlockPos base = trunk.above();
			if (Math.abs(base.getY() - around.y) > 8 || !level.getBlockState(base).is(BlockTags.LOGS)) {
				continue;
			}
			Vec3 to = around.subtract(Vec3.atBottomCenterOf(base));
			Direction face = Direction.getNearest(to.x, 0, to.z);
			if (face.getAxis().isHorizontal() && carve(level, base.relative(face), face)) {
				return true;
			}
		}
		return false;
	}

	/** Дверь или стена сбоку от окна, снаружи */
	static boolean house(ServerLevel level, House house) {
		List<House.Opening> all = new ArrayList<>(house.openings);
		Collections.shuffle(all, new java.util.Random(level.random.nextLong()));
		for (House.Opening one : all) {
			BlockPos front = one.pos().relative(one.out());
			Direction along = one.out().getClockWise();
			for (BlockPos at : one.kind() == House.Kind.DOOR ? List.of(front, front.relative(along), front.relative(along, -1))
					: List.of(front.relative(along), front.relative(along, -1), front.relative(along, 2), front.relative(along, -2))) {
				if (carve(level, new BlockPos(at.getX(), one.floor(), at.getZ()), one.out())) {
					return true;
				}
			}
		}
		return false;
	}

	/** floor - нижний блок у стены. На стволе и стене - выше человеческого роста, на двери - по ней самой */
	private static boolean carve(ServerLevel level, BlockPos floor, Direction facing) {
		BlockPos wall = floor.relative(facing.getOpposite());
		boolean tree = level.getBlockState(wall.above()).is(BlockTags.LOGS), door = level.getBlockState(wall).is(BlockTags.DOORS);
		BlockPos lower = door ? floor : floor.above();
		if (Sight.nearest(level, Vec3.atCenterOf(lower)) < 4 || level.players().stream().anyMatch(p -> !p.isSpectator() && p.distanceToSqr(Vec3.atCenterOf(lower)) < 48 * 48
				&& (Sight.looks(p, Vec3.atCenterOf(lower), 60) || Sight.looks(p, Vec3.atCenterOf(lower.above()), 60)))) {
			return false;
		}
		// брёвна сруба - тоже дом: дерево узнаётся по земле под ним
		boolean wild = tree && (level.getBlockState(wall.below()).is(BlockTags.DIRT) || level.getBlockState(wall.below(2)).is(BlockTags.DIRT));
		return near(level, lower, wild ? 9 : 12) < (wild ? THICK : LIMIT) && ClawBlock.carve(level, lower, facing, level.random.nextInt(ClawBlock.CUTS), wild ? TREE : HOUSE);
	}

	static int near(ServerLevel level, BlockPos at, int radius) {
		int count = 0;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-radius, -4, -radius), at.offset(radius, 4, radius))) {
			if (ru.slaviki.horror.park.Atlas.live(level, pos) && level.getBlockState(pos).is(HomeInit.CLAWS)) {
				count++;
			}
		}
		return count / 2;
	}

	/** Чужая вещь ровно посреди порога: ёлочная игрушка, кружка, кость. Не взяли - через пять минут её нет */
	static boolean gift(ServerLevel level, House house) {
		for (House.Opening one : house.openings) {
			Vec3 at = one.stand(.9);
			BlockPos pos = BlockPos.containing(at);
			if (one.kind() != House.Kind.DOOR || !Sight.standable(level, pos) || Sight.nearest(level, at) < 3 || level.players().stream().anyMatch(p -> !p.isSpectator() && Sight.looks(p, at.add(0, .3, 0), 60))
					|| !level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3)).isEmpty()) {
				continue;
			}
			ItemStack thing = new ItemStack(switch (level.random.nextInt(3)) {
				case 0 -> StoryInit.TOY;
				case 1 -> Tea.MUG;
				default -> Items.BONE;
			});
			level.addFreshEntity(new ItemEntity(level, at.x, at.y + .05, at.z, thing, 0, 0, 0));
			return true;
		}
		return false;
	}
}
