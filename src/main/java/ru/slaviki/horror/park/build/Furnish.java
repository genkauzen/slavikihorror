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
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ButtonBlock;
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
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import ru.slaviki.horror.frost.FrostInit;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Parts;
import ru.slaviki.horror.story.build.Plan;

import static net.minecraft.core.Direction.*;

/**
 * Слой обстановки поверх готового чертежа: находит комнаты и ставит вещи только в пустые клетки (p.add).
 * Не занимает клетки сюжета ({@link Reserved}), метки с клеткой вокруг, проход перед дверями и у лестниц;
 * каждую вещь на полу проверяет, не отрезала ли она часть комнаты. Всё зависит только от зерна чертежа. Свет не добавляется.
 */
public final class Furnish {
	private enum Theme {
		IZBA, BARRACK, FLAT, SHOP, CLUB, BOILER, DISPATCH, GARAGE, SCHOOL, NURSERY, HOSPITAL, CINEMA, COUNCIL, CANTEEN,
		STATION, RADIO, BUNKER, SAWMILL, METEO, OFFICE, BATH, FISHER, POST, CHAPEL, WAGON, PARLOR, STABLE, RENTAL
	}

	private static final Map<String, Theme> THEMES = new HashMap<>();
	/** Здесь живут: вещей, которыми пользуются люди, на одну больше, чем коек */
	private static final Set<String> HOMES = new HashSet<>();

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
	/** Сюда ничего не ставим: сюжет, метки, двери, лестницы, подход к печи */
	private final Set<Long> keep = new HashSet<>();
	/** Наши вещи: спиной к ним не прислоняемся */
	private final Set<Long> placed = new HashSet<>();
	private final Set<String> once = new HashSet<>();
	private int beds, coats, mugs;
	private boolean odd;

