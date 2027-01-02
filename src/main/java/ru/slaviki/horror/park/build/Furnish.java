package ru.slaviki.horror.park.build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import ru.slaviki.horror.frost.FrostInit;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static net.minecraft.core.Direction.*;

/**
 * Слой обстановки поверх готового чертежа: находит комнаты и ставит вещи только в пустые клетки (p.add).
 * Не занимает клетки сюжета ({@link Reserved}), метки с клеткой вокруг, проход перед дверями и у лестниц;
 * каждую вещь на полу проверяет, не отрезала ли она часть комнаты. Работает с Handcrafted 4.0.3 и без него.
 */
public final class Furnish {
	private enum Theme {
		IZBA, BARRACK, FLAT, SHOP, CLUB, BOILER, DISPATCH, GARAGE, SCHOOL, NURSERY, HOSPITAL, CINEMA, COUNCIL, CANTEEN,
		STATION, RADIO, BUNKER, SAWMILL, METEO, OFFICE, BATH, FISHER, POST, CHAPEL, WAGON, PARLOR, STABLE, RENTAL
	}

	private static final Map<String, Theme> THEMES = new HashMap<>();
	/** Здесь живут: вещей, которыми пользуются люди, на одну больше, чем коек */
	private static final Set<String> HOMES = new HashSet<>();

	private static final String[] VILLAGE_COLORS = {"red", "brown", "green", "gray", "orange", "blue"};
	private static final String[] CITY_COLORS = {"white", "light_gray", "cyan", "blue", "red", "brown"};
	private static final String[] CITY_TOPS = {"quartz_block", "calcite", "diorite", "smooth_stone"};
	private static final Block[] VILLAGE_RUGS = {Blocks.RED_CARPET, Blocks.BROWN_CARPET, Blocks.ORANGE_CARPET, Blocks.GRAY_CARPET, Blocks.GREEN_CARPET, Blocks.WHITE_CARPET};
	private static final Block[] CITY_RUGS = {Blocks.RED_CARPET, Blocks.BROWN_CARPET, Blocks.LIGHT_GRAY_CARPET, Blocks.BLUE_CARPET, Blocks.GREEN_CARPET, Blocks.CYAN_CARPET};

	private static void theme(Theme theme, String... kinds) {
		for (String kind : kinds) THEMES.put(kind, theme);
	}

	static {
		String[] izby = {"ked_mezzanine", "ked_watch", "ked_teacher", "ked_twins", "ked_veranda", "ked_tailor", "ked_baker", "ked_postman",
				"ked_driver", "fir_reader", "fir_empty", "fir_twins", "fir_guard", "fir_silent", "fir_bellman", "road_ranger", "road_hunter"};
		theme(Theme.IZBA, izby);
		String[] huts = {"site_guest", "site_shift", "site_blast", "road_trailer"};
		theme(Theme.WAGON, huts);
		HOMES.addAll(List.of(izby));
		HOMES.addAll(List.of(huts));
		theme(Theme.FISHER, "lake_net", "lake_pike", "lake_oar", "lake_smoke", "lake_watch", "lake_ice", "lake_boats", "road_hay");
		HOMES.addAll(List.of("lake_net", "lake_pike", "lake_oar", "lake_smoke", "lake_watch"));
		theme(Theme.BARRACK, "camp_red", "camp_blue", "camp_gold");
		theme(Theme.FLAT, "city_panel", "city_loggia", "city_house");
		theme(Theme.SHOP, "ked_shop", "city_store", "road_press", "site_fuel");
		theme(Theme.CLUB, "ked_club");
		theme(Theme.BOILER, "ked_heat", "city_boiler", "site_kiln", "site_diesel", "site_water", "road_power");
		theme(Theme.DISPATCH, "site_dispatch", "site_guard", "road_police", "city_watch", "city_gate", "city_kiosk");
		theme(Theme.GARAGE, "site_shop", "site_boxes", "site_depot", "city_garages");
		theme(Theme.SCHOOL, "fir_school", "city_school");
		theme(Theme.NURSERY, "city_nursery");
		theme(Theme.HOSPITAL, "city_hospital");
		theme(Theme.CINEMA, "city_zarya");
		theme(Theme.COUNCIL, "city_council");
		theme(Theme.CANTEEN, "city_canteen", "camp_food", "road_troika");
		theme(Theme.STATION, "site_hall", "site_train", "road_bus");
		theme(Theme.RADIO, "city_radio", "camp_radio", "site_radio");
		theme(Theme.BUNKER, "city_bunker", "site_shelter", "site_powder");
		theme(Theme.SAWMILL, "site_mill", "site_crusher");
		theme(Theme.METEO, "site_peak");
		theme(Theme.OFFICE, "site_clerk");
		theme(Theme.BATH, "ked_bath");
		theme(Theme.POST, "city_post", "frost_mail");
		theme(Theme.CHAPEL, "fir_chapel");
		theme(Theme.PARLOR, "frost_palace", "site_chalet");
		theme(Theme.STABLE, "frost_stable", "frost_shop");
		theme(Theme.RENTAL, "site_rental", "lake_dryer");
	}

	private final Plan p;
	private final RandomSource r;
	private final Theme theme;
	private final String kind;
	private final String villageWood;
	private final String houseColor;
	private final int houseStyle;
	/** Сюда ничего не ставим: сюжет, метки, двери, лестницы, подход к печи */
	private final Set<Long> keep = new HashSet<>();
	/** Наши вещи: спиной к ним не прислоняемся */
	private final Set<Long> placed = new HashSet<>();
	private final Set<String> once = new HashSet<>();
	private int beds, coats, mugs;
	private boolean odd;

	private Furnish(Plan p, Theme theme, String kind) {
		this.p = p;
		this.theme = theme;
		this.kind = kind;
		this.r = RandomSource.create(p.random.nextLong());
		this.villageWood = r.nextBoolean() ? "spruce" : "dark_oak";
		this.houseColor = (theme == Theme.FLAT || theme == Theme.SCHOOL || theme == Theme.HOSPITAL || theme == Theme.NURSERY)
				? CITY_COLORS[r.nextInt(CITY_COLORS.length)] : VILLAGE_COLORS[r.nextInt(VILLAGE_COLORS.length)];
		this.houseStyle = r.nextInt(6);
	}

	/** Комната: клетки под ногами на одной высоте */
	private static final class Room {
		int y;
		final List<BlockPos> cells = new ArrayList<>();
		/** Проходимые клетки всего этажа вместе с дверями: по ним проверяем, что ничего не отрезано */
		Set<Long> walk;
		int budget;
		boolean bed, stove, stairs;
	}

	/** Кто вызывает: {@link Kits#draw}. Чертёж без темы остаётся как был. */
	static void apply(String kind, Plan p) {
		Theme theme = THEMES.get(kind);
		if (theme == null || p.blocks.isEmpty()) {
			return;
		}
		Furnish f = new Furnish(p, theme, kind);
		f.guard(kind);
		List<Room> rooms = f.rooms();
		if (HOMES.contains(kind)) {
			f.beds = (int) p.blocks.values().stream()
					.filter(s -> s.hasProperty(BlockStateProperties.BED_PART) && s.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD)
					.count();
			f.coats = f.beds == 0 ? 0 : f.beds + 1;
			f.mugs = f.beds == 0 ? 0 : Math.min(MugsBlock.MOST, f.beds + 1);
			f.odd = f.r.nextInt(5) == 0;
		}
		if (theme == Theme.CLUB) {
			rooms.sort((a, b) -> b.y - a.y);
		}
		for (int i = 0; i < rooms.size(); i++) {
			f.furnish(rooms.get(i), i);
		}
		f.hooks(rooms);
	}

	/** Сколько пальто висит там, где живут и работают не избами: в лагере, городе и на Автобазе. По одному на комнату, пока хватает */
	private static int hooksIn(Theme theme) {
		return switch (theme) {
			case FLAT -> 4;
			case BARRACK -> 3;
			case GARAGE, HOSPITAL -> 2;
			case DISPATCH, METEO, NURSERY -> 1;
			default -> 0;
		};
	}

	/** Идёт последним и своим проходом: остальная обстановка от него не сдвигается */
	private void hooks(List<Room> rooms) {
		int left = hooksIn(theme);
		for (int round = 0; round < 2 && left > 0; round++) {
			for (Room room : rooms) {
				if (left > 0 && (hang(room, Decor.COAT, 1) || hang(room, Decor.COAT, 2))) left--;
			}
		}
	}

	// ---------- что занято ----------

	private void keep(int x, int y, int z) {
		keep.add(BlockPos.asLong(x, y, z));
	}

