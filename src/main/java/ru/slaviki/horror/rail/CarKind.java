package ru.slaviki.horror.rail;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;

/** Пять видов вагонов: размеры, раскладка клеток корпуса, дверей, полок и пульта тепловоза. */
public enum CarKind implements StringRepresentable {
	LOCO("loco", 12, true),
	COACH("coach", 16, false),
	COMPARTMENT("compartment", 16, false),
	LUGGAGE("luggage", 14, false),
	TANK("tank", 12, false);

	/** Ориентация грани блока корпуса относительно направления вагона */
	public enum Side {
		FORWARD, BACK, LEFT, RIGHT;

		public Direction resolve(Direction carFacing) {
			return switch (this) {
				case FORWARD -> carFacing;
				case BACK -> carFacing.getOpposite();
				case LEFT -> carFacing.getCounterClockWise();
				case RIGHT -> carFacing.getClockWise();
			};
		}
	}

	/** Роль интерактивной клетки */
	public enum Role {
		NONE, DOOR, SEAT, LOW_BUNK, HIGH_BUNK, SIDE_BUNK, CAB_LIGHT, CAB_LEVER, CAB_HORN
	}

	/** Одна клетка вагона в локальных координатах (along вдоль состава, up 1..4 над рельсом, across -1..+1) */
	public record Cell(int along, int up, int across, HullShape shape, Side side, int door, Role role) {}

	/** Логическая дверь вагона (управляет одним или несколькими блоками корпуса и частью geo-модели) */
	public record DoorSpec(int index, String part, boolean sliding, boolean hatch, float slideX, float slideZ,
			float swingDeg, int primaryAlong, int primaryUp, int primaryAcross, Side side) {}

	public final String id;
	public final int length;
	public final int half;
	public final boolean locomotive;
	private List<Cell> cells;
	private List<DoorSpec> doors;
	private Map<Long, Cell> byLocal;

	CarKind(String id, int length, boolean locomotive) {
		this.id = id;
		this.length = length;
		this.half = length / 2;
		this.locomotive = locomotive;
	}

	@Override
	public String getSerializedName() {
		return id;
	}

	public static CarKind find(String name) {
		for (CarKind kind : values()) {
			if (kind.id.equals(name)) {
				return kind;
			}
		}
		return null;
	}

	public List<Cell> cells() {
		ensureBuilt();
		return cells;
	}

	public List<DoorSpec> doors() {
		ensureBuilt();
		return doors;
	}

	public Cell cellAt(int along, int up, int across) {
		ensureBuilt();
		return byLocal.get(key(along, up, across));
	}

	private static long key(int along, int up, int across) {
		return ((long) (along + 64) << 16) | ((long) (up + 8) << 8) | (across + 8);
	}

	/** Перевести локальные координаты (along, up, across) в мировые, где railPos — центральный рельс (up = 0) */
	public static BlockPos world(BlockPos railPos, Direction facing, int along, int up, int across) {
		Direction left = facing.getCounterClockWise();
		return railPos.relative(facing, along).relative(left, across).above(up);
	}

	/** Обратное преобразование из мировой клетки в локальные (along, up, across) */
	public static int[] local(BlockPos railPos, Direction facing, BlockPos pos) {
		int dx = pos.getX() - railPos.getX();
		int dy = pos.getY() - railPos.getY();
		int dz = pos.getZ() - railPos.getZ();
		Direction left = facing.getCounterClockWise();
		int along = dx * facing.getStepX() + dz * facing.getStepZ();
		int across = dx * left.getStepX() + dz * left.getStepZ();
		return new int[]{along, dy, across};
	}

	private synchronized void ensureBuilt() {
		if (cells != null) {
			return;
		}
		List<Cell> outCells = new ArrayList<>();
		List<DoorSpec> outDoors = new ArrayList<>();
		Map<Long, Cell> map = new LinkedHashMap<>();
		Builder b = new Builder(outCells, outDoors, map);
		switch (this) {
			case LOCO -> buildLoco(b);
			case COACH -> buildCoach(b);
			case COMPARTMENT -> buildCompartment(b);
			case LUGGAGE -> buildLuggage(b);
			case TANK -> buildTank(b);
		}
		cells = List.copyOf(outCells);
		doors = List.copyOf(outDoors);
		byLocal = Map.copyOf(map);
	}

	private static final class Builder {
		final List<Cell> cells;
		final List<DoorSpec> doors;
		final Map<Long, Cell> map;

		Builder(List<Cell> cells, List<DoorSpec> doors, Map<Long, Cell> map) {
			this.cells = cells;
			this.doors = doors;
			this.map = map;
		}