	private Furnish(Plan p, Theme theme) {
		this.p = p;
		this.theme = theme;
		this.r = RandomSource.create(p.random.nextLong());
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
		Furnish f = new Furnish(p, theme);
		f.guard(kind);
		List<Room> rooms = f.rooms();
		if (HOMES.contains(kind)) {
			f.beds = (int) p.blocks.values().stream().filter(s -> s.getBlock() instanceof BedBlock && s.getValue(BedBlock.PART) == BedPart.HEAD).count();
			f.coats = f.beds == 0 ? 0 : f.beds + 1;
			f.mugs = f.beds == 0 ? 0 : Math.min(MugsBlock.MOST, f.beds + 1);
			f.odd = f.r.nextInt(5) == 0;
		}
		if (theme == Theme.CLUB) {
			rooms.sort((a, b) -> b.y - a.y);
		}
		for (Room room : rooms) {
			f.furnish(room);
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
		// проём без двери: перед ним и за ним пусто
		for (long at : p.blocks.keySet()) {
			BlockPos up = BlockPos.of(at);
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) gap(up.getX() + x, up.getY(), up.getZ() + z);
		}
		p.blocks.long2ObjectEntrySet().forEach(e -> {
			BlockPos pos = BlockPos.of(e.getLongKey());
			BlockState s = e.getValue();
			Block block = s.getBlock();
			if (block instanceof DoorBlock || block instanceof FenceGateBlock) {
				Direction d = s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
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
		return s.isAir() || s.getBlock() instanceof CarpetBlock || s.getBlock() instanceof DoorBlock || s.is(StoryInit.BOOTS);
	}

	private boolean walkable(int x, int y, int z) {
		BlockState head = at(x, y + 1, z);
		return open(x, y, z) && (head.isAir() || head.getBlock() instanceof DoorBlock) && floor(x, y, z);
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
			for (List<BlockPos> part : parts(level, true)) {
				// чердаки и пустоты без входа не обставляем
				if (part.stream().noneMatch(this::entrance)) continue;
				Set<Long> walk = new HashSet<>();
				part.forEach(c -> walk.add(c.asLong()));
				Set<Long> plain = new HashSet<>(walk);
				plain.removeIf(at -> at(BlockPos.getX(at), BlockPos.getY(at), BlockPos.getZ(at)).getBlock() instanceof DoorBlock);
				Set<Long> outdoor = porches(minX, maxX, y, minZ, maxZ);
				for (List<BlockPos> cells : parts(plain, false)) {
					Room room = new Room();
					room.y = y;
					room.walk = walk;
					for (BlockPos c : cells) {
						if (!outdoor.contains(c.asLong()) && inside(c.getX(), y, c.getZ())) room.cells.add(c);
					}
					if (room.cells.size() < 4) continue;
					room.budget = Math.max(1, room.cells.size() / 4);
					for (BlockPos c : room.cells) {
						for (Direction d : Direction.Plane.HORIZONTAL) {
							Block b = at(c.getX() + d.getStepX(), y, c.getZ() + d.getStepZ()).getBlock();
							room.bed |= b instanceof BedBlock;
							room.stove |= b instanceof FurnaceBlock;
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
	private static List<List<BlockPos>> parts(Set<Long> cells, boolean keepSmall) {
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

	/** Убрать клетку из прохода, если все её соседи останутся связаны между собой */
	private boolean take(Room room, BlockPos c) {
		List<BlockPos> next = new ArrayList<>();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (room.walk.contains(c.relative(d).asLong())) next.add(c.relative(d));
		}
		if (next.isEmpty()) return false;
		room.walk.remove(c.asLong());
		Set<Long> seen = new HashSet<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(next.get(0)));
		seen.add(next.get(0).asLong());
		int found = 1;
		while (!queue.isEmpty() && found < next.size()) {
			BlockPos a = queue.poll();
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos b = a.relative(d);
				if (room.walk.contains(b.asLong()) && seen.add(b.asLong())) {
					if (next.contains(b)) found++;
					queue.add(b);
				}
			}
		}
		if (found < next.size()) {
			room.walk.add(c.asLong());
			return false;
		}
		return true;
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

	// ---------- как ставить ----------

	/** Вещь на полу у стены */
	private boolean floorItem(Room room, Block block, boolean corner) {
		return floorState(room, block.defaultBlockState(), corner);
	}

	private boolean floorState(Room room, BlockState state, boolean corner) {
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
		return state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
				? state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, out) : state;
	}

	/** В два блока: шкафы, стеллажи, ширмы */
	private boolean tall(Room room, BlockState bottom, BlockState top) {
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

	/** Стол у стены (полублок или бочка) и на нём то, что дано */
	private boolean table(Room room, BlockState top) {
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			if (onFloor(room, c, 2)) {
				put(c, r.nextInt(3) == 0 ? Parts.barrel(UP) : Parts.slab(Blocks.SPRUCE_SLAB, true));
				put(c.above(), turned(top, e.getValue()));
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

	/** Труба под потолком вдоль одной из стен, с коленом в углу */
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
		for (var e : spots(room, 0, false)) {
			BlockPos c = e.getKey();
			if (onFloor(room, c, 1)) {
				// ступень стоит спинкой в сторону facing; лицом к стене - спинка от неё
				put(c, Parts.stair(Blocks.OAK_STAIRS, faceWall ? e.getValue() : e.getValue().getOpposite()));
				room.budget--;
				return;
			}
		}
	}

	private void bench(Room room, int n) {
		for (int i = 0; i < n; i++) {
			for (var e : spots(room, 0, false)) {
				BlockPos c = e.getKey();
				if (onFloor(room, c, 1)) {
					put(c, Parts.stair(Blocks.SPRUCE_STAIRS, e.getValue().getOpposite()));
					room.budget--;
					break;
				}
			}
		}
	}

	// ---------- темы ----------

	private boolean once(String what) {
		return once.add(what);
	}

	/** Сколько раз повторять мелочь в этой комнате */
	private static int fill(Room room, int per) {
		return Math.max(1, room.cells.size() / per);
	}

	private void furnish(Room room) {
		if (beds > 0 && theme == Theme.WAGON) people(room);
		switch (theme) {
			case IZBA -> izba(room);
			case WAGON -> wagon(room);
			case FISHER -> fisher(room);
			case BARRACK -> barrack(room);
			case FLAT -> flat(room);
			case SHOP -> shop(room);
			case CLUB -> club(room);
			case BOILER -> boiler(room);
			case DISPATCH -> dispatch(room);
			case GARAGE -> garage(room);
			case SCHOOL -> school(room);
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

	private void izba(Room room) {
		if (once("carpet")) hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
		if (once("calendar")) hang(room, Decor.CALENDAR, 1);
		if (once("radio")) table(room, Decor.RADIOLA);
		table(room, r.nextBoolean() ? Decor.DISHES : Decor.LAMP);
		if (once("sew") && r.nextBoolean()) table(room, Decor.SEWING);
		floorItem(room, r.nextBoolean() ? Decor.SUITCASE : Decor.CANISTER, true);
		for (int i = 0; i < fill(room, 14); i++) {
			switch (r.nextInt(5)) {
				case 0 -> hang(room, Decor.JARS, 2);
				case 1 -> table(room, Decor.BOOKS);
				case 2 -> hang(room, poster(r.nextInt(2)), 1);
				case 3 -> tall(room, Blocks.BOOKSHELF);
				default -> floorItem(room, Decor.MANDARINS, true);
			}
		}
		if (room.stove) {
			hang(room, Decor.JARS, 1);
			floorState(room, Parts.log(Blocks.SPRUCE_LOG, Axis.X), true);
		}
	}

	private void wagon(Room room) {
		hang(room, Decor.CALENDAR, 1);
		if (once("stove")) floorItem(room, FrostInit.STOVE, true);
		if (once("radio")) table(room, Decor.RADIOLA);
		table(room, Decor.DISHES);
		floorItem(room, Decor.SUITCASE, true);
		floorItem(room, Decor.CANISTER, true);
		for (int i = 0; i < fill(room, 14); i++) hang(room, r.nextBoolean() ? poster(1) : Decor.JARS.defaultBlockState(), 1 + r.nextInt(2));
	}

	private void fisher(Room room) {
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
		for (int i = 0; i < fill(room, 12); i++) {
			switch (r.nextInt(5)) {
				case 0 -> floorItem(room, Decor.SUITCASE, true);
				case 1 -> hang(room, poster(r.nextInt(3)), 1);
				case 2 -> table(room, Decor.BOOKS);
				case 3 -> floorItem(room, Blocks.BARREL, true);
				default -> hang(room, Decor.CALENDAR, 1);
			}
		}
		if (once("stove")) floorItem(room, FrostInit.STOVE, true);
		if (once("globe")) table(room, Decor.GLOBE);
	}

	/** Советская квартира: спальня, кухня или комната со стенкой. Посуду и пальто не трогаем: по ним считают жильцов */
	private void flat(Room room) {
		// на лестничной клетке мебель не держат
		if (room.stairs && !room.bed && !room.stove) {
			hang(room, poster(r.nextInt(3)), 1);
			hang(room, Decor.CALENDAR, 1);
			floorItem(room, Decor.CANISTER, true);
			return;
		}
		// большая кухня заодно и гостиная
		if (room.stove && room.cells.size() > 30) {
			table(room, Decor.TV);
			tall(room, Blocks.BOOKSHELF);
			hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
			hang(room, poster(r.nextInt(3)), 2);
			table(room, r.nextBoolean() ? Decor.PHONE : Decor.SEWING);
			floorItem(room, Decor.SUITCASE, true);
		}
		if (room.stove) {
			floorItem(room, Decor.FRIDGE, true);
			hang(room, Decor.JARS, 2);
			hang(room, Decor.JARS, 1);
			hang(room, Decor.CALENDAR, 1);
			table(room, Decor.RADIOLA);
		} else if (room.bed) {
			hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
			table(room, r.nextBoolean() ? Decor.LAMP : Decor.BOOKS);
			tall(room, Blocks.BOOKSHELF);
			floorItem(room, Decor.SUITCASE, true);
			// трюмо: тумба и узкое стекло над ней
			tall(room, Parts.barrel(UP), Blocks.LIGHT_GRAY_STAINED_GLASS_PANE.defaultBlockState());
		} else {
			table(room, Decor.TV);
			tall(room, Blocks.BOOKSHELF);
			tall(room, Blocks.BOOKSHELF);
			hang(room, two(Decor.CARPET, r.nextInt(2)), 1);
			table(room, r.nextBoolean() ? Decor.PHONE : Decor.SEWING);
			hang(room, Decor.CALENDAR, 1);
			for (int i = 0; i < fill(room, 20); i++) hang(room, poster(r.nextInt(3)), 2);
		}
	}

	private void shop(Room room) {
		if (once("register")) table(room, Decor.REGISTER);
		if (once("scales")) table(room, Decor.SCALES);
		floorItem(room, Decor.MANDARINS, true);
		floorItem(room, Decor.MANDARINS, false);
		for (int i = 0; i < fill(room, 6); i++) {
			hang(room, Decor.JARS, 1);
			hang(room, Decor.JARS, 2);
		}
		for (int i = 0; i < fill(room, 20); i++) {
			tall(room, Blocks.BARREL);
			floorItem(room, Decor.SUITCASE, true);
		}
		hang(room, Decor.CALENDAR, 2);
		hang(room, poster(0), 2);
	}

	private void club(Room room) {
		if (once("piano") && !piano(room)) once.remove("piano");
		if (room.y > 1) {
			pile(room, Decor.SUITCASE.defaultBlockState(), 1);
			for (int i = 0; i < 2; i++) tall(room, Blocks.RED_WOOL);
		}
		// стенгазета: два плаката рядом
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
			int had = room.budget;
			room.budget = Math.max(room.budget, 2);
			if (!onFloor(room, a, 1)) {
				room.budget = had;
				continue;
			}
			if (!onFloor(room, b, 1)) {
				room.walk.add(a.asLong());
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
		pipes(room, 3);
		for (int i = 0; i < fill(room, 14); i++) hang(room, two(Decor.VALVE, r.nextInt(2)), 1);
		pile(room, Blocks.COAL_BLOCK.defaultBlockState(), Math.min(4, fill(room, 12)));
		// лопата: черенок из ограды и каска на бочке
		tall(room, Blocks.SPRUCE_FENCE.defaultBlockState(), Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState());
		floorItem(room, Decor.CANISTER, true);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
		if (once("tbl")) table(room, Decor.LAMP);
	}

	private void dispatch(Room room) {
		if (once("phone")) table(room, Decor.PHONE);
		if (once("type")) table(room, Decor.TYPEWRITER);
		if (once("map")) hang(room, StoryInit.CHART, 1);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		tall(room, StoryInit.CABINET);
		table(room, Decor.LAMP);
		for (int i = 0; i < fill(room, 14); i++) table(room, Decor.BOOKS);
		floorItem(room, Decor.CANISTER, true);
	}

	private void garage(Room room) {
		for (int i = 0; i < fill(room, 18); i++) floorItem(room, Decor.TYRE, true);
		for (int i = 0; i < fill(room, 24); i++) floorItem(room, Decor.CANISTER, true);
		floorItem(room, Blocks.SMITHING_TABLE, false);
		floorItem(room, Blocks.CRAFTING_TABLE, false);
		floorItem(room, Blocks.ANVIL, true);
		for (int i = 0; i < fill(room, 24); i++) {
			// цепь свисает у стены
			tall(room, Blocks.CHAIN.defaultBlockState(), Blocks.CHAIN.defaultBlockState());
			hang(room, two(Decor.VALVE, 1), 2);
		}
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(1), 2);
		pipes(room, 1);
	}

	private void school(Room room) {
		if (once("globe")) table(room, Decor.GLOBE);
		for (int i = 0; i < fill(room, 10); i++) {
			switch (r.nextInt(4)) {
				case 0 -> hang(room, poster(r.nextInt(3)), 1);
				case 1 -> table(room, Decor.BOOKS);
				case 2 -> hang(room, Decor.COAT, 1);
				default -> floorItem(room, Decor.SUITCASE, true);
			}
		}
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
		tall(room, Blocks.BOOKSHELF);
	}

	private void nursery(Room room) {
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
		for (int i = 0; i < fill(room, 30); i++) {
			floorItem(room, Decor.DRIP, false);
			// ширма: решётка с занавеской
			tall(room, Blocks.WHITE_STAINED_GLASS_PANE);
		}
		for (int i = 0; i < fill(room, 36); i++) hang(room, Decor.JARS, 1 + r.nextInt(2));
		table(room, r.nextBoolean() ? Decor.SCALES : Decor.PHONE);
		hang(room, Decor.CALENDAR, 1);
	}

	private void cinema(Room room) {
		for (int i = 0; i < fill(room, 10); i++) hang(room, poster(r.nextBoolean() ? 1 : 2), 1 + r.nextInt(2));
		if (once("bar")) {
			table(room, Decor.SCALES);
			table(room, Decor.DISHES);
			floorItem(room, Decor.MANDARINS, true);
			table(room, Decor.REGISTER);
			hang(room, Decor.JARS, 1);
		}
		floorItem(room, Decor.SUITCASE, true);
	}

	private void council(Room room) {
		for (int i = 0; i < fill(room, 36); i++) tall(room, StoryInit.CABINET);
		for (int i = 0; i < fill(room, 50); i++) {
			table(room, r.nextBoolean() ? Decor.TYPEWRITER : Decor.PHONE);
			table(room, Decor.BOOKS);
		}
		// портрет без лица
		hang(room, poster(3), 2);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		floorItem(room, Decor.SUITCASE, true);
	}

	private void canteen(Room room) {
		for (int i = 0; i < fill(room, 24); i++) table(room, Decor.DISHES);
		for (int i = 0; i < fill(room, 28); i++) hang(room, Decor.JARS, 1 + r.nextInt(2));
		floorItem(room, Decor.FRIDGE, true);
		floorItem(room, Decor.MANDARINS, false);
		table(room, Decor.SCALES);
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(0), 2);
		for (int i = 0; i < fill(room, 30); i++) chair(room, false);
	}

	private void station(Room room) {
		bench(room, Math.min(4, fill(room, 10)));
		for (int i = 0; i < fill(room, 14); i++) floorItem(room, Decor.SUITCASE, true);
		// расписание
		hang(room, StoryInit.CHART, 1);
		if (once("clock")) hang(room, StoryInit.CLOCK, 2);
		hang(room, Decor.CALENDAR, 1);
		for (int i = 0; i < fill(room, 20); i++) hang(room, poster(r.nextInt(3)), 2);
		if (once("phone")) table(room, Decor.PHONE);
	}

	private void radio(Room room) {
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
		pipes(room, 3);
		for (int i = 0; i < fill(room, 14); i++) hang(room, two(Decor.VALVE, r.nextInt(2)), 1);
		for (int i = 0; i < fill(room, 12); i++) {
			hang(room, Decor.JARS, 1 + r.nextInt(2));
			floorItem(room, Decor.CANISTER, true);
		}
		if (once("phone")) table(room, Decor.PHONE);
		floorItem(room, Decor.SUITCASE, true);
		tall(room, Blocks.BARREL);
		if (once("cal")) hang(room, Decor.CALENDAR, 1);
	}

	private void sawmill(Room room) {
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
		if (once("globe")) table(room, Decor.GLOBE);
		if (once("therm")) hang(room, FrostInit.THERMOMETER, 1);
		table(room, Decor.PHONE);
		table(room, Decor.TYPEWRITER);
		table(room, Decor.LAMP);
		tall(room, Blocks.BOOKSHELF);
		for (int i = 0; i < fill(room, 14); i++) table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
		hang(room, StoryInit.CHART, 1);
		floorItem(room, Decor.SUITCASE, true);
	}

	private void office(Room room) {
		tall(room, StoryInit.CABINET);
		tall(room, StoryInit.CABINET);
		table(room, Decor.TYPEWRITER);
		table(room, Decor.PHONE);
		table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
		hang(room, poster(3), 2);
	}

	/** Кружки в бане - часть дела, своих не ставим */
	private void bath(Room room) {
		hang(room, Decor.COAT, 1);
		hang(room, Decor.COAT, 1);
		floorItem(room, Blocks.BARREL, true);
		floorItem(room, Blocks.CAULDRON, false);
		hang(room, Decor.JARS, 2);
		hang(room, Decor.CALENDAR, 1);
		floorState(room, Blocks.HAY_BLOCK.defaultBlockState(), true);
	}

	private void post(Room room) {
		for (int i = 0; i < fill(room, 10); i++) floorItem(room, Decor.SUITCASE, true);
		table(room, Decor.SCALES);
		table(room, Decor.TYPEWRITER);
		table(room, Decor.PHONE);
		hang(room, Decor.CALENDAR, 1);
		for (int i = 0; i < fill(room, 20); i++) hang(room, poster(r.nextInt(3)), 2);
		for (int i = 0; i < fill(room, 24); i++) tall(room, Blocks.BARREL);
	}

	private void chapel(Room room) {
		for (int i = 0; i < fill(room, 12); i++) table(room, Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, 1 + r.nextInt(3)));
		table(room, Decor.BOOKS);
		hang(room, Decor.CALENDAR, 1);
	}

	private void parlor(Room room) {
		if (once("piano")) piano(room);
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
