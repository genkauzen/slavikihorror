package ru.slaviki.horror.rail;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Формы невидимых блоков корпуса вагона: столкновения и контуры взаимодействия по сторонам. */
public enum HullShape implements StringRepresentable {
	FLOOR("floor"),
	CEILING("ceiling"),
	WALL("wall"),
	CORNER_L("corner_l"),
	CORNER_R("corner_r"),
	LOW_BUNK("low_bunk"),
	HIGH_BUNK("high_bunk"),
	SIDE_BUNK("side_bunk"),
	SEAT("seat"),
	TABLE("table"),
	CONSOLE("console"),
	SOLID("solid"),
	LADDER("ladder"),
	DOOR_CLOSED("door_closed"),
	DOOR_OPEN("door_open");

	private final String id;
	private final Map<Direction, VoxelShape> collision = new EnumMap<>(Direction.class);
	private final Map<Direction, VoxelShape> outline = new EnumMap<>(Direction.class);

	HullShape(String id) {
		this.id = id;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			collision.put(dir, buildCollision(dir));
			outline.put(dir, buildOutline(dir));
		}
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public VoxelShape collision(Direction facing) {
		return collision.getOrDefault(facing, Shapes.block());
	}

	/** Клетка, в середине которой можно стоять: мешают только тонкие стенки по краям */
	public boolean hollow() {
		return switch (this) {
			case WALL, CORNER_L, CORNER_R, DOOR_CLOSED, DOOR_OPEN -> true;
			default -> false;
		};
	}

	/** Есть ли у клетки стенка на стороне side */
	public boolean wall(Direction facing, Direction side) {
		return switch (this) {
			case WALL, DOOR_CLOSED -> side == facing;
			case CORNER_L -> side == facing || side == facing.getCounterClockWise();
			case CORNER_R -> side == facing || side == facing.getClockWise();
			default -> false;
		};
	}

	public VoxelShape outline(Direction facing) {
		return outline.getOrDefault(facing, Shapes.block());
	}

	/** Пластина толщиной t (в 1/16) у грани dir */
	private static VoxelShape edge(Direction dir, double y0, double y1, double t) {
		return switch (dir) {
			case NORTH -> Block.box(0, y0, 0, 16, y1, t);
			case SOUTH -> Block.box(0, y0, 16 - t, 16, y1, 16);
			case WEST -> Block.box(0, y0, 0, t, y1, 16);
			default -> Block.box(16 - t, y0, 0, 16, y1, 16);
		};
	}

	/** Прямоугольник от наружной стены dir внутрь на depth (в 1/16) */
	private static VoxelShape inset(Direction dir, double y0, double y1, double depth) {
		return edge(dir, y0, y1, depth);
	}

	private VoxelShape buildCollision(Direction f) {
		return switch (this) {
			// верх пола на 14/16 блока y = 1 (1.875 над рельсами): проходит проверку Train (up > 1.5) и не даёт Furnish ставить мебель
			case FLOOR -> Block.box(0, 0, 0, 16, 14, 16);
			// потолок y = 4 от 2/16 до 10/16: внутри 2.25 блока чистого роста
			case CEILING -> Block.box(0, 2, 0, 16, 10, 16);
			case WALL -> edge(f, 0, 16, 3);
			case CORNER_L -> Shapes.or(edge(f, 0, 16, 3), edge(f.getCounterClockWise(), 0, 16, 3));
			case CORNER_R -> Shapes.or(edge(f, 0, 16, 3), edge(f.getClockWise(), 0, 16, 3));
			case LOW_BUNK -> Shapes.or(edge(f, 0, 16, 3), Block.box(0, 0, 0, 16, 6, 16));
			case HIGH_BUNK -> Shapes.or(edge(f, 0, 16, 3), Block.box(0, 5, 0, 16, 8, 16));
			case SIDE_BUNK -> Shapes.or(edge(f, 0, 16, 3), inset(f, 0, 6, 10));
			case SEAT -> Shapes.or(edge(f, 0, 16, 3), inset(f, 0, 8, 12));
			case TABLE -> Shapes.or(edge(f, 0, 16, 3), inset(f, 0, 11, 10));
			case CONSOLE -> Shapes.or(edge(f, 0, 16, 3), Block.box(0, 0, 0, 16, 13, 16));
			case SOLID -> Shapes.block();
			// оставляем 4/16 снаружи у грани f, чтобы игрок входил в клетку и цеплялся за лестницу
			case LADDER -> edge(f.getOpposite(), 0, 16, 12);
			case DOOR_CLOSED -> edge(f, 0, 16, 3);
			case DOOR_OPEN -> Shapes.empty();
		};
	}

	private VoxelShape buildOutline(Direction f) {
		if (this == DOOR_OPEN) {
			// тонкая рамка с краю проёма, чтобы открытую дверь можно было закрыть ПКМ
			return Shapes.or(
					edge(f, 0, 16, 2),
					edge(f, 14, 16, 3));
		}
		if (this == LADDER) {
			return Shapes.block();
		}
		return buildCollision(f);
	}
}