	private void around(BlockPos c) {
		for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) keep(c.getX() + x, c.getY() + y, c.getZ() + z);
	}

	private void guard(String kind) {
		for (int[] b : Reserved.of(kind)) {
			for (int x = b[0] - 1; x <= b[3] + 1; x++) {
				for (int y = b[1] - 1; y <= b[4] + 1; y++) {
					for (int z = b[2] - 1; z <= b[5] + 1; z++) keep(x, y, z);
				}
			}
		}
		p.marks.values().forEach(this::around);
		for (long at : p.blocks.keySet()) {
			BlockPos up = BlockPos.of(at);
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) gap(up.getX() + x, up.getY(), up.getZ() + z);
		}
		p.blocks.long2ObjectEntrySet().forEach(e -> {
			BlockPos pos = BlockPos.of(e.getLongKey());
			BlockState s = e.getValue();
			Block block = s.getBlock();
			if (block instanceof DoorBlock || block instanceof FenceGateBlock) {
				Direction d = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
				for (int i = -2; i <= 2; i++) {
					for (int y = 0; y <= 2; y++) keep(pos.getX() + d.getStepX() * i, pos.getY() + y, pos.getZ() + d.getStepZ() * i);
				}
			} else if (block instanceof LadderBlock) {
				for (int x = -1; x <= 1; x++) for (int y = -1; y <= 2; y++) for (int z = -1; z <= 1; z++) keep(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
			} else if (block instanceof StairBlock && flight(pos)) {
				for (int x = -1; x <= 1; x++) for (int y = 0; y <= 3; y++) for (int z = -1; z <= 1; z++) keep(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
			} else if (block instanceof LeverBlock || block instanceof ButtonBlock || block instanceof LecternBlock || block instanceof FurnaceBlock
					|| block instanceof BarrelBlock && p.chests.containsKey(e.getLongKey()) || s.is(Blocks.BELL) || s.is(Blocks.CAMPFIRE)) {
				for (Direction d : Direction.values()) {
					BlockPos n = pos.relative(d);
					keep(n.getX(), n.getY(), n.getZ());
				}
			} else if (block == Decor.GAS_STOVE || block == Decor.SINK) {
				// бережём подход спереди, но оставляем бока под кухонный ряд
				Direction d = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
				BlockPos front = pos.relative(d);
				keep(front.getX(), front.getY(), front.getZ());
				keep(front.getX(), front.getY() + 1, front.getZ());
			}
		});
	}

	private void gap(int x, int y, int z) {
		if (!walkable(x, y, z)) return;
		for (Direction d : new Direction[]{EAST, SOUTH}) {
			Direction side = d.getClockWise();
			if (full(at(x + side.getStepX(), y, z + side.getStepZ())) && full(at(x - side.getStepX(), y, z - side.getStepZ()))) {
				for (int i = -1; i <= 1; i++) {
					for (int h = 0; h <= 1; h++) keep(x + d.getStepX() * i, y + h, z + d.getStepZ() * i);
				}
			}
		}
	}

	/** Ступень марша, а не стул: рядом по диагонали есть ещё ступень выше или ниже */
	private boolean flight(BlockPos pos) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int y : new int[]{-1, 1}) {
				BlockState s = p.get(pos.getX() + d.getStepX(), pos.getY() + y, pos.getZ() + d.getStepZ());
				if (s != null && s.getBlock() instanceof StairBlock) return true;
			}
		}
		return false;
	}

	// ---------- комнаты ----------

	private BlockState at(int x, int y, int z) {
		BlockState s = p.get(x, y, z);
		return s == null ? Blocks.AIR.defaultBlockState() : s;
	}

	private static boolean full(BlockState s) {
		return s.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
	}

	private boolean floor(int x, int y, int z) {
		BlockState s = at(x, y - 1, z);
		return s.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, UP) && !(s.getBlock() instanceof StairBlock);
	}

	private boolean open(int x, int y, int z) {
		BlockState s = at(x, y, z);
		return s.isAir() || s.getBlock() instanceof CarpetBlock || s.getBlock() instanceof DoorBlock || s.is(StoryInit.BOOTS)
				|| s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
	}

	private boolean walkable(int x, int y, int z) {
		BlockState head = at(x, y + 1, z);
		return open(x, y, z) && (head.isAir() || head.getBlock() instanceof DoorBlock || head.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty())
				&& floor(x, y, z);
	}

	/** Стена для луча: то, за чем комната кончается */
	private static boolean wall(BlockState s) {
		return full(s) || s.getBlock() instanceof DoorBlock || s.getBlock() instanceof IronBarsBlock && !s.is(Blocks.IRON_BARS);
	}

	private boolean roofed(int x, int y, int z) {
		for (int up = 2; up <= 16; up++) {
			if (!at(x, y + up, z).isAir()) return true;
		}
		return false;
	}

	/** Клетки этажа в пяти шагах от открытого неба: крыльцо, свес крыши, порог распахнутых ворот */
	private Set<Long> porches(int minX, int maxX, int y, int minZ, int maxZ) {
		Set<Long> seen = new HashSet<>();
		List<BlockPos> edge = new ArrayList<>();
		for (int x = minX - 1; x <= maxX + 1; x++) {
			for (int z = minZ - 1; z <= maxZ + 1; z++) {
				if (!wall(at(x, y + 1, z)) && !roofed(x, y, z) && seen.add(BlockPos.asLong(x, y, z))) edge.add(new BlockPos(x, y, z));
			}
		}
		for (int step = 0; step < 5; step++) {
			List<BlockPos> next = new ArrayList<>();
			for (BlockPos a : edge) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos b = a.relative(d);
					if (b.getX() < minX || b.getX() > maxX || b.getZ() < minZ || b.getZ() > maxZ) continue;
					if (!wall(at(b.getX(), y + 1, b.getZ())) && !full(at(b.getX(), y, b.getZ())) && seen.add(b.asLong())) next.add(b);
				}
			}
			edge = next;
		}
		return seen;
	}

	/** Под крышей и со стенами хотя бы с трёх сторон */
	private boolean inside(int x, int y, int z) {
		if (!roofed(x, y, z)) return false;
		int walls = 0;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int i = 1; i <= 24; i++) {
				if (wall(at(x + d.getStepX() * i, y + 1, z + d.getStepZ() * i))) {
					walls++;
					break;
				}
			}
		}
		return walls >= 3;
	}

	private List<Room> rooms() {
		int minX = Integer.MAX_VALUE, minY = minX, minZ = minX, maxX = Integer.MIN_VALUE, maxY = maxX, maxZ = maxX;
		for (long at : p.blocks.keySet()) {
			minX = Math.min(minX, BlockPos.getX(at));
			maxX = Math.max(maxX, BlockPos.getX(at));
			minY = Math.min(minY, BlockPos.getY(at));
			maxY = Math.max(maxY, BlockPos.getY(at));
			minZ = Math.min(minZ, BlockPos.getZ(at));
			maxZ = Math.max(maxZ, BlockPos.getZ(at));
		}
		List<Room> rooms = new ArrayList<>();
		for (int y = minY; y <= maxY; y++) {
			Set<Long> level = new HashSet<>();
			for (int x = minX; x <= maxX; x++) {
				for (int z = minZ; z <= maxZ; z++) {
					if (walkable(x, y, z)) level.add(BlockPos.asLong(x, y, z));
				}
			}
			for (List<BlockPos> part : parts(level)) {
				if (part.stream().noneMatch(this::entrance)) continue;
				Set<Long> walk = new HashSet<>();
				part.forEach(c -> walk.add(c.asLong()));
				Set<Long> plain = new HashSet<>(walk);
				plain.removeIf(at -> at(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at)).getBlock() instanceof DoorBlock);
				Set<Long> outdoor = porches(minX, maxX, y, minZ, maxZ);
				for (List<BlockPos> cells : parts(plain)) {
					Room room = new Room();
					room.y = y;
					room.walk = walk;
					for (BlockPos c : cells) {
						if (!outdoor.contains(c.asLong()) && inside(c.getX(), y, c.getZ())) room.cells.add(c);
					}
					if (room.cells.size() < 4) continue;
					room.budget = Math.max(2, room.cells.size() / 3);
					for (BlockPos c : room.cells) {
						for (Direction d : Direction.Plane.HORIZONTAL) {
							BlockState ns = at(c.getX() + d.getStepX(), y, c.getZ() + d.getStepZ());
							Block b = ns.getBlock();
							room.bed |= b instanceof BedBlock || ns.hasProperty(BlockStateProperties.BED_PART);
							room.stove |= b instanceof FurnaceBlock || b == Decor.GAS_STOVE || b == Decor.FRIDGE;
							for (int h = -1; h <= 1; h++) {
								BlockPos n = c.relative(d).above(h);
								room.stairs |= at(n.getX(), n.getY(), n.getZ()).getBlock() instanceof StairBlock && flight(n);
							}
						}
					}
					rooms.add(room);
				}
			}
		}
		return rooms;
	}

	private boolean entrance(BlockPos c) {
		if (at(c.getX(), c.getY(), c.getZ()).getBlock() instanceof DoorBlock) return true;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos n = c.relative(d);
			for (int y = -1; y <= 1; y++) {
				Block b = at(n.getX(), n.getY() + y, n.getZ()).getBlock();
				if (b instanceof LadderBlock || b instanceof StairBlock) return true;
			}
		}
		return false;
	}

	/** Связные куски множества клеток одного этажа, в постоянном порядке */
	private static List<List<BlockPos>> parts(Set<Long> cells) {
		List<Long> order = new ArrayList<>(cells);
		Collections.sort(order);
		Set<Long> left = new HashSet<>(cells);
		List<List<BlockPos>> parts = new ArrayList<>();
		for (long start : order) {
			if (!left.remove(start)) continue;
			List<BlockPos> part = new ArrayList<>(List.of(BlockPos.of(start)));
			for (int i = 0; i < part.size(); i++) {
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = part.get(i).relative(d);
					if (left.remove(n.asLong())) part.add(n);
				}
			}
			parts.add(part);
		}
		return parts;
	}

	/** Убрать группу клеток из прохода, если все соседние с ними проходимые клетки останутся связаны */
	private boolean takeAll(Room room, List<BlockPos> cells) {
		Set<Long> drop = new HashSet<>();
		for (BlockPos c : cells) {
			if (!room.walk.contains(c.asLong())) return false;
			drop.add(c.asLong());
		}
		List<BlockPos> next = new ArrayList<>();
		Set<Long> nextSet = new HashSet<>();
		for (BlockPos c : cells) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos n = c.relative(d);
				long nl = n.asLong();
				if (room.walk.contains(nl) && !drop.contains(nl) && nextSet.add(nl)) next.add(n);
			}
		}
		if (next.isEmpty()) return false;
		room.walk.removeAll(drop);
		Set<Long> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(next.get(0)));
		seen.add(next.get(0).asLong());
		int found = 1;
		while (!queue.isEmpty() && found < next.size()) {
			BlockPos a = queue.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = a.relative(d);
				long bl = b.asLong();
				if (room.walk.contains(bl) && seen.add(bl)) {
					if (nextSet.contains(bl)) found++;
					queue.add(b);
				}
			}
		}
		if (found < next.size()) {
			room.walk.addAll(drop);
			return false;
		}
		return true;
	}

	private boolean take(Room room, BlockPos c) {
		return takeAll(room, List.of(c));
	}

	// ---------- где можно ----------

	private boolean free(int x, int y, int z) {
		BlockState s = p.get(x, y, z);
		return (s == null || s.isAir()) && !keep.contains(BlockPos.asLong(x, y, z));
	}

	/** За спиной настоящая стена: не стекло, не наша вещь, не печь */
	private boolean backing(BlockPos c, Direction out) {
		BlockPos n = c.relative(out.getOpposite());
		BlockState s = at(n.getX(), n.getY(), n.getZ());
		Block b = s.getBlock();
		return full(s) && !(b instanceof HalfTransparentBlock) && !(b instanceof FurnaceBlock)
				&& !(b instanceof BarrelBlock) && !placed.contains(n.asLong()) && !s.is(Blocks.REDSTONE_LAMP);
	}

	/** Стеклянное окно за спиной на высоте y+1 */
	private boolean underWindow(BlockPos c, Direction out) {
		BlockPos wall = c.relative(out.getOpposite());
		BlockState low = at(wall.getX(), wall.getY(), wall.getZ());
		BlockState glass = at(wall.getX(), wall.getY() + 1, wall.getZ());
		Block gb = glass.getBlock();
		return full(low) && !placed.contains(wall.asLong())
				&& (gb instanceof HalfTransparentBlock || gb instanceof IronBarsBlock && !glass.is(Blocks.IRON_BARS));
	}

	/** Клетки у стен этой комнаты в случайном порядке, углы первыми при corner */
	private List<Map.Entry<BlockPos, Direction>> spots(Room room, int h, boolean corner) {
		List<Map.Entry<BlockPos, Direction>> all = new ArrayList<>();
		List<Map.Entry<BlockPos, Direction>> corners = new ArrayList<>();
		for (BlockPos cell : room.cells) {
			BlockPos c = cell.above(h);
			List<Direction> backs = new ArrayList<>();
			for (Direction out : Direction.Plane.HORIZONTAL) {
				if (backing(c, out)) backs.add(out);
			}
			if (backs.isEmpty()) continue;
			Map.Entry<BlockPos, Direction> e = Map.entry(cell, backs.get(r.nextInt(backs.size())));
			(backs.size() > 1 ? corners : all).add(e);
		}
		shuffle(all);
		shuffle(corners);
		List<Map.Entry<BlockPos, Direction>> out = new ArrayList<>(corner ? corners : all);
		out.addAll(corner ? all : corners);
		return out;
	}

	private <T> void shuffle(List<T> list) {
		for (int i = list.size() - 1; i > 0; i--) Collections.swap(list, i, r.nextInt(i + 1));
	}

	private void put(BlockPos c, BlockState s) {
		p.add(c.getX(), c.getY(), c.getZ(), s);
		placed.add(c.asLong());
	}

	private static boolean solidItem(BlockState s) {
		return !s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
	}

	/** Можно ли занять клетку пола вещью (и всё, что над ней на tall клеток) */
	private boolean onFloor(Room room, BlockPos c, int tall) {
		if (room.budget <= 0) return false;
		for (int i = 0; i < tall; i++) {
			if (!free(c.getX(), c.getY() + i, c.getZ())) return false;
		}
		return take(room, c);
	}

	private boolean hasBlock(Room room, Block target) {
		for (BlockPos c : room.cells) {
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (at(c.getX() + d.getStepX(), room.y, c.getZ() + d.getStepZ()).is(target)) return true;
			}
			if (at(c.getX(), room.y, c.getZ()).is(target)) return true;
		}
		return false;
	}

	// ---------- как ставить ----------

	private boolean floorItem(Room room, Block block, boolean corner) {
		return floorState(room, block.defaultBlockState(), corner);
	}

	private boolean floorState(Room room, BlockState state, boolean corner) {
		if (state == null) return false;
		for (var e : spots(room, 0, corner)) {
			BlockState s = turned(state, e.getValue());
			BlockPos c = e.getKey();
			if (solidItem(s) ? onFloor(room, c, 1) : free(c.getX(), c.getY(), c.getZ())) {
				put(c, s);
				if (solidItem(s)) room.budget--;
				return true;
			}
		}
		return false;
	}

	private static BlockState turned(BlockState state, Direction out) {
		return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
				? state.setValue(BlockStateProperties.HORIZONTAL_FACING, out) : state;
	}

	/** В два блока вверх: шкафы, стеллажи, ширмы */
	private boolean tall(Room room, BlockState bottom, BlockState top) {
		if (bottom == null || top == null) return false;
		for (var e : spots(room, 1, true)) {
			BlockPos c = e.getKey();
			if (backing(c, e.getValue()) && onFloor(room, c, 2)) {
				put(c, turned(bottom, e.getValue()));
				put(c.above(), turned(top, e.getValue()));
				room.budget--;
				return true;
			}
		}
		return false;
	}

	private boolean tall(Room room, Block block) {
		return tall(room, block.defaultBlockState(), block.defaultBlockState());
	}

	/**
	 * Ряд вдоль стены по направлению {@code out.getClockWise()} длиной от maxLen до minLen.
	 * Проверяет стену за спиной каждой клетки и связность прохода после установки всего ряда.
	 */
	private boolean wallRow(Room room, int minLen, int maxLen, int clearH, boolean corner, RowPlacer placer) {
		if (room.budget < minLen) return false;
		Set<Long> cellSet = new HashSet<>();
		room.cells.forEach(c -> cellSet.add(c.asLong()));
		for (int len = maxLen; len >= minLen; len--) {
			if (room.budget < len) continue;
			for (var e : spots(room, 0, corner)) {
				BlockPos start = e.getKey();
				Direction out = e.getValue();
				Direction side = out.getClockWise();
				List<BlockPos> run = new ArrayList<>(len);
				boolean ok = true;
				for (int i = 0; i < len; i++) {
					BlockPos c = start.relative(side, i);
					if (!cellSet.contains(c.asLong()) || !backing(c, out)) {
						ok = false;
						break;
					}
					for (int h = 0; h < clearH; h++) {
						if (!free(c.getX(), c.getY() + h, c.getZ())) {
							ok = false;
							break;
						}
					}
					if (!ok) break;
					run.add(c);
				}
				if (ok && takeAll(room, run)) {
					placer.place(run, out);
					room.budget -= len;
					return true;
				}
			}
		}
		return false;
	}

	@FunctionalInterface
	private interface RowPlacer {
		void place(List<BlockPos> run, Direction out);
	}

	/** Диван Handcrafted (2-3 блока с правильными частями right/middle/left) или откат на ступени */
	private boolean couch(Room room, String wood, String color, Block fallbackStairs) {
		return wallRow(room, 2, 3, 2, false, (run, out) -> {
			for (int i = 0; i < run.size(); i++) {
				put(run.get(i), ModBlocks.couch(wood, out, color, i, run.size(), fallbackStairs));
			}
		});
	}

	/** Деревенская лавка Handcrafted вдоль стены */
	private boolean diningBench(Room room, String wood, Block fallbackStairs) {
		return wallRow(room, 2, 3, 1, false, (run, out) -> {
			for (int i = 0; i < run.size(); i++) {
				put(run.get(i), ModBlocks.diningBench(wood, out, i, run.size(), fallbackStairs));
			}
		});
	}

	/** Вокзальная или парковая скамья Handcrafted */
	private boolean metalBench(Room room, Block fallbackStairs) {
		return wallRow(room, 2, 3, 1, false, (run, out) -> {
			for (int i = 0; i < run.size(); i++) {
				put(run.get(i), ModBlocks.bench(out, i, run.size(), fallbackStairs));
			}
		});
	}

	/** Деревенский буфет: ряд тумб (drawer) внизу, полка с посудой/банками наверху */
	private boolean buffet(Room room, String wood) {
		int type = 1 + r.nextInt(4);
		int shelfType = 1 + r.nextInt(5);
		return wallRow(room, 2, 2, 2, true, (run, out) -> {
			for (int i = 0; i < run.size(); i++) {
				BlockPos c = run.get(i);
				put(c, ModBlocks.drawer(wood, out, i, run.size(), type, Parts.barrel(out)));
				BlockPos up = c.above();
				if (backing(up, out) && free(up.getX(), up.getY(), up.getZ())) {
					if (i == 0 && ModBlocks.has("handcrafted:" + wood + "_shelf")) {
						put(up, ModBlocks.shelf(wood, out, 0, 1, shelfType, Decor.JARS.defaultBlockState()));
					} else {
						BlockState dish = i == 0
								? ModBlocks.crockery("wood_crockery_combo", out, turned(Decor.DISHES.defaultBlockState(), out))
								: ModBlocks.jamJar(out, 1 + r.nextInt(3), turned(Decor.JARS.defaultBlockState(), out));
						put(up, dish);
					}
				}
			}
		});
	}

	/** Советская стенка-сервант (2 в ширину x 2 в высоту, если тесно - 1x2) */
	private boolean sideboard(Room room) {
		return wallRow(room, 1, 2, 2, true, (run, out) -> {
			for (BlockPos c : run) {
				put(c, turned(two(Decor.SIDEBOARD, 0), out));
				if (free(c.getX(), c.getY() + 1, c.getZ())) {
					put(c.above(), turned(two(Decor.SIDEBOARD, 1), out));
				}
			}
		});
	}

	/** Городской кухонный ряд: counter + раковина/плита внизу, cupboard на стене наверху */
	private boolean kitchenRow(Room room, String wood, String top) {
		boolean needSink = !hasBlock(room, Decor.SINK);
		boolean needStove = !hasBlock(room, Decor.GAS_STOVE) && !hasBlock(room, Blocks.FURNACE);
		int cType = 1 + r.nextInt(3);
		int cupType = 1 + r.nextInt(2);
		return wallRow(room, 2, 3, 2, true, (run, out) -> {
			for (int i = 0; i < run.size(); i++) {
				BlockPos c = run.get(i);
				BlockState low;
				if (i == 0 && needSink) {
					low = turned(Decor.SINK.defaultBlockState(), out);
				} else if (i == run.size() - 1 && needStove) {
					low = turned(Decor.GAS_STOVE.defaultBlockState(), out);
				} else {
					low = ModBlocks.counter(wood, out, top, cType, Blocks.BIRCH_PLANKS.defaultBlockState());
				}
				put(c, low);
				// верхний шкафчик на y+2, если есть стена и не занято потолком
				BlockPos high = c.above(2);
				if (backing(high, out) && free(high.getX(), high.getY(), high.getZ())) {
					if (low.is(Decor.GAS_STOVE)) {
						put(high, ModBlocks.hood(out, turned(Decor.JARS.defaultBlockState(), out)));
					} else {
						put(high, ModBlocks.cupboard(wood, out, cupType, turned(Decor.JARS.defaultBlockState(), out)));
					}
				}
				// посуда на столешнице counter
				if (!low.is(Decor.SINK) && !low.is(Decor.GAS_STOVE) && free(c.getX(), c.getY() + 1, c.getZ())) {
					BlockState onTop = i % 2 == 0
							? ModBlocks.crockery("white_crockery_combo", out, turned(Decor.DISHES.defaultBlockState(), out))
							: ModBlocks.jamJar(out, 2, turned(Decor.LAMP.defaultBlockState(), out));
					put(c.above(), onTop);
				}
			}
		});
	}

	/** Стол Handcrafted со стулом рядом и мелочью сверху */
	private boolean tableWithChair(Room room, String wood, String clothColor, Block fallbackSlab, Block fallbackStairs, BlockState top) {
		if (room.budget < 2) return false;
		Set<Long> cellSet = new HashSet<>();
		room.cells.forEach(c -> cellSet.add(c.asLong()));
		for (var e : spots(room, 0, false)) {
			BlockPos t = e.getKey();
			Direction out = e.getValue();
			Direction side = out.getClockWise();
			BlockPos ch = t.relative(side);
			if (!cellSet.contains(ch.asLong()) || !free(t.getX(), t.getY(), t.getZ()) || !free(t.getX(), t.getY() + 1, t.getZ())
					|| !free(ch.getX(), ch.getY(), ch.getZ())) continue;
			if (takeAll(room, List.of(t, ch))) {
				put(t, ModBlocks.table(wood, clothColor, fallbackSlab));
				if (top != null) put(t.above(), turned(top, out));
				put(ch, ModBlocks.chair(wood, side.getOpposite(), clothColor, fallbackStairs));
				room.budget -= 2;
				return true;
			}
		}
		return false;
	}

	/** Письменный стол со стулом (город и школа) */
	private boolean deskWithChair(Room room, String wood, String color, BlockState top) {
		if (room.budget < 1) return false;
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			if (onFloor(room, c, 2)) {
				put(c, ModBlocks.desk(wood, out, color, Parts.slab(wood.equals("birch") ? Blocks.BIRCH_SLAB : Blocks.SPRUCE_SLAB, true)));
				if (top != null) put(c.above(), turned(top, out));
				room.budget--;
				// если перед столом свободно и не режет проход - ставим стул лицом к столу
				BlockPos front = c.relative(out);
				if (room.budget > 0 && room.cells.contains(front) && free(front.getX(), front.getY(), front.getZ()) && take(room, front)) {
					put(front, ModBlocks.chair(wood, out.getOpposite(), color, wood.equals("birch") ? Blocks.BIRCH_STAIRS : Blocks.SPRUCE_STAIRS));
					room.budget--;
				}
				return true;
			}
		}
		return false;
	}

	/** Тумбочка (nightstand) у стены с вещью сверху */
	private boolean nightstand(Room room, String wood, String color, BlockState top) {
		for (var e : spots(room, 0, true)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			if (onFloor(room, c, 2)) {
				put(c, ModBlocks.nightstand(wood, out, color, Parts.barrel(UP)));
				if (top != null) put(c.above(), turned(top, out));
				room.budget--;
				return true;
			}
		}
		return false;
	}

	/** Шкаф 2x1x2 slaviki_home:{wood}_wardrobe в спальне: все 4 части и свободный подход перед дверцами */
	private boolean wardrobe(Room room, String wood) {
		if (!ModBlocks.has("slaviki_home:" + wood + "_wardrobe") || room.budget < 2) return false;
		Set<Long> cellSet = new HashSet<>();
		room.cells.forEach(c -> cellSet.add(c.asLong()));
		for (var e : spots(room, 0, true)) {
			BlockPos a = e.getKey();
			Direction out = e.getValue();
			BlockPos b = a.relative(out.getClockWise());
			if (!cellSet.contains(b.asLong()) || !backing(a, out) || !backing(b, out)
					|| !backing(a.above(), out) || !backing(b.above(), out)) continue;
			if (!free(a.getX(), a.getY(), a.getZ()) || !free(a.getX(), a.getY() + 1, a.getZ())
					|| !free(b.getX(), b.getY(), b.getZ()) || !free(b.getX(), b.getY() + 1, b.getZ())) continue;
			// перед дверцами должен быть свободный проход, чтобы можно было зайти в шкаф
			BlockPos fa = a.relative(out), fb = b.relative(out);
			if (!room.walk.contains(fa.asLong()) || !room.walk.contains(fb.asLong())) continue;
			if (!takeAll(room, List.of(a, b))) continue;
			BlockState s00 = ModBlocks.wardrobe(wood, out, 0, 0);
			BlockState s10 = ModBlocks.wardrobe(wood, out, 1, 0);
			BlockState s01 = ModBlocks.wardrobe(wood, out, 0, 1);
			BlockState s11 = ModBlocks.wardrobe(wood, out, 1, 1);
			if (s00 == null || s10 == null || s01 == null || s11 == null) {
				room.walk.add(a.asLong());
				room.walk.add(b.asLong());
				return false;
			}
			put(a, s00);
			put(b, s10);
			put(a.above(), s01);
			put(b.above(), s11);
			room.budget -= 2;
			return true;
		}
		return false;
	}

	/** Железный шкафчик 1x1x2 slaviki_hide:locker, если зарегистрирован */
	private boolean locker(Room room) {
		if (!ModBlocks.has("slaviki_hide:locker")) return false;
		for (var e : spots(room, 1, true)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			BlockPos front = c.relative(out);
			if (!backing(c, out) || !room.walk.contains(front.asLong())) continue;
			if (onFloor(room, c, 2)) {
				BlockState low = ModBlocks.locker(out, false);
				BlockState high = ModBlocks.locker(out, true);
				if (low != null && high != null) {
					put(c, low);
					put(c.above(), high);
					room.budget--;
					return true;
				}
				room.walk.add(c.asLong());
			}
		}
		return false;
	}

	/** Стол со скатертью slaviki_hide:cloth_table, если зарегистрирован */
	private boolean clothTable(Room room, BlockState onTop) {
		if (!ModBlocks.has("slaviki_hide:cloth_table")) return false;
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			if (!room.walk.contains(c.relative(out).asLong())) continue;
			if (onFloor(room, c, onTop != null ? 2 : 1)) {
				BlockState tbl = ModBlocks.clothTable(out);
				if (tbl != null) {
					put(c, tbl);
					if (onTop != null) put(c.above(), turned(onTop, out));
					room.budget--;
					return true;
				}
				room.walk.add(c.asLong());
			}
		}
		return false;
	}

	/** Большой ящик slaviki_hide:crate, если зарегистрирован */
	private boolean hideCrate(Room room) {
		if (!ModBlocks.has("slaviki_hide:crate")) return false;
		for (var e : spots(room, 0, true)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			if (!room.walk.contains(c.relative(out).asLong())) continue;
			if (onFloor(room, c, 1)) {
				BlockState cr = ModBlocks.crate(out);
				if (cr != null) {
					put(c, cr);
					room.budget--;
					return true;
				}
				room.walk.add(c.asLong());
			}
		}
		return false;
	}

	/** Батарея под окнами этой комнаты (проходу не мешает) */
	private void radiators(Room room, int limit) {
		int left = limit;
		List<BlockPos> cells = new ArrayList<>(room.cells);
		shuffle(cells);
		for (BlockPos c : cells) {
			if (left <= 0) return;
			if (!free(c.getX(), c.getY(), c.getZ())) continue;
			for (Direction out : Direction.Plane.HORIZONTAL) {
				if (underWindow(c, out)) {
					put(c, turned(Decor.RADIATOR.defaultBlockState(), out));
					left--;
					break;
				}
			}
		}
	}

	/** Половик в свободной части пола: проходу не мешает */
	private void floorRug(Room room, Block a, Block b) {
		Set<Long> cellSet = new HashSet<>();
		room.cells.forEach(c -> cellSet.add(c.asLong()));
		List<BlockPos> cells = new ArrayList<>(room.cells);
		shuffle(cells);
		for (BlockPos c : cells) {
			// ищем 2x2 свободного пола без ковров и меток
			boolean ok = true;
			for (int dx = 0; dx < 2 && ok; dx++) {
				for (int dz = 0; dz < 2 && ok; dz++) {
					BlockPos n = c.offset(dx, 0, dz);
					if (!cellSet.contains(n.asLong()) || !free(n.getX(), n.getY(), n.getZ())) ok = false;
				}
			}
			if (ok) {
				for (int dx = 0; dx < 2; dx++) {
					for (int dz = 0; dz < 2; dz++) {
						put(c.offset(dx, 0, dz), ((dx + dz) % 2 == 0 ? a : b).defaultBlockState());
					}
				}
				return;
			}
		}
	}

	/** Плафон на потолке комнаты: крепится прямо под сплошным перекрытием, проходу не мешает */
	private void lightRoom(Room room, boolean lit) {
		if (room.cells.isEmpty()) return;
		int count = room.cells.size() > 45 ? 2 : 1;
		// центр комнаты
		int sx = 0, sz = 0;
		for (BlockPos c : room.cells) {
			sx += c.getX();
			sz += c.getZ();
		}
		int cx = sx / room.cells.size(), cz = sz / room.cells.size();
		List<BlockPos> sorted = new ArrayList<>(room.cells);
		sorted.sort((a, b) -> Integer.compare(
				(a.getX() - cx) * (a.getX() - cx) + (a.getZ() - cz) * (a.getZ() - cz),
				(b.getX() - cx) * (b.getX() - cx) + (b.getZ() - cz) * (b.getZ() - cz)));
		List<BlockPos> litAt = new ArrayList<>();
		for (BlockPos c : sorted) {
			if (litAt.size() >= count) break;
			boolean far = true;
			for (BlockPos prev : litAt) {
				if (prev.distSqr(c) < 16) {
					far = false;
					break;
				}
			}
			if (!far) continue;
			for (int h = 2; h <= 5; h++) {
				int y = c.getY() + h;
				if (!at(c.getX(), y + 1, c.getZ()).isAir()) {
					if (p.ceiling(c.getX(), y + 1, c.getZ()) && free(c.getX(), y, c.getZ())) {
						put(new BlockPos(c.getX(), y, c.getZ()), Decor.ceilingLamp(lit));
						litAt.add(c);
					}
					break;
				}
			}
		}
	}

	/** Стол у стены (Handcrafted или откат на полублок/бочку) и на нём предмет */
	private boolean table(Room room, BlockState top) {
		String wood = (theme == Theme.FLAT || theme == Theme.SCHOOL || theme == Theme.HOSPITAL || theme == Theme.NURSERY || theme == Theme.COUNCIL) ? "birch" : villageWood;
		Block slab = wood.equals("birch") ? Blocks.BIRCH_SLAB : Blocks.SPRUCE_SLAB;
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			Direction out = e.getValue();
			if (onFloor(room, c, 2)) {
				BlockState base = r.nextInt(3) == 0
						? ModBlocks.nightstand(wood, out, "none", Parts.barrel(UP))
						: ModBlocks.table(wood, "none", slab);
				put(c, base);
				put(c.above(), turned(top, out));
				room.budget--;
				return true;
			}
		}
		return false;
	}

	private boolean table(Room room, Block top) {
		return table(room, top.defaultBlockState());
	}

	/** На стене на высоте h от пола; проходу не мешает */
	private boolean hang(Room room, BlockState state, int h) {
		if (state == null) return false;
		for (var e : spots(room, h, false)) {
			BlockPos c = e.getKey().above(h);
			if (backing(c, e.getValue()) && free(c.getX(), c.getY(), c.getZ())) {
				put(c, turned(state, e.getValue()));
				return true;
			}
		}
		return false;
	}

	private boolean hang(Room room, Block block, int h) {
		return hang(room, block.defaultBlockState(), h);
	}

	private BlockState poster(int art) {
		return Decor.POSTER.defaultBlockState().setValue(Decor.Poster.ART, art);
	}

	private static BlockState two(Block block, int piece) {
		return block.defaultBlockState().setValue(Decor.Twin.PIECE, piece);
	}

	/** Труба под потолком вдоль одной из стен */
	private void pipes(Room room, int runs) {
		for (var e : spots(room, 0, true)) {
			if (runs <= 0) return;
			BlockPos cell = e.getKey();
			int up = 2;
			while (up < 7 && at(cell.getX(), cell.getY() + up + 1, cell.getZ()).isAir()) up++;
			if (up >= 7) up = 3;
			for (int h = up; h >= 2; h--) {
				BlockPos c = cell.above(h);
				Direction out = e.getValue();
				if (!backing(c, out) || !free(c.getX(), c.getY(), c.getZ())) continue;
				put(c, turned(two(Decor.PIPE, 0), out));
				Direction side = out.getClockWise();
				for (int sign : new int[]{1, -1}) {
					for (int i = 1; i < 6; i++) {
						BlockPos n = c.relative(side, i * sign);
						if (!room.cells.contains(n.below(h)) || !backing(n, out) || !free(n.getX(), n.getY(), n.getZ())) break;
						put(n, turned(two(Decor.PIPE, 0), out));
					}
				}
				runs--;
				break;
			}
		}
	}

	/** Сложить кучку: до n блоков на полу рядом с углом */
	private void pile(Room room, BlockState state, int n) {
		for (int i = 0; i < n; i++) floorState(room, state, true);
	}

	private void chair(Room room, boolean faceWall) {
		String wood = (theme == Theme.FLAT || theme == Theme.SCHOOL || theme == Theme.COUNCIL) ? "birch" : villageWood;
		Block stairs = wood.equals("birch") ? Blocks.BIRCH_STAIRS : Blocks.OAK_STAIRS;
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			if (onFloor(room, c, 1)) {
				Direction dir = faceWall ? e.getValue().getOpposite() : e.getValue();
				put(c, ModBlocks.chair(wood, dir, "none", stairs));
				room.budget--;
				return;
			}
		}
	}

	private void bench(Room room, int n) {
		for (int i = 0; i < n; i++) {
			if (!metalBench(room, Blocks.SPRUCE_STAIRS)) {
				for (var e : spots(room, 0, false)) {
					BlockPos c = e.getKey();
					if (onFloor(room, c, 1)) {
						put(c, ModBlocks.bench(e.getValue(), 0, 1, Blocks.SPRUCE_STAIRS));
						room.budget--;
						break;
					}
				}
			}
		}
	}

	// ---------- темы ----------

	private boolean once(String what) {
		return once.add(what);
	}

	private static int fill(Room room, int per) {
		return Math.max(1, room.cells.size() / per);
	}

	private void furnish(Room room, int roomIndex) {
		if (beds > 0 && theme == Theme.WAGON) people(room);
		int variant = Math.floorMod(houseStyle + roomIndex, 6);
		switch (theme) {
			case IZBA -> izba(room, variant);
			case WAGON -> wagon(room);
			case FISHER -> fisher(room);
			case BARRACK -> barrack(room);
			case FLAT -> flat(room, variant);
			case SHOP -> shop(room, variant);
			case CLUB -> club(room);
			case BOILER -> boiler(room);
			case DISPATCH -> dispatch(room);
			case GARAGE -> garage(room);
			case SCHOOL -> school(room, variant);
			case NURSERY -> nursery(room);
			case HOSPITAL -> hospital(room);
			case CINEMA -> cinema(room);
			case COUNCIL -> council(room);
			case CANTEEN -> canteen(room);
			case STATION -> station(room);
			case RADIO -> radio(room);
			case BUNKER -> bunker(room);
			case SAWMILL -> sawmill(room);
			case METEO -> meteo(room);
			case OFFICE -> office(room);
			case BATH -> bath(room);
			case POST -> post(room);
			case CHAPEL -> chapel(room);
			case PARLOR -> parlor(room);
			case STABLE -> stable(room);
			case RENTAL -> rental(room);
		}
		if (beds > 0) people(room);
	}

	/** Кружки и пальто: на одну больше, чем коек. Тихая странность - одна на дом. */
	private void people(Room room) {
		if (mugs > 0 && table(room, MugsBlock.of(mugs, 0))) mugs = 0;
		while (coats > 0 && (hang(room, Decor.COAT, 1) || hang(room, Decor.COAT, 2))) coats--;
		if (odd && once("odd")) {
			switch (r.nextInt(3)) {
				case 0 -> chair(room, true);
				case 1 -> {
					if (!table(room, Decor.DISHES)) once.remove("odd");
				}
				default -> coatAndBoots(room);
			}
		}
	}

	/** Пальто на крючке, а под ним сапоги */
	private void coatAndBoots(Room room) {
		for (var e : spots(room, 1, true)) {
			BlockPos c = e.getKey(), up = c.above();
			if (backing(up, e.getValue()) && free(up.getX(), up.getY(), up.getZ()) && free(c.getX(), c.getY(), c.getZ())) {
				put(up, turned(Decor.COAT.defaultBlockState(), e.getValue()));
				put(c, turned(StoryInit.BOOTS.defaultBlockState(), e.getValue()));
				return;
			}
		}
	}

	/**
	 * Деревенская изба: ель и тёмный дуб, 6 вариантов по зерну дома.
	 * Стол со стульями, лавка, буфет, полки с посудой, сундук, половик, шкаф в спальне, стол со скатертью.
	 */
	private void izba(Room room, int variant) {
		String wood = (variant % 2 == 0) ? villageWood : (villageWood.equals("spruce") ? "dark_oak" : "spruce");
		Block slab = wood.equals("spruce") ? Blocks.SPRUCE_SLAB : Blocks.DARK_OAK_SLAB;
		Block stairs = wood.equals("spruce") ? Blocks.SPRUCE_STAIRS : Blocks.DARK_OAK_STAIRS;
		String cloth = VILLAGE_COLORS[(houseStyle + variant) % VILLAGE_COLORS.length];

		lightRoom(room, true);
		if (once("carpet")) hang(room, two(Decor.CARPET, variant % 2), 1);
		if (once("calendar")) hang(room, Decor.CALENDAR, 1);

		// спальня или отдельная комната с кроватью: шкаф slaviki_home:spruce_wardrobe и тумбочка
		if (room.bed && !room.stove) {
			wardrobe(room, "spruce");
			nightstand(room, wood, "none", Decor.LAMP.defaultBlockState());
			floorItem(room, Blocks.CHEST, true);
			floorRug(room, VILLAGE_RUGS[variant % VILLAGE_RUGS.length], VILLAGE_RUGS[(variant + 2) % VILLAGE_RUGS.length]);
			if (variant % 2 == 0) deskWithChair(room, wood, "none", ModBlocks.books(NORTH, 2, variant + 1, Decor.BOOKS.defaultBlockState()));
			else floorItem(room, Decor.SUITCASE, true);
			hang(room, poster(variant % 2), 1);
			return;
		}

		// в однокомнатной избе шкаф ставим в самой комнате, если есть кровать
		if (room.bed && once("wardrobe")) wardrobe(room, "spruce");

		// 6 вариантов жилой/кухонной комнаты избы
		switch (variant) {
			case 0 -> {
				// застольная: буфет, стол со скатертью, лавка, половик
				buffet(room, wood);
				if (!clothTable(room, Decor.DISHES.defaultBlockState())) {
					tableWithChair(room, wood, cloth, slab, stairs, Decor.DISHES.defaultBlockState());
				}
				diningBench(room, wood, stairs);
				floorItem(room, Blocks.CHEST, true);
				floorRug(room, Blocks.RED_CARPET, Blocks.BROWN_CARPET);
			}
			case 1 -> {
				// горница: диван, стол со стулом и радиолой, полка с банками
				couch(room, wood, cloth, stairs);
				tableWithChair(room, wood, "none", slab, stairs, once("radio") ? Decor.RADIOLA.defaultBlockState() : Decor.LAMP.defaultBlockState());
				hang(room, Decor.JARS, 2);
				floorItem(room, Blocks.CHEST, true);
				floorRug(room, Blocks.BROWN_CARPET, Blocks.ORANGE_CARPET);
			}
			case 2 -> {
				// мастерская хозяйки: швейная машинка, буфет, лавка, сундук
				deskWithChair(room, wood, cloth, once("sew") ? Decor.SEWING.defaultBlockState() : Decor.LAMP.defaultBlockState());
				buffet(room, wood);
				diningBench(room, wood, stairs);
				floorItem(room, Blocks.CHEST, true);
				floorRug(room, Blocks.GREEN_CARPET, Blocks.BROWN_CARPET);
			}
			case 3 -> {
				// суровая изба: лавка, стол со скатертью, полки, дрова и канистра
				diningBench(room, wood, stairs);
				if (!clothTable(room, Decor.LAMP.defaultBlockState())) {
					tableWithChair(room, wood, "none", slab, stairs, Decor.LAMP.defaultBlockState());
				}
				tall(room, ModBlocks.drawer(wood, NORTH, 0, 1, 1, Blocks.BARREL.defaultBlockState()),
						ModBlocks.shelf(wood, NORTH, 0, 1, 2, Blocks.BOOKSHELF.defaultBlockState()));
				floorItem(room, Decor.CANISTER, true);
				floorRug(room, Blocks.GRAY_CARPET, Blocks.BROWN_CARPET);
			}
			case 4 -> {
				// читальня: письменный стол, шкафчик-сервант, стол с посудой, радиола
				deskWithChair(room, wood, "none", ModBlocks.books(NORTH, 3, houseStyle + 5, Decor.BOOKS.defaultBlockState()));
				buffet(room, wood);
				tableWithChair(room, wood, cloth, slab, stairs, ModBlocks.crockery("terracotta_crockery_combo", NORTH, Decor.DISHES.defaultBlockState()));
				if (once("radio")) nightstand(room, wood, "none", Decor.RADIOLA.defaultBlockState());
				floorRug(room, Blocks.RED_CARPET, Blocks.WHITE_CARPET);
			}
			default -> {
				// семейная изба: буфет, стол со стулом, лавка, сундук, стол со скатертью
				buffet(room, wood);
				tableWithChair(room, wood, cloth, slab, stairs, Decor.DISHES.defaultBlockState());
				diningBench(room, wood, stairs);
				clothTable(room, Decor.LAMP.defaultBlockState());
				floorItem(room, Blocks.CHEST, true);
				floorRug(room, Blocks.ORANGE_CARPET, Blocks.GRAY_CARPET);
			}
		}

		if (once("radio")) table(room, Decor.RADIOLA);
		if (once("sew") && variant % 3 == 0) table(room, Decor.SEWING);
		if (once("cloth") && variant % 2 == 1) clothTable(room, null);

		for (int i = 0; i < fill(room, 14); i++) {
			switch (r.nextInt(5)) {
				case 0 -> hang(room, Decor.JARS, 2);
				case 1 -> table(room, ModBlocks.books(NORTH, 2, i + variant, Decor.BOOKS.defaultBlockState()));
				case 2 -> hang(room, poster(r.nextInt(2)), 1);
				case 3 -> nightstand(room, wood, "none", ModBlocks.jamJar(NORTH, 2, Decor.DISHES.defaultBlockState()));
				default -> floorItem(room, Decor.MANDARINS, true);
			}
		}
		if (room.stove) {
			hang(room, Decor.JARS, 1);
			floorState(room, Parts.log(Blocks.SPRUCE_LOG, Axis.X), true);
		}
	}

	private void wagon(Room room) {
		lightRoom(room, true);
		hang(room, Decor.CALENDAR, 1);
		if (once("stove")) floorItem(room, FrostInit.STOVE, true);
		if (once("radio")) table(room, Decor.RADIOLA);
		tableWithChair(room, "spruce", "none", Blocks.SPRUCE_SLAB, Blocks.SPRUCE_STAIRS, Decor.DISHES.defaultBlockState());
		floorItem(room, Decor.SUITCASE, true);
		floorItem(room, Decor.CANISTER, true);
		for (int i = 0; i < fill(room, 14); i++) hang(room, r.nextBoolean() ? poster(1) : Decor.JARS.defaultBlockState(), 1 + r.nextInt(2));
	}

	private void fisher(Room room) {
		lightRoom(room, true);
		hideCrate(room);
		diningBench(room, "spruce", Blocks.SPRUCE_STAIRS);
		floorItem(room, Decor.CANISTER, true);
		floorItem(room, Blocks.BARREL, true);
		hang(room, Decor.JARS, 1);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
		if (once("radio")) table(room, Decor.RADIOLA);
		floorItem(room, Blocks.COBWEB, true);
		for (int i = 0; i < fill(room, 12); i++) {
			switch (r.nextInt(4)) {
				case 0 -> table(room, Decor.SCALES);
				case 1 -> floorItem(room, Decor.TYRE, true);
				case 2 -> hang(room, Decor.JARS, 2);
				default -> floorItem(room, Decor.SUITCASE, false);
			}
		}
	}

	/** Корпус лагеря: кружки и пальто тут расставляет сюжет, своих не добавляем */
	private void barrack(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		for (int i = 0; i < fill(room, 12); i++) {
			switch (r.nextInt(5)) {
				case 0 -> floorItem(room, Decor.SUITCASE, true);
				case 1 -> hang(room, poster(r.nextInt(3)), 1);
				case 2 -> nightstand(room, "birch", "none", Decor.BOOKS.defaultBlockState());
				case 3 -> floorItem(room, Blocks.BARREL, true);
				default -> hang(room, Decor.CALENDAR, 1);
			}
		}
		if (once("stove")) floorItem(room, FrostInit.STOVE, true);
		if (once("globe")) table(room, Decor.GLOBE);
	}

	/**
	 * Советская квартира: берёза и белое, 6 вариантов на тип комнаты по зерну дома.
	 * Посуду (MugsBlock) и пальто (COAT) не ставим: по ним в Census считают жильцов.
	 */
	private void flat(Room room, int variant) {
		String top = CITY_TOPS[(houseStyle + variant) % CITY_TOPS.length];
		String color = CITY_COLORS[(houseStyle + variant) % CITY_COLORS.length];

		// лестничная клетка: батарея, свет, плакат, без жилой мебели
		if (room.stairs && !room.bed && !room.stove) {
			lightRoom(room, true);
			radiators(room, 1);
			hang(room, poster(variant % 3), 1);
			hang(room, Decor.CALENDAR, 1);
			floorItem(room, Decor.CANISTER, true);
			return;
		}

		lightRoom(room, true);
		radiators(room, 2);

		// большая кухня заодно и гостиная (в двухэтажных и панельных домах)
		if (room.stove && room.cells.size() > 26) {
			flatLiving(room, variant, color);
		}
		if (room.stove) {
			flatKitchen(room, variant, top, color);
			if (room.bed) wardrobe(room, "birch");
		} else if (room.bed) {
			flatBedroom(room, variant, color);
		} else {
			flatLiving(room, variant, color);
		}
	}

	private void flatKitchen(Room room, int variant, String top, String color) {
		kitchenRow(room, "birch", top);
		floorItem(room, Decor.FRIDGE, true);
		switch (variant) {
			case 0 -> {
				tableWithChair(room, "birch", "white", Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, Decor.RADIOLA.defaultBlockState());
				hang(room, Decor.WALL_PHONE, 1);
				hang(room, Decor.JARS, 2);
			}
			case 1 -> {
				diningBench(room, "birch", Blocks.BIRCH_STAIRS);
				hang(room, Decor.JARS, 1);
				hang(room, Decor.CALENDAR, 1);
				nightstand(room, "birch", "white", Decor.LAMP.defaultBlockState());
			}
			case 2 -> {
				tableWithChair(room, "birch", color, Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, Decor.LAMP.defaultBlockState());
				hang(room, Decor.WALL_PHONE, 1);
				hang(room, Decor.JARS, 2);
			}
			case 3 -> {
				couch(room, "birch", color, Blocks.BIRCH_STAIRS);
				hang(room, Decor.JARS, 2);
				hang(room, Decor.CALENDAR, 1);
				table(room, Decor.RADIOLA);
			}
			case 4 -> {
				sideboard(room);
				hang(room, Decor.WALL_PHONE, 1);
				hang(room, Decor.JARS, 1);
				floorItem(room, Decor.BOTTLE_CRATE, true);
			}
			default -> {
				tableWithChair(room, "birch", "none", Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, Decor.RADIOLA.defaultBlockState());
				hang(room, Decor.JARS, 2);
				hang(room, Decor.CALENDAR, 1);
				hang(room, poster(variant % 3), 2);
			}
		}
	}

	private void flatBedroom(Room room, int variant, String color) {
		wardrobe(room, "birch");
		hang(room, two(Decor.CARPET, variant % 2), 1);
		switch (variant) {
			case 0 -> {
				nightstand(room, "birch", "white", Decor.LAMP.defaultBlockState());
				deskWithChair(room, "birch", "none", ModBlocks.books(NORTH, 2, variant + 1, Decor.BOOKS.defaultBlockState()));
				floorRug(room, CITY_RUGS[0], CITY_RUGS[1]);
			}
			case 1 -> {
				nightstand(room, "birch", color, Decor.RADIOLA.defaultBlockState());
				sideboard(room);
				floorItem(room, Decor.SUITCASE, true);
				floorRug(room, CITY_RUGS[2], CITY_RUGS[3]);
			}
			case 2 -> {
				deskWithChair(room, "birch", "white", Decor.SEWING.defaultBlockState());
				nightstand(room, "birch", "none", Decor.LAMP.defaultBlockState());
				hang(room, Decor.CALENDAR, 1);
				floorRug(room, CITY_RUGS[4], CITY_RUGS[2]);
			}
			case 3 -> {
				couch(room, "birch", color, Blocks.BIRCH_STAIRS);
				nightstand(room, "birch", "white", Decor.BOOKS.defaultBlockState());
				// трюмо: тумба и зеркало
				tall(room, ModBlocks.drawer("birch", NORTH, 0, 1, 1, Parts.barrel(UP)), Blocks.LIGHT_GRAY_STAINED_GLASS_PANE.defaultBlockState());
			}
			case 4 -> {
				deskWithChair(room, "birch", color, Decor.LAMP.defaultBlockState());
				tall(room, ModBlocks.shelf("birch", NORTH, 0, 1, 1, Blocks.BOOKSHELF.defaultBlockState()),
						ModBlocks.shelf("birch", NORTH, 0, 1, 2, Blocks.BOOKSHELF.defaultBlockState()));
				floorItem(room, Decor.SUITCASE, true);
				floorRug(room, CITY_RUGS[1], CITY_RUGS[5]);
			}
			default -> {
				nightstand(room, "birch", "white", Decor.LAMP.defaultBlockState());
				sideboard(room);
				hang(room, poster(variant % 3), 2);
				floorRug(room, CITY_RUGS[3], CITY_RUGS[2]);
			}
		}
	}

	private void flatLiving(Room room, int variant, String color) {
		sideboard(room);
		couch(room, "birch", color, Blocks.BIRCH_STAIRS);
		hang(room, two(Decor.CARPET, variant % 2), 1);
		switch (variant) {
			case 0 -> {
				nightstand(room, "birch", "white", Decor.TV.defaultBlockState());
				deskWithChair(room, "birch", "none", Decor.PHONE.defaultBlockState());
				floorRug(room, Blocks.RED_CARPET, Blocks.BROWN_CARPET);
			}
			case 1 -> {
				table(room, Decor.TV);
				deskWithChair(room, "birch", "white", Decor.LAMP.defaultBlockState());
				hang(room, Decor.WALL_PHONE, 1);
				floorRug(room, Blocks.BLUE_CARPET, Blocks.LIGHT_GRAY_CARPET);
			}
			case 2 -> {
				nightstand(room, "birch", color, Decor.RADIOLA.defaultBlockState());
				deskWithChair(room, "birch", "none", Decor.SEWING.defaultBlockState());
				hang(room, Decor.CALENDAR, 1);
				floorRug(room, Blocks.GREEN_CARPET, Blocks.BROWN_CARPET);
			}
			case 3 -> {
				table(room, Decor.TV);
				tableWithChair(room, "birch", "white", Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, ModBlocks.books(NORTH, 3, houseStyle + 2, Decor.BOOKS.defaultBlockState()));
				hang(room, Decor.WALL_PHONE, 1);
				floorRug(room, Blocks.CYAN_CARPET, Blocks.LIGHT_GRAY_CARPET);
			}
			case 4 -> {
				nightstand(room, "birch", "white", Decor.TV.defaultBlockState());
				deskWithChair(room, "birch", color, Decor.TYPEWRITER.defaultBlockState());
				floorItem(room, Decor.SUITCASE, true);
				floorRug(room, Blocks.RED_CARPET, Blocks.ORANGE_CARPET);
			}
			default -> {
				table(room, Decor.TV);
				deskWithChair(room, "birch", "none", Decor.PHONE.defaultBlockState());
				hang(room, Decor.CALENDAR, 1);
				floorRug(room, Blocks.BROWN_CARPET, Blocks.LIGHT_GRAY_CARPET);
			}
		}
		for (int i = 0; i < fill(room, 22); i++) hang(room, poster((variant + i) % 3), 2);
	}

	/** Магазин: витрины-холодильники, полки с крупами/консервами/хлебом, ящики с бутылками, ценники, ящик-укрытие */
	private void shop(Room room, int variant) {
		lightRoom(room, true);
		radiators(room, 2);
		hideCrate(room);
		if (once("register") && !hasBlock(room, Decor.REGISTER)) table(room, Decor.REGISTER);
		if (once("scales") && !hasBlock(room, Decor.SCALES)) table(room, Decor.SCALES);
		floorItem(room, Decor.FRIDGE_CASE, false);
		floorItem(room, Decor.BOTTLE_CRATE, true);
		floorItem(room, Decor.MANDARINS, true);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		Block[] shelves = {Decor.SHELF_GROATS, Decor.SHELF_CANS, Decor.SHELF_BREAD, Decor.JARS};
		for (int i = 0; i < fill(room, 6); i++) {
			hang(room, shelves[(variant + i) % shelves.length], 1);
			hang(room, shelves[(variant + i + 1) % shelves.length], 2);
		}
		hang(room, Decor.PRICE_TAG, 1);
		for (int i = 0; i < fill(room, 18); i++) {
			floorItem(room, i % 2 == 0 ? Decor.BOTTLE_CRATE : Decor.MANDARINS, true);
		}
		hang(room, Decor.CALENDAR, 2);
		hang(room, poster(0), 2);
	}

	private void club(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		if (once("piano") && !piano(room)) once.remove("piano");
		if (once("cloth")) clothTable(room, Decor.LAMP.defaultBlockState());
		hang(room, Decor.COAT_RACK, 1);
		if (room.y > 1) {
			pile(room, Decor.SUITCASE.defaultBlockState(), 1);
			for (int i = 0; i < 2; i++) tall(room, Blocks.RED_WOOL);
		}
		hang(room, poster(0), 1);
		hang(room, poster(0), 1);
		for (int i = 0; i < fill(room, 20); i++) {
			hang(room, poster(r.nextInt(3)), 2);
			chair(room, false);
			hang(room, Decor.COAT, 1);
		}
		if (once("radio")) table(room, Decor.RADIOLA);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
	}

	/** Два блока пианино рядом вдоль стены */
	private boolean piano(Room room) {
		for (var e : spots(room, 0, false)) {
			BlockPos a = e.getKey();
			Direction out = e.getValue();
			BlockPos b = a.relative(out.getCounterClockWise());
			if (!room.cells.contains(b) || !backing(b, out)) continue;
			if (!free(a.getX(), a.getY(), a.getZ()) || !free(b.getX(), b.getY(), b.getZ())) continue;
			int had = room.budget;
			room.budget = Math.max(room.budget, 2);
			if (!takeAll(room, List.of(a, b))) {
				room.budget = had;
				continue;
			}
			put(a, turned(two(Decor.PIANO, 0), out));
			put(b, turned(two(Decor.PIANO, 1), out));
			room.budget -= 2;
			return true;
		}
		return false;
	}

	private void boiler(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		locker(room);
		pipes(room, 3);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		for (int i = 0; i < fill(room, 14); i++) hang(room, two(Decor.VALVE, r.nextInt(2)), 1);
		pile(room, Blocks.COAL_BLOCK.defaultBlockState(), Math.min(4, fill(room, 12)));
		tall(room, Blocks.SPRUCE_FENCE.defaultBlockState(), Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
		floorItem(room, Decor.CANISTER, true);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
		if (once("tbl")) table(room, Decor.LAMP);
	}

	private void dispatch(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		if (kind.equals("site_dispatch")) locker(room);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		if (once("phone")) table(room, Decor.PHONE);
		if (once("type")) table(room, Decor.TYPEWRITER);
		if (once("map")) hang(room, StoryInit.CHART, 1);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		tall(room, StoryInit.CABINET);
		deskWithChair(room, "spruce", "none", Decor.LAMP.defaultBlockState());
		for (int i = 0; i < fill(room, 14); i++) table(room, Decor.BOOKS);
		floorItem(room, Decor.CANISTER, true);
	}

	private void garage(Room room) {
		lightRoom(room, true);
		locker(room);
		hideCrate(room);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		for (int i = 0; i < fill(room, 18); i++) floorItem(room, Decor.TYRE, true);
		for (int i = 0; i < fill(room, 24); i++) floorItem(room, Decor.CANISTER, true);
		floorItem(room, Blocks.SMITHING_TABLE, false);
		floorItem(room, Blocks.CRAFTING_TABLE, false);
		floorItem(room, Blocks.ANVIL, true);
		for (int i = 0; i < fill(room, 24); i++) {
			tall(room, Blocks.CHAIN.defaultBlockState(), Blocks.CHAIN.defaultBlockState());
			hang(room, two(Decor.VALVE, 1), 2);
		}
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(1), 2);
		pipes(room, 1);
	}

	/** Школа: доска, парты, вешалка, батареи под окнами, шкафчики-укрытия, учительский стол */
	private void school(Room room, int variant) {
		lightRoom(room, true);
		radiators(room, 3);
		locker(room);
		hang(room, Decor.COAT_RACK, 1);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		String wood = kind.equals("city_school") ? "birch" : "spruce";
		if (once("globe")) deskWithChair(room, wood, "none", Decor.GLOBE.defaultBlockState());
		for (int i = 0; i < fill(room, 10); i++) {
			switch ((variant + i) % 5) {
				case 0 -> hang(room, poster((variant + i) % 3), 1);
				case 1 -> table(room, ModBlocks.books(NORTH, 3, variant + i + 1, Decor.BOOKS.defaultBlockState()));
				case 2 -> hang(room, Decor.COAT_RACK, 1);
				case 3 -> floorItem(room, Decor.SUITCASE, true);
				default -> hang(room, Decor.CALENDAR, 1);
			}
		}
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
		tall(room, ModBlocks.shelf(wood, NORTH, 0, 1, 1, Blocks.BOOKSHELF.defaultBlockState()),
				ModBlocks.shelf(wood, NORTH, 0, 1, 2, Blocks.BOOKSHELF.defaultBlockState()));
	}

	private void nursery(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		hang(room, Decor.COAT_RACK, 1);
		hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
		hang(room, Decor.CALENDAR, 1);
		for (int i = 0; i < fill(room, 10); i++) {
			switch (r.nextInt(5)) {
				case 0 -> hang(room, poster(r.nextInt(3)), 1);
				case 1 -> floorState(room, Blocks.YELLOW_WOOL.defaultBlockState(), true);
				case 2 -> table(room, Decor.BOOKS);
				case 3 -> floorItem(room, Blocks.CAULDRON, true);
				default -> floorItem(room, Decor.SUITCASE, true);
			}
		}
		if (once("globe")) table(room, Decor.GLOBE);
	}

	private void hospital(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		for (int i = 0; i < fill(room, 30); i++) {
			floorItem(room, Decor.DRIP, false);
			tall(room, Blocks.WHITE_STAINED_GLASS_PANE);
		}
		for (int i = 0; i < fill(room, 36); i++) hang(room, Decor.JARS, 1 + r.nextInt(2));
		nightstand(room, "birch", "white", r.nextBoolean() ? Decor.SCALES.defaultBlockState() : Decor.PHONE.defaultBlockState());
		hang(room, Decor.CALENDAR, 1);
	}

	private void cinema(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		for (int i = 0; i < fill(room, 10); i++) hang(room, poster(r.nextBoolean() ? 1 : 2), 1 + r.nextInt(2));
		if (once("bar")) {
			floorItem(room, Decor.FRIDGE_CASE, false);
			table(room, Decor.SCALES);
			table(room, Decor.DISHES);
			floorItem(room, Decor.MANDARINS, true);
			floorItem(room, Decor.BOTTLE_CRATE, true);
			table(room, Decor.REGISTER);
			hang(room, Decor.SHELF_CANS, 1);
		}
		floorItem(room, Decor.SUITCASE, true);
	}

	private void council(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		for (int i = 0; i < fill(room, 36); i++) tall(room, StoryInit.CABINET);
		for (int i = 0; i < fill(room, 50); i++) {
			deskWithChair(room, "birch", "none", r.nextBoolean() ? Decor.TYPEWRITER.defaultBlockState() : Decor.PHONE.defaultBlockState());
			table(room, Decor.BOOKS);
		}
		hang(room, poster(3), 2);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		floorItem(room, Decor.SUITCASE, true);
	}

	private void canteen(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		for (int i = 0; i < fill(room, 24); i++) tableWithChair(room, "birch", "white", Blocks.BIRCH_SLAB, Blocks.BIRCH_STAIRS, Decor.DISHES.defaultBlockState());
		for (int i = 0; i < fill(room, 28); i++) hang(room, i % 2 == 0 ? Decor.SHELF_BREAD : Decor.JARS, 1 + r.nextInt(2));
		floorItem(room, Decor.FRIDGE, true);
		floorItem(room, Decor.FRIDGE_CASE, false);
		floorItem(room, Decor.MANDARINS, false);
		table(room, Decor.SCALES);
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(0), 2);
	}

	private void station(Room room) {
		lightRoom(room, true);
		radiators(room, 2);
		locker(room);
		bench(room, Math.min(3, fill(room, 14)));
		for (int i = 0; i < fill(room, 14); i++) floorItem(room, Decor.SUITCASE, true);
		hang(room, StoryInit.CHART, 1);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		for (int i = 0; i < fill(room, 20); i++) hang(room, poster(r.nextInt(3)), 2);
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
	}

	private void radio(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		for (int i = 0; i < fill(room, 12); i++) tall(room, Blocks.NOTE_BLOCK.defaultBlockState(), Blocks.OBSERVER.defaultBlockState());
		table(room, Decor.RADIOLA);
		table(room, Decor.RADIOLA);
		table(room, Decor.TYPEWRITER);
		table(room, Decor.PHONE);
		hang(room, Decor.CALENDAR, 1);
		pipes(room, 1);
		floorItem(room, Decor.SUITCASE, true);
	}

	private void bunker(Room room) {
		lightRoom(room, true);
		hideCrate(room);
		pipes(room, 3);
		for (int i = 0; i < fill(room, 14); i++) hang(room, two(Decor.VALVE, r.nextInt(2)), 1);
		for (int i = 0; i < fill(room, 12); i++) {
			hang(room, i % 2 == 0 ? Decor.SHELF_CANS : Decor.JARS, 1 + r.nextInt(2));
			floorItem(room, Decor.CANISTER, true);
		}
		if (once("wphone")) hang(room, Decor.WALL_PHONE, 1);
		floorItem(room, Decor.SUITCASE, true);
		tall(room, Blocks.BARREL);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
	}

	private void sawmill(Room room) {
		lightRoom(room, true);
		hideCrate(room);
		pile(room, Parts.log(Blocks.SPRUCE_LOG, Axis.X), Math.min(6, fill(room, 10)));
		floorItem(room, Decor.TYRE, true);
		floorItem(room, Decor.CANISTER, true);
		floorItem(room, Blocks.GRINDSTONE, false);
		for (int i = 0; i < fill(room, 48); i++) {
			tall(room, Blocks.CHAIN.defaultBlockState(), Blocks.CHAIN.defaultBlockState());
			hang(room, two(Decor.VALVE, r.nextInt(2)), 1);
		}
		hang(room, Decor.CALENDAR, 1);
	}

	private void meteo(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		if (once("globe")) table(room, Decor.GLOBE);
		if (once("therm")) hang(room, FrostInit.THERMOMETER, 1);
		deskWithChair(room, "spruce", "none", Decor.TYPEWRITER.defaultBlockState());
		table(room, Decor.PHONE);
		table(room, Decor.LAMP);
		tall(room, Blocks.BOOKSHELF);
		for (int i = 0; i < fill(room, 14); i++) table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
		hang(room, StoryInit.CHART, 1);
		floorItem(room, Decor.SUITCASE, true);
	}

	private void office(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		tall(room, StoryInit.CABINET);
		tall(room, StoryInit.CABINET);
		deskWithChair(room, "spruce", "none", Decor.TYPEWRITER.defaultBlockState());
		table(room, Decor.PHONE);
		table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(3), 2);
	}

	/** Кружки в бане - часть дела, своих не ставим */
	private void bath(Room room) {
		lightRoom(room, true);
		diningBench(room, "spruce", Blocks.SPRUCE_STAIRS);
		hang(room, Decor.COAT, 1);
		hang(room, Decor.COAT, 1);
		floorItem(room, Blocks.BARREL, true);
		floorItem(room, Blocks.CAULDRON, false);
		hang(room, Decor.JARS, 2);
		hang(room, Decor.CALENDAR, 1);
		floorState(room, Blocks.HAY_BLOCK.defaultBlockState(), true);
	}

	private void post(Room room) {
		lightRoom(room, true);
		radiators(room, 1);
		hideCrate(room);
		for (int i = 0; i < fill(room, 10); i++) floorItem(room, Decor.SUITCASE, true);
		table(room, Decor.SCALES);
		deskWithChair(room, "birch", "none", Decor.TYPEWRITER.defaultBlockState());
		table(room, Decor.PHONE);
		hang(room, Decor.CALENDAR, 1);
		for (int i = 0; i < fill(room, 20); i++) hang(room, poster(r.nextInt(3)), 2);
		for (int i = 0; i < fill(room, 24); i++) tall(room, Blocks.BARREL);
	}

	private void chapel(Room room) {
		for (int i = 0; i < fill(room, 12); i++) table(room, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + r.nextInt(3)));
		table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
	}

	private void parlor(Room room) {
		lightRoom(room, true);
		if (once("piano")) piano(room);
		couch(room, "dark_oak", "red", Blocks.DARK_OAK_STAIRS);
		if (once("radio")) table(room, Decor.RADIOLA);
		for (int i = 0; i < fill(room, 14); i++) {
			switch (r.nextInt(6)) {
				case 0 -> floorItem(room, Decor.MANDARINS, true);
				case 1 -> hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
				case 2 -> hang(room, poster(0), 2);
				case 3 -> table(room, Decor.LAMP);
				case 4 -> table(room, Decor.DISHES);
				default -> tall(room, Blocks.BOOKSHELF);
			}
		}
		if (once("globe")) table(room, Decor.GLOBE);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
	}

	private void stable(Room room) {
		lightRoom(room, true);
		hideCrate(room);
		pile(room, Blocks.HAY_BLOCK.defaultBlockState(), Math.min(4, fill(room, 12)));
		for (int i = 0; i < fill(room, 20); i++) {
			floorItem(room, Decor.MANDARINS, true);
			floorItem(room, Decor.SUITCASE, true);
			hang(room, Decor.JARS, 1);
		}
		floorItem(room, Blocks.BARREL, true);
		hang(room, Decor.CALENDAR, 1);
	}

	private void rental(Room room) {
		lightRoom(room, true);
		for (int i = 0; i < fill(room, 10); i++) {
			tall(room, Blocks.SPRUCE_FENCE.defaultBlockState(), Blocks.SPRUCE_FENCE.defaultBlockState());
			floorItem(room, Decor.SUITCASE, true);
		}
		table(room, Decor.REGISTER);
		hang(room, poster(1), 1);
		hang(room, Decor.CALENDAR, 1);
		floorItem(room, Decor.TYRE, true);
	}
}