		void put(int along, int up, int across, HullShape shape, Side side, int door, Role role) {
			Cell c = new Cell(along, up, across, shape, side, door, role);
			long k = key(along, up, across);
			if (map.containsKey(k)) {
				cells.removeIf(old -> key(old.along, old.up, old.across) == k);
			}
			cells.add(c);
			map.put(k, c);
		}

		void put(int along, int up, int across, HullShape shape, Side side) {
			put(along, up, across, shape, side, -1, Role.NONE);
		}

		void floorAndRoof(int minAlong, int maxAlong, boolean roof) {
			for (int a = minAlong; a <= maxAlong; a++) {
				for (int c = -1; c <= 1; c++) {
					put(a, 1, c, HullShape.FLOOR, Side.FORWARD);
					if (roof && !(a == 0 && c == 0)) {
						put(a, 4, c, HullShape.CEILING, Side.FORWARD);
					}
				}
			}
		}

		int swingDoor(String part, float swingDeg, int along, int across, Side side) {
			int idx = doors.size();
			doors.add(new DoorSpec(idx, part, false, false, 0, 0, swingDeg, along, 2, across, side));
			put(along, 2, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
			put(along, 3, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
			return idx;
		}

		int slideDoor(String part, float slideZ, int along, int across, Side side) {
			int idx = doors.size();
			doors.add(new DoorSpec(idx, part, true, false, 0, slideZ, 0, along, 2, across, side));
			put(along, 2, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
			put(along, 3, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
			return idx;
		}

		int wideSlideDoor(String part, float slideZ, int along0, int along1, int across, Side side) {
			int idx = doors.size();
			doors.add(new DoorSpec(idx, part, true, false, 0, slideZ, 0, along0, 2, across, side));
			for (int a = along0; a <= along1; a++) {
				put(a, 2, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
				put(a, 3, across, HullShape.DOOR_CLOSED, side, idx, Role.DOOR);
			}
			return idx;
		}
	}

	private static void passengerVestibules(Builder b, int half) {
		int minA = -half, maxA = half - 1;
		b.floorAndRoof(minA, maxA, true);
		// передний тамбур (maxA и maxA - 1)
		for (int y = 2; y <= 3; y++) {
			b.put(maxA, y, 1, HullShape.CORNER_R, Side.LEFT);
			b.put(maxA, y, -1, HullShape.CORNER_L, Side.RIGHT);
			b.put(minA, y, 1, HullShape.CORNER_L, Side.LEFT);
			b.put(minA, y, -1, HullShape.CORNER_R, Side.RIGHT);
		}
		// 4 тамбурные распашные двери (открываются внутрь тамбура) + 2 торцевые
		b.swingDoor("door_fl", -88f, maxA - 1, 1, Side.LEFT);
		b.swingDoor("door_fr", 88f, maxA - 1, -1, Side.RIGHT);
		b.swingDoor("door_bl", -88f, minA + 1, 1, Side.LEFT);
		b.swingDoor("door_br", 88f, minA + 1, -1, Side.RIGHT);
		b.swingDoor("door_ef", 88f, maxA, 0, Side.FORWARD);
		b.swingDoor("door_eb", -88f, minA, 0, Side.BACK);
	}

	private static void buildLoco(Builder b) {
		// 12 блоков: along = -6..+5; кабина -6..-2, капот -1..+5
		b.floorAndRoof(-6, 5, false);
		// крыша кабины и капота (anchor стоит на (0, 4, 0))
		for (int a = -6; a <= -2; a++) {
			for (int c = -1; c <= 1; c++) {
				b.put(a, 4, c, HullShape.CEILING, Side.FORWARD);
			}
		}
		for (int a = -1; a <= 5; a++) {
			if (a != 0) {
				b.put(a, 4, 0, HullShape.CEILING, Side.FORWARD);
			}
			// моторный капот по центру непроходим
			b.put(a, 2, 0, HullShape.SOLID, Side.FORWARD);
			b.put(a, 3, 0, HullShape.SOLID, Side.FORWARD);
			// поручни вдоль боковых площадок капота
			if (a < 5) {
				b.put(a, 2, 1, HullShape.WALL, Side.LEFT);
				b.put(a, 2, -1, HullShape.WALL, Side.RIGHT);
			} else {
				b.put(a, 2, 1, HullShape.CORNER_R, Side.LEFT);
				b.put(a, 2, -1, HullShape.CORNER_L, Side.RIGHT);
			}
		}
		// задняя стенка кабины (along = -6)
		for (int y = 2; y <= 3; y++) {
			b.put(-6, y, 1, HullShape.CORNER_L, Side.LEFT);
			b.put(-6, y, 0, HullShape.WALL, Side.BACK);
			b.put(-6, y, -1, HullShape.CORNER_R, Side.RIGHT);
		}
		// двери кабины (along = -5)
		b.swingDoor("door_cab_l", -88f, -5, 1, Side.LEFT);
		b.swingDoor("door_cab_r", 88f, -5, -1, Side.RIGHT);
		// средняя часть кабины (along = -4)
		for (int y = 2; y <= 3; y++) {
			b.put(-4, y, 1, HullShape.WALL, Side.LEFT);
			b.put(-4, y, -1, HullShape.WALL, Side.RIGHT);
		}
		// кресла машиниста и помощника (along = -3)
		b.put(-3, 2, 1, HullShape.SEAT, Side.LEFT, -1, Role.SEAT);
		b.put(-3, 3, 1, HullShape.WALL, Side.LEFT);
		b.put(-3, 2, -1, HullShape.SEAT, Side.RIGHT, -1, Role.SEAT);
		b.put(-3, 3, -1, HullShape.WALL, Side.RIGHT);
		// пульт управления (along = -2): слева фара, по центру рычаги, справа гудок
		b.put(-2, 2, 1, HullShape.CONSOLE, Side.LEFT, -1, Role.CAB_LIGHT);
		b.put(-2, 2, 0, HullShape.CONSOLE, Side.FORWARD, -1, Role.CAB_LEVER);
		b.put(-2, 2, -1, HullShape.CONSOLE, Side.RIGHT, -1, Role.CAB_HORN);
		b.put(-2, 3, 1, HullShape.CORNER_R, Side.LEFT);
		b.put(-2, 3, 0, HullShape.WALL, Side.FORWARD);
		b.put(-2, 3, -1, HullShape.CORNER_L, Side.RIGHT);
	}

	private static void buildCoach(Builder b) {
		// 16 блоков: along = -8..+7
		passengerVestibules(b, 8);
		// перегородка тамбура и титан (along = +5)
		b.put(5, 2, -1, HullShape.SOLID, Side.RIGHT);
		b.put(5, 3, -1, HullShape.SOLID, Side.RIGHT);
		b.put(5, 2, 1, HullShape.WALL, Side.LEFT);
		b.put(5, 3, 1, HullShape.WALL, Side.LEFT);
		// салон плацкарта (along = -6..+4): проход по центру (across = 0) полностью свободен
		for (int a = -6; a <= 4; a++) {
			if (a == -6) {
				b.put(a, 2, -1, HullShape.WALL, Side.RIGHT);
				b.put(a, 3, -1, HullShape.WALL, Side.RIGHT);
				b.put(a, 2, 1, HullShape.WALL, Side.LEFT);
				b.put(a, 3, 1, HullShape.WALL, Side.LEFT);
			} else if (a == 3 || a == 0 || a == -3) {
				b.put(a, 2, -1, HullShape.TABLE, Side.RIGHT);
				b.put(a, 3, -1, HullShape.WALL, Side.RIGHT);
				b.put(a, 2, 1, HullShape.TABLE, Side.LEFT);
				b.put(a, 3, 1, HullShape.WALL, Side.LEFT);
			} else {
				b.put(a, 2, -1, HullShape.LOW_BUNK, Side.RIGHT, -1, Role.LOW_BUNK);
				b.put(a, 3, -1, HullShape.HIGH_BUNK, Side.RIGHT, -1, Role.HIGH_BUNK);
				b.put(a, 2, 1, HullShape.SIDE_BUNK, Side.LEFT, -1, Role.SIDE_BUNK);
				b.put(a, 3, 1, HullShape.HIGH_BUNK, Side.LEFT, -1, Role.HIGH_BUNK);
			}
		}
	}

	private static void buildCompartment(Builder b) {
		// 16 блоков: along = -8..+7; коридор по +1, 4 купе по -1 и 0
		passengerVestibules(b, 8);
		for (int a = -6; a <= 5; a++) {
			b.put(a, 2, 1, HullShape.WALL, Side.LEFT);
			b.put(a, 3, 1, HullShape.WALL, Side.LEFT);
		}
		int[] starts = {3, 0, -3, -6};
		for (int idx = 0; idx < starts.length; idx++) {
			int s = starts[idx];
			int mid = s + 1;
			int end = s + 2;
			// полки у обеих стенок купе (along = s и end)
			for (int a : new int[]{s, end}) {
				b.put(a, 2, -1, HullShape.LOW_BUNK, Side.RIGHT, -1, Role.LOW_BUNK);
				b.put(a, 3, -1, HullShape.HIGH_BUNK, Side.RIGHT, -1, Role.HIGH_BUNK);
				// стенка коридора + поперечная перегородка между соседними купе
				HullShape partShape = a == s ? HullShape.CORNER_L : HullShape.CORNER_R;
				b.put(a, 2, 0, partShape, Side.LEFT);
				b.put(a, 3, 0, partShape, Side.LEFT);
			}
			// центр купе: столик у окна и сдвижная дверь купе в коридор
			b.put(mid, 2, -1, HullShape.TABLE, Side.RIGHT);
			b.put(mid, 3, -1, HullShape.WALL, Side.RIGHT);
			b.slideDoor("door_c" + idx, 14.0f, mid, 0, Side.LEFT);
		}
	}

	private static void buildLuggage(Builder b) {
		// 14 блоков: along = -7..+6
		b.floorAndRoof(-7, 6, true);
		for (int y = 2; y <= 3; y++) {
			b.put(6, y, 1, HullShape.CORNER_R, Side.LEFT);
			b.put(6, y, -1, HullShape.CORNER_L, Side.RIGHT);
			b.put(-7, y, 1, HullShape.CORNER_L, Side.LEFT);
			b.put(-7, y, -1, HullShape.CORNER_R, Side.RIGHT);
		}
		// широкие сдвижные грузовые двери по обеим сторонам (along = -1..0) и две торцевые
		b.wideSlideDoor("door_sl", 28.0f, -1, 0, 1, Side.LEFT);
		b.wideSlideDoor("door_sr", 28.0f, -1, 0, -1, Side.RIGHT);
		b.swingDoor("door_ef", 88f, 6, 0, Side.FORWARD);
		b.swingDoor("door_eb", -88f, -7, 0, Side.BACK);
		// погрузочный отсек рядом с дверьми
		for (int a : new int[]{-2, 1}) {
			b.put(a, 2, 1, HullShape.WALL, Side.LEFT);
			b.put(a, 3, 1, HullShape.WALL, Side.LEFT);
			b.put(a, 2, -1, HullShape.WALL, Side.RIGHT);
			b.put(a, 3, -1, HullShape.WALL, Side.RIGHT);
		}
		// стеллажи вдоль бортов в передней и задней частях
		for (int a = -6; a <= -3; a++) {
			b.put(a, 2, 1, HullShape.SOLID, Side.LEFT);
			b.put(a, 3, 1, HullShape.SOLID, Side.LEFT);
			b.put(a, 2, -1, HullShape.SOLID, Side.RIGHT);
			b.put(a, 3, -1, HullShape.SOLID, Side.RIGHT);
		}
		for (int a = 2; a <= 5; a++) {
			b.put(a, 2, 1, HullShape.SOLID, Side.LEFT);
			b.put(a, 3, 1, HullShape.SOLID, Side.LEFT);
			b.put(a, 2, -1, HullShape.SOLID, Side.RIGHT);
			b.put(a, 3, -1, HullShape.SOLID, Side.RIGHT);
		}
	}

	private static void buildTank(Builder b) {
		// 12 блоков: along = -6..+5
		b.floorAndRoof(-6, 5, false);
		// торцевые площадки с ограждениями
		for (int c = -1; c <= 1; c++) {
			b.put(-6, 2, c, HullShape.WALL, Side.BACK);
			b.put(5, 2, c, HullShape.WALL, Side.FORWARD);
		}
		// котёл цистерны (along = -5..+4, up = 2..3) и верхний сугроб (up = 4, кроме (0, 4, 0) якоря-люка)
		for (int a = -5; a <= 4; a++) {
			for (int c = -1; c <= 1; c++) {
				if (a == 0 && c == 1) {
					// лестница по левому борту на along = 0
					b.put(0, 1, 1, HullShape.LADDER, Side.LEFT);
					b.put(0, 2, 1, HullShape.LADDER, Side.LEFT);
					b.put(0, 3, 1, HullShape.LADDER, Side.LEFT);
					b.put(0, 4, 1, HullShape.LADDER, Side.LEFT);
					continue;
				}
				b.put(a, 2, c, HullShape.SOLID, Side.FORWARD);
				b.put(a, 3, c, HullShape.SOLID, Side.FORWARD);
				if (c == 0 && a != 0) {
					b.put(a, 4, 0, HullShape.CEILING, Side.FORWARD);
				}
			}
		}
		// люк на горловине сверху: сам блок car_anchor на (0, 4, 0) открывает крышку люка
		b.doors.add(new DoorSpec(0, "door_hatch", false, true, 0, 0, -95f, 0, 4, 0, Side.FORWARD));
	}
}
