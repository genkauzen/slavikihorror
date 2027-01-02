package ru.slaviki.horror.rail;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.story.build.Plan;

/** Публичный API железной дороги: постановка/снятие вагонов, запись в Plan и двери для Intruder. */
public final class Rail {
	private static final int DEFAULT_DOOR_RADIUS = 24;

	/** Одна логическая дверь вагона (тамбурная, купейная, багажная или люк цистерны). */
	public static final class Door {
		private final CarAnchorEntity anchor;
		private final CarKind.DoorSpec spec;
		private final BlockPos pos;

		Door(CarAnchorEntity anchor, CarKind.DoorSpec spec, BlockPos pos) {
			this.anchor = anchor;
			this.spec = spec;
			this.pos = pos;
		}

		public BlockPos pos() {
			return pos;
		}

		public boolean open() {
			return anchor.doorOpen(spec.index());
		}

		public boolean sliding() {
			return spec.sliding();
		}

		public String name() {
			return spec.part();
		}

		/** Стоит ли эта дверь на пути по составу: торцевая или дверь купе. Тамбурные наружу, грузовые и люк - нет */
		public boolean inner() {
			return spec.side() == CarKind.Side.FORWARD && !spec.hatch() || spec.side() == CarKind.Side.BACK
					|| spec.sliding() && anchor.kind() == CarKind.COMPARTMENT;
		}

		/** Вдоль чего стоит вагон */
		public Direction.Axis axis() {
			return anchor.facing().getAxis();
		}

		/** Место в вагоне у этой двери */
		public Vec3 beside() {
			return anchor.aisle(pos);
		}

		public void open(boolean state) {
			anchor.setDoorOpen(spec.index(), state);
		}
	}

	private Rail() {
	}

	/** Список всех дверей вагонов рядом с pos (радиус 24 блока), отсортированный по расстоянию. */
	public static List<Door> doors(Level level, BlockPos pos) {
		return doors(level, pos, DEFAULT_DOOR_RADIUS);
	}

	public static List<Door> doors(Level level, BlockPos pos, int radius) {
		List<Door> out = new ArrayList<>();
		double maxSq = (double) radius * radius;
		for (CarAnchorEntity anchor : CarAnchorEntity.allIn(level)) {
			if (anchor.isRemoved()) {
				continue;
			}
			BlockPos base = anchor.railPos();
			Direction facing = anchor.facing();
			for (CarKind.DoorSpec spec : anchor.kind().doors()) {
				BlockPos doorPos = CarKind.world(base, facing, spec.primaryAlong(), spec.primaryUp(), spec.primaryAcross());
				if (doorPos.distSqr(pos) <= maxSq) {
					out.add(new Door(anchor, spec, doorPos));
				}
			}
		}
		out.sort(Comparator.comparingDouble(d -> d.pos().distSqr(pos)));
		return out;
	}

	/** Найти якорь вагона, которому принадлежит блок pos (или null). */
	public static CarAnchorEntity findAnchor(Level level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof CarAnchorEntity direct) {
			return direct;
		}
		for (CarAnchorEntity anchor : CarAnchorEntity.allIn(level)) {
			if (!anchor.isRemoved() && anchor.containsBlock(pos)) {
				return anchor;
			}
		}
		// запасной обход для только что загруженного куска мира
		for (int dy = 0; dy <= 3; dy++) {
			int y = pos.getY() + dy;
			for (int dx = -8; dx <= 8; dx++) {
				for (int dz = -8; dz <= 8; dz++) {
					BlockPos probe = new BlockPos(pos.getX() + dx, y, pos.getZ() + dz);
					if (level.isLoaded(probe) && level.getBlockEntity(probe) instanceof CarAnchorEntity anchor && anchor.containsBlock(pos)) {
						return anchor;
					}
				}
			}
		}
		return null;
	}

	/** Поставить вагон на рельсы целиком: railPos — центральная клетка рельса (y = 0 вагона). */
	public static boolean place(ServerLevel level, BlockPos railPos, CarKind kind, Direction facing) {
		if (facing.getAxis().isVertical()) {
			return false;
		}
		BlockPos anchorPos = railPos.above(4);
		BlockState anchorState = RailInit.CAR_ANCHOR.defaultBlockState()
				.setValue(CarAnchorBlock.FACING, facing)
				.setValue(CarAnchorBlock.KIND, kind);
		level.setBlock(anchorPos, anchorState, Block.UPDATE_ALL);
		for (CarKind.Cell cell : kind.cells()) {
			BlockPos pos = CarKind.world(railPos, facing, cell.along(), cell.up(), cell.across());
			BlockState hull = RailInit.HULL.defaultBlockState()
					.setValue(HullBlock.FACING, cell.side().resolve(facing))
					.setValue(HullBlock.SHAPE, cell.shape());
			level.setBlock(pos, hull, Block.UPDATE_ALL);
		}
		if (level.getBlockEntity(anchorPos) instanceof CarAnchorEntity anchor) {
			anchor.markHullReady();
			anchor.setChanged();
		}
		return true;
	}

	/** Снять вагон целиком по любой его клетке (якорь или hull). */
	public static boolean remove(ServerLevel level, BlockPos anyPos) {
		CarAnchorEntity anchor = findAnchor(level, anyPos);
		if (anchor == null) {
			return false;
		}
		removeAnchor(level, anchor);
		return true;
	}

	static void removeAnchor(ServerLevel level, CarAnchorEntity anchor) {
		if (anchor.removing) {
			return;
		}
		clearHull(level, anchor);
		BlockPos anchorPos = anchor.getBlockPos();
		if (level.getBlockState(anchorPos).is(RailInit.CAR_ANCHOR)) {
			level.setBlock(anchorPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	static void clearHull(ServerLevel level, CarAnchorEntity anchor) {
		if (anchor.removing) {
			return;
		}
		anchor.removing = true;
		anchor.clearHeadlightBlocks();
		AABB box = anchor.renderBounds();
		for (RailSeat seat : level.getEntitiesOfClass(RailSeat.class, box)) {
			seat.ejectPassengers();
			seat.discard();
		}
		BlockPos base = anchor.railPos();
		Direction facing = anchor.facing();
		for (CarKind.Cell cell : anchor.kind().cells()) {
			BlockPos pos = CarKind.world(base, facing, cell.along(), cell.up(), cell.across());
			if (level.isLoaded(pos) && level.getBlockState(pos).is(RailInit.HULL)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	/** Записать вагон в чертёж Plan (для SiteKit.train). Координаты (x, y, z) — центральный рельс под вагоном. */
	public static void plan(Plan plan, int x, int y, int z, CarKind kind, Direction facing) {
		BlockPos rail = new BlockPos(x, y, z);
		BlockState anchorState = RailInit.CAR_ANCHOR.defaultBlockState()
				.setValue(CarAnchorBlock.FACING, facing)
				.setValue(CarAnchorBlock.KIND, kind);
		plan.set(x, y + 4, z, anchorState);
		for (CarKind.Cell cell : kind.cells()) {
			BlockPos pos = CarKind.world(rail, facing, cell.along(), cell.up(), cell.across());
			BlockState hull = RailInit.HULL.defaultBlockState()
					.setValue(HullBlock.FACING, cell.side().resolve(facing))
					.setValue(HullBlock.SHAPE, cell.shape());
			plan.set(pos.getX(), pos.getY(), pos.getZ(), hull);
		}
	}
}
