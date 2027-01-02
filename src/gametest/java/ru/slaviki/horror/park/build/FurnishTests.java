package ru.slaviki.horror.park.build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.build.Plan;

/**
 * Автотест интерьеров 2.1: каждый дом собирается с модами (Handcrafted, slaviki_hide, slaviki_home) и без них,
 * проход от двери до всех комнат свободен, составные блоки собраны правильно, метки сюжета целы.
 */
public final class FurnishTests implements FabricGameTest {
	private static final String BATCH = "slaviki_park_furnish";

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = BATCH)
	public void everyBuildingBuildsWithAndWithoutMods(GameTestHelper test) {
		List<String> errors = runAll();
		test.assertTrue(errors.isEmpty(), String.join("\n", errors.subList(0, Math.min(errors.size(), 15))));
		test.succeed();
	}

	/** Автономный запуск без Gradle/игры: проверяет все постройки с макетами Handcrafted/slaviki_hide и без них */
	public static void main(String[] args) throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		unfreezeRegistries();
		Decor.TV.defaultBlockState();
		StoryInit.GARLAND.defaultBlockState();
		ru.slaviki.horror.home.HomeInit.MUD.defaultBlockState();
		ru.slaviki.horror.frost.FrostInit.STOVE.defaultBlockState();
		ru.slaviki.horror.ride.Pumps.BLOCK.defaultBlockState();
		Map<String, Block> mocks = createMockBlocks();
		List<Kit> kits = List.of(new VillageKit(), new CityKit(), new SiteKit(), new FarmKit());
		List<String> errors = runChecks(kits, mocks);
		if (!errors.isEmpty()) {
			System.err.println("ОШИБКИ АВТОТЕСТА (" + errors.size() + "):");
			errors.stream().limit(40).forEach(System.err::println);
			System.exit(1);
		}
		System.out.println("OK: все постройки (" + kits.stream().mapToInt(k -> k.draws().size()).sum()
				+ " чертежей) проверены с модами и без, проходы свободны, метки сюжета целы.");
	}

	private static void unfreezeRegistries() throws Exception {
		var frozen = net.minecraft.core.MappedRegistry.class.getDeclaredField("frozen");
		var holders = net.minecraft.core.MappedRegistry.class.getDeclaredField("unregisteredIntrusiveHolders");
		frozen.setAccessible(true);
		holders.setAccessible(true);
		Set<Object> intrusive = Set.of(
				net.minecraft.core.registries.BuiltInRegistries.BLOCK,
				net.minecraft.core.registries.BuiltInRegistries.ITEM,
				net.minecraft.core.registries.BuiltInRegistries.FLUID,
				net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE,
				net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE,
				net.minecraft.core.registries.BuiltInRegistries.GAME_EVENT);
		for (var reg : net.minecraft.core.registries.BuiltInRegistries.REGISTRY) {
			if (reg instanceof net.minecraft.core.MappedRegistry<?> mr) {
				frozen.setBoolean(mr, false);
				if (intrusive.contains(mr) && holders.get(mr) == null) {
					holders.set(mr, new java.util.IdentityHashMap<>());
				}
			}
		}
	}

	public static List<String> runAll() {
		List<Kit> kits = Kits.all().isEmpty()
				? List.of(new VillageKit(), new CityKit(), new SiteKit(), new FarmKit())
				: Kits.all();
		return runChecks(kits, null);
	}

	private static List<String> runChecks(List<Kit> kits, Map<String, Block> mocks) {
		List<String> errors = new ArrayList<>();
		Map<String, Kit.Draw> allDraws = new LinkedHashMap<>();
		for (Kit kit : kits) {
			allDraws.putAll(kit.draws());
		}
		if (allDraws.isEmpty()) {
			errors.add("Список чертежей пуст");
			return errors;
		}

		// 1. Проверка БЕЗ сторонних модов (только ваниль + slaviki_park)
		Function<String, Block> savedLookup = ModBlocks.lookup;
		try {
			ModBlocks.lookup = id -> null;
			ModBlocks.clearCache();
			checkAllBuildings("without-mods", allDraws, false, errors);

			// 2. Проверка С модами (макеты в автономном запуске или живой реестр в GameTest)
			if (mocks != null) {
				Set<String> unknownCalls = new HashSet<>();
				ModBlocks.lookup = id -> {
					Block b = mocks.get(id);
					if (b == null) unknownCalls.add(id);
					return b;
				};
				ModBlocks.clearCache();
				checkAllBuildings("with-mods", allDraws, true, errors);
				if (!unknownCalls.isEmpty()) {
					errors.add("with-mods: запрошены неизвестные id блоков: " + unknownCalls);
				}
				checkFeaturePlacement(allDraws, mocks, errors);
			} else {
				ModBlocks.lookup = savedLookup;
				ModBlocks.clearCache();
				checkAllBuildings("registry", allDraws, false, errors);
				checkFeaturePlacement(allDraws, null, errors);
			}

			// 3. Проверка разнообразия вариантов по зерну (избы и квартиры)
			checkVariants(allDraws, errors);
		} finally {
			ModBlocks.lookup = savedLookup;
			ModBlocks.clearCache();
		}
		return errors;
	}

	private static void checkAllBuildings(String mode, Map<String, Kit.Draw> draws, boolean withMods, List<String> errors) {
		Plan.Ground flat = (x, z) -> 0;
		for (var entry : draws.entrySet()) {
			String kind = entry.getKey();
			Kit.Draw draw = entry.getValue();
			for (long seed : new long[]{101L, 202L, 303L}) {
				// базовый чертёж до Furnish
				Plan before = new Plan(RandomSource.create(seed));
				draw.draw(before, flat);
				Map<String, BlockPos> beforeMarks = new LinkedHashMap<>(before.marks);
				Map<Long, BlockState> reservedBefore = snapshotReserved(before, kind);
				Set<Long> reachBefore = reachableFromDoors(before);

				// чертёж после Furnish
				Plan after = new Plan(RandomSource.create(seed));
				draw.draw(after, flat);
				Furnish.apply(kind, after);

				// метки сюжета не изменились и не исчезли
				if (!beforeMarks.equals(after.marks)) {
					errors.add(mode + " " + kind + " seed=" + seed + ": изменились метки сюжета: было " + beforeMarks.keySet() + ", стало " + after.marks.keySet());
				}
				// клетки сюжета (marks и Reserved) не перезаписаны
				for (var e : reservedBefore.entrySet()) {
					BlockState now = after.blocks.get(e.getKey());
					if (e.getValue() != null && !e.getValue().equals(now)) {
						errors.add(mode + " " + kind + " seed=" + seed + ": перезаписан сюжетный блок в " + BlockPos.of(e.getKey()).toShortString());
					}
				}
				// проход от двери до всех комнат свободен
				Set<Long> reachAfter = reachableFromDoors(after);
				checkRoomsStillReachable(mode + " " + kind + " seed=" + seed, before, after, reachBefore, reachAfter, errors);

				// составные блоки (шкафчики, шкафы, кровати, диваны, лавки, буфеты) и плафоны целы
				checkCompoundBlocks(mode + " " + kind + " seed=" + seed, after, withMods, errors);

				// чертёж переживает join() и все 4 поворота (проверяем на первом зерне для скорости)
				if (seed == 101L) {
					Plan joined = after.join();
					for (Rotation rot : Rotation.values()) {
						Plan turned = joined.turn(rot);
						if (turned.blocks.size() != joined.blocks.size()) {
							errors.add(mode + " " + kind + " turn=" + rot + ": потеряны блоки при повороте");
						}
					}
				}
			}
		}
	}

	private static Map<Long, BlockState> snapshotReserved(Plan p, String kind) {
		Map<Long, BlockState> snap = new HashMap<>();
		for (BlockPos pos : p.marks.values()) {
			snap.put(pos.asLong(), p.blocks.get(pos.asLong()));
		}
		for (int[] b : Reserved.of(kind)) {
			for (int x = b[0]; x <= b[3]; x++) {
				for (int y = b[1]; y <= b[4]; y++) {
					for (int z = b[2]; z <= b[5]; z++) {
						long k = BlockPos.asLong(x, y, z);
						if (p.blocks.containsKey(k)) snap.put(k, p.blocks.get(k));
					}
				}
			}
		}
		return snap;
	}

	private static BlockState at(Plan p, int x, int y, int z) {
		BlockState s = p.get(x, y, z);
		return s == null ? Blocks.AIR.defaultBlockState() : s;
	}

	private static boolean passable(Plan p, int x, int y, int z) {
		BlockState s = at(p, x, y, z);
		Block b = s.getBlock();
		if (s.isAir() || b instanceof DoorBlock || b instanceof CarpetBlock || b instanceof LadderBlock || s.is(StoryInit.BOOTS)) return true;
		VoxelShape shape = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.5;
	}

	private static boolean standable(Plan p, int x, int y, int z) {
		if (!passable(p, x, y, z) || !passable(p, x, y + 1, z)) return false;
		BlockState own = at(p, x, y, z);
		BlockState below = at(p, x, y - 1, z);
		if (own.getBlock() instanceof LadderBlock || below.getBlock() instanceof LadderBlock) return true;
		VoxelShape belowShape = below.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		return !belowShape.isEmpty() && belowShape.max(Direction.Axis.Y) >= 0.5;
	}

	/** BFS от всех дверей и от стартовых точек по проходимым клеткам (включая лестницы и ступени) */
	private static Set<Long> reachableFromDoors(Plan p) {
		Set<Long> seen = new HashSet<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		p.blocks.long2ObjectEntrySet().forEach(e -> {
			BlockState s = e.getValue();
			if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) {
				BlockPos pos = BlockPos.of(e.getLongKey());
				// начинаем с клеток с обеих сторон двери, если они проходимы
				if (standable(p, pos.getX(), pos.getY(), pos.getZ()) && seen.add(pos.asLong())) q.add(pos);
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos n = pos.relative(d);
					if (standable(p, n.getX(), n.getY(), n.getZ()) && seen.add(n.asLong())) q.add(n);
				}
			}
		});
		if (q.isEmpty()) return seen;
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = minX, maxY = maxX, minZ = minX, maxZ = maxX;
		for (long at : p.blocks.keySet()) {
			minX = Math.min(minX, BlockPos.getX(at));
			maxX = Math.max(maxX, BlockPos.getX(at));
			minY = Math.min(minY, BlockPos.getY(at));
			maxY = Math.max(maxY, BlockPos.getY(at));
			minZ = Math.min(minZ, BlockPos.getZ(at));
			maxZ = Math.max(maxZ, BlockPos.getZ(at));
		}
		while (!q.isEmpty()) {
			BlockPos cur = q.poll();
			int cx = cur.getX(), cy = cur.getY(), cz = cur.getZ();
			if (at(p, cx, cy, cz).getBlock() instanceof LadderBlock) {
				for (int dy : new int[]{-1, 1}) {
					BlockPos n = cur.above(dy);
					if (n.getY() >= minY && n.getY() <= maxY + 2 && standable(p, n.getX(), n.getY(), n.getZ()) && seen.add(n.asLong())) q.add(n);
				}
			}
			for (Direction d : Direction.Plane.HORIZONTAL) {
				int nx = cx + d.getStepX(), nz = cz + d.getStepZ();
				if (nx < minX - 1 || nx > maxX + 1 || nz < minZ - 1 || nz > maxZ + 1) continue;
				for (int dy : new int[]{0, 1, -1}) {
					int ny = cy + dy;
					if (dy == 1 && !passable(p, cx, cy + 2, cz)) continue;
					if (dy == -1 && !passable(p, nx, cy + 1, nz)) continue;
					if (standable(p, nx, ny, nz)) {
						BlockPos n = new BlockPos(nx, ny, nz);
						if (seen.add(n.asLong())) q.add(n);
					}
				}
			}
		}
		return seen;
	}

	/** Каждая связная комната, доступная от двери до Furnish, остаётся доступной от двери после Furnish */
	private static void checkRoomsStillReachable(String label, Plan before, Plan after, Set<Long> reachBefore, Set<Long> reachAfter, List<String> errors) {
		if (reachBefore.isEmpty()) return;
		// разбиваем reachBefore (без дверных клеток) на связные комнаты по этажам
		Set<Long> left = new HashSet<>();
		for (long at : reachBefore) {
			BlockPos c = BlockPos.of(at);
			if (!(at(before, c.getX(), c.getY(), c.getZ()).getBlock() instanceof DoorBlock)) {
				left.add(at);
			}
		}
		while (!left.isEmpty()) {
			long start = left.iterator().next();
			left.remove(start);
			List<BlockPos> comp = new ArrayList<>();
			comp.add(BlockPos.of(start));
			for (int i = 0; i < comp.size(); i++) {
				BlockPos a = comp.get(i);
				for (Direction d : Direction.Plane.HORIZONTAL) {
					BlockPos b = a.relative(d);
					if (left.remove(b.asLong())) comp.add(b);
				}
			}
			if (comp.size() < 4) continue;
			boolean hasReachable = false;
			for (BlockPos c : comp) {
				if (reachAfter.contains(c.asLong())) {
					hasReachable = true;
					break;
				}
			}
			if (!hasReachable) {
				errors.add(label + ": комната (" + comp.size() + " кл., начало " + comp.get(0).toShortString() + ") отрезана мебелью от двери!");
			}
		}
	}

	/** Проверка составных блоков и крепления плафонов */
	private static void checkCompoundBlocks(String label, Plan p, boolean withMods, List<String> errors) {
		p.blocks.long2ObjectEntrySet().forEach(e -> {
			BlockPos pos = BlockPos.of(e.getLongKey());
			BlockState s = e.getValue();
			Block b = s.getBlock();
			if (b == Decor.CEILING_LAMP) {
				if (!p.ceiling(pos.getX(), pos.getY() + 1, pos.getZ())) {
					errors.add(label + ": плафон висит без потолка в " + pos.toShortString());
				}
			}
			if (!withMods) return;
			if (b instanceof MockBlock mb) {
				String id = mb.id;
				if (id.equals("slaviki_hide:locker")) {
					boolean upper = s.getValue(MockBlock.UPPER);
					Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
					BlockPos other = upper ? pos.below() : pos.above();
					BlockState os = p.get(other.getX(), other.getY(), other.getZ());
					if (os == null || os.getBlock() != b || os.getValue(MockBlock.UPPER) == upper || os.getValue(HorizontalDirectionalBlock.FACING) != f) {
						errors.add(label + ": сломан двойной locker в " + pos.toShortString());
					}
				} else if (id.endsWith("_wardrobe")) {
					Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
					int x = s.getValue(MockBlock.WX), y = s.getValue(MockBlock.WY);
					BlockPos base = pos.relative(f.getClockWise(), -x).below(y);
					for (int ix = 0; ix < 2; ix++) {
						for (int iy = 0; iy < 2; iy++) {
							BlockPos part = base.relative(f.getClockWise(), ix).above(iy);
							BlockState ps = p.get(part.getX(), part.getY(), part.getZ());
							if (ps == null || ps.getBlock() != b || ps.getValue(HorizontalDirectionalBlock.FACING) != f
									|| ps.getValue(MockBlock.WX) != ix || ps.getValue(MockBlock.WY) != iy) {
								errors.add(label + ": неполный шкаф " + id + " в " + pos.toShortString());
								return;
							}
						}
					}
				} else if (id.endsWith("_fancy_bed")) {
					Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
					BedPart part = s.getValue(BlockStateProperties.BED_PART);
					BlockPos other = part == BedPart.HEAD ? pos.relative(f.getOpposite()) : pos.relative(f);
					BlockState os = p.get(other.getX(), other.getY(), other.getZ());
					if (os == null || os.getBlock() != b || os.getValue(HorizontalDirectionalBlock.FACING) != f || os.getValue(BlockStateProperties.BED_PART) == part) {
						errors.add(label + ": неполная кровать " + id + " в " + pos.toShortString());
					}
				} else if (s.hasProperty(MockBlock.ROW_SHAPE)) {
					RowShape sh = s.getValue(MockBlock.ROW_SHAPE);
					Direction f = s.getValue(HorizontalDirectionalBlock.FACING);
					if (sh == RowShape.RIGHT || sh == RowShape.MIDDLE) {
						BlockPos cw = pos.relative(f.getClockWise());
						BlockState ns = p.get(cw.getX(), cw.getY(), cw.getZ());
						if (ns == null || ns.getBlock() != b || ns.getValue(HorizontalDirectionalBlock.FACING) != f) {
							errors.add(label + ": " + id + " (" + sh + ") без соседа по CW в " + pos.toShortString());
						}
					}
					if (sh == RowShape.LEFT || sh == RowShape.MIDDLE) {
						BlockPos ccw = pos.relative(f.getCounterClockWise());
						BlockState ns = p.get(ccw.getX(), ccw.getY(), ccw.getZ());
						if (ns == null || ns.getBlock() != b || ns.getValue(HorizontalDirectionalBlock.FACING) != f) {
							errors.add(label + ": " + id + " (" + sh + ") без соседа по CCW в " + pos.toShortString());
						}
					}
				}
			}
		});
	}

	private static void checkVariants(Map<String, Kit.Draw> draws, List<String> errors) {
		Plan.Ground flat = (x, z) -> 0;
		for (String kind : List.of("ked_mezzanine", "ked_veranda", "city_panel", "city_house")) {
			Kit.Draw draw = draws.get(kind);
			Set<String> signatures = new HashSet<>();
			for (long seed = 1; seed <= 18; seed++) {
				Plan p = new Plan(RandomSource.create(seed * 7919L));
				draw.draw(p, flat);
				Furnish.apply(kind, p);
				StringBuilder sig = new StringBuilder();
				p.blocks.long2ObjectEntrySet().stream()
						.sorted(java.util.Comparator.comparingLong(it.unimi.dsi.fastutil.longs.Long2ObjectMap.Entry::getLongKey))
						.forEach(e -> {
							Block b = e.getValue().getBlock();
							if (b instanceof Decor.Piece || b instanceof Decor.CeilingLamp || b instanceof MockBlock || b instanceof CarpetBlock) {
								sig.append(e.getLongKey()).append(':').append(b.getClass().getSimpleName()).append(';');
							}
						});
				signatures.add(sig.toString());
			}
			if (signatures.size() < 5) {
				errors.add(kind + ": мало вариантов обстановки по зерну: " + signatures.size() + " (нужно 5-6)");
			}
		}
	}

	private static void checkFeaturePlacement(Map<String, Kit.Draw> draws, Map<String, Block> mocks, List<String> errors) {
		Plan.Ground flat = (x, z) -> 0;
		Function<String, Block> byId = id -> mocks != null ? mocks.get(id) : ModBlocks.lookup.apply(id);

		// Магазины: без грибов и торта, зато с новыми блоками магазина и ящиком-укрытием
		for (String shop : List.of("ked_shop", "city_store")) {
			Plan p = build(draws, shop, 42L, flat);
			Set<Block> blocks = blockSet(p);
			if (blocks.contains(Blocks.POTTED_RED_MUSHROOM)) errors.add(shop + ": остались горшки с грибами");
			if (blocks.contains(Blocks.CAKE)) errors.add(shop + ": остался торт на прилавке");
			for (Block req : List.of(Decor.FRIDGE_CASE, Decor.SHELF_GROATS, Decor.SHELF_CANS, Decor.SHELF_BREAD, Decor.BOTTLE_CRATE, Decor.PRICE_TAG, Decor.REGISTER, Decor.SCALES, Decor.CEILING_LAMP)) {
				if (!blocks.contains(req)) errors.add(shop + ": нет блока " + req);
			}
			Block crate = byId.apply("slaviki_hide:crate");
			if (crate != null && !blocks.contains(crate)) errors.add(shop + ": не поставлен slaviki_hide:crate");
		}

		// Школы: парты, доска, вешалка, батареи, плафон, шкафчик-укрытие
		for (String sch : List.of("fir_school", "city_school")) {
			Plan p = build(draws, sch, 42L, flat);
			Set<Block> blocks = blockSet(p);
			for (Block req : List.of(Decor.SCHOOL_DESK, Decor.CHALKBOARD, Decor.COAT_RACK, Decor.CEILING_LAMP)) {
				if (!blocks.contains(req)) errors.add(sch + ": нет блока " + req);
			}
			Block locker = byId.apply("slaviki_hide:locker");
			if (locker != null && !blocks.contains(locker)) errors.add(sch + ": не поставлен slaviki_hide:locker");
		}

		// Квартиры: газовая плита, раковина, стенка-сервант, батарея, плафон, берёзовый шкаф
		for (String fl : List.of("city_panel", "city_loggia", "city_house")) {
			Plan p = build(draws, fl, 42L, flat);
			Set<Block> blocks = blockSet(p);
			for (Block req : List.of(Decor.GAS_STOVE, Decor.SINK, Decor.SIDEBOARD, Decor.RADIATOR, Decor.CEILING_LAMP)) {
				if (!blocks.contains(req)) errors.add(fl + ": нет блока " + req);
			}
			Block bw = byId.apply("slaviki_home:birch_wardrobe");
			if (bw != null && !blocks.contains(bw)) errors.add(fl + ": не поставлен slaviki_home:birch_wardrobe");
		}

		// Избы: еловый шкаф в спальне и стол со скатертью
		Block sw = byId.apply("slaviki_home:spruce_wardrobe");
		Block ct = byId.apply("slaviki_hide:cloth_table");
		boolean foundWardrobe = sw == null, foundCloth = ct == null;
		for (String iz : List.of("ked_mezzanine", "ked_veranda", "ked_teacher", "ked_twins")) {
			Plan p = build(draws, iz, 42L, flat);
			Set<Block> blocks = blockSet(p);
			if (!blocks.contains(Decor.CEILING_LAMP)) errors.add(iz + ": нет плафона");
			if (sw != null) foundWardrobe |= blocks.contains(sw);
			if (ct != null) foundCloth |= blocks.contains(ct);
		}
		if (!foundWardrobe) errors.add("избы: не поставлен slaviki_home:spruce_wardrobe");
		if (!foundCloth) errors.add("избы: не поставлен slaviki_hide:cloth_table");

		// Вокзал, котельная, автобаза, клуб
		Block locker = byId.apply("slaviki_hide:locker");
		if (locker != null) {
			if (!blockSet(build(draws, "site_hall", 42L, flat)).contains(locker)) errors.add("site_hall: нет slaviki_hide:locker");
			if (!blockSet(build(draws, "ked_heat", 42L, flat)).contains(locker)) errors.add("ked_heat: нет slaviki_hide:locker");
			if (!blockSet(build(draws, "site_shop", 42L, flat)).contains(locker)) errors.add("site_shop: нет slaviki_hide:locker");
		}
		if (ct != null && !blockSet(build(draws, "ked_club", 42L, flat)).contains(ct)) errors.add("ked_club: нет slaviki_hide:cloth_table");
	}

	private static Plan build(Map<String, Kit.Draw> draws, String kind, long seed, Plan.Ground flat) {
		Plan p = new Plan(RandomSource.create(seed));
		draws.get(kind).draw(p, flat);
		Furnish.apply(kind, p);
		return p;
	}

	private static Set<Block> blockSet(Plan p) {
		Set<Block> set = new HashSet<>();
		p.blocks.values().forEach(s -> set.add(s.getBlock()));
		return set;
	}

	// ---------- тестовые макеты блоков с точными свойствами Handcrafted 4.0.3 / slaviki_hide / slaviki_home ----------

	private enum RowShape implements StringRepresentable {
		SINGLE("single"), LEFT("left"), MIDDLE("middle"), RIGHT("right"),
		INNER_LEFT("inner_left"), INNER_RIGHT("inner_right"), OUTER_LEFT("outer_left"), OUTER_RIGHT("outer_right");
		final String name;
		RowShape(String name) { this.name = name; }
		@Override public String getSerializedName() { return name; }
	}

	private enum TableShape implements StringRepresentable {
		SINGLE("single"), CENTER("center"), NORTH_SIDE("north_side"), SOUTH_SIDE("south_side"), EAST_SIDE("east_side"), WEST_SIDE("west_side");
		final String name;
		TableShape(String name) { this.name = name; }
		@Override public String getSerializedName() { return name; }
	}

	private enum OptColor implements StringRepresentable {
		NONE("none"), WHITE("white"), LIGHT_GRAY("light_gray"), GRAY("gray"), BLACK("black"), BROWN("brown"),
		RED("red"), ORANGE("orange"), YELLOW("yellow"), LIME("lime"), GREEN("green"), CYAN("cyan"),
		LIGHT_BLUE("light_blue"), BLUE("blue"), PURPLE("purple"), MAGENTA("magenta"), PINK("pink");
		final String name;
		OptColor(String name) { this.name = name; }
		@Override public String getSerializedName() { return name; }
	}

	private enum FullColor implements StringRepresentable {
		WHITE("white"), LIGHT_GRAY("light_gray"), GRAY("gray"), BLACK("black"), BROWN("brown"),
		RED("red"), ORANGE("orange"), YELLOW("yellow"), LIME("lime"), GREEN("green"), CYAN("cyan"),
		LIGHT_BLUE("light_blue"), BLUE("blue"), PURPLE("purple"), MAGENTA("magenta"), PINK("pink");
		final String name;
		FullColor(String name) { this.name = name; }
		@Override public String getSerializedName() { return name; }
	}

	private enum CounterTop implements StringRepresentable {
		QUARTZ_BLOCK("quartz_block"), CALCITE("calcite"), DIORITE("diorite"), SMOOTH_STONE("smooth_stone"),
		BIRCH_PLANKS("birch_planks"), SPRUCE_PLANKS("spruce_planks"), DARK_OAK_PLANKS("dark_oak_planks");
		final String name;
		CounterTop(String name) { this.name = name; }
		@Override public String getSerializedName() { return name; }
	}

	private static final class MockBlock extends Block {
		static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
		static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
		static final BooleanProperty UPPER = BooleanProperty.create("upper");
		static final BooleanProperty SHUT = BooleanProperty.create("shut");
		static final IntegerProperty WX = IntegerProperty.create("x", 0, 1);
		static final IntegerProperty WY = IntegerProperty.create("y", 0, 1);
		static final EnumProperty<RowShape> ROW_SHAPE = EnumProperty.create("shape", RowShape.class);
		static final EnumProperty<TableShape> TABLE_SHAPE = EnumProperty.create("shape", TableShape.class);
		static final EnumProperty<OptColor> OPT_COLOR = EnumProperty.create("color", OptColor.class);
		static final EnumProperty<FullColor> FULL_COLOR = EnumProperty.create("color", FullColor.class);
		static final EnumProperty<CounterTop> COUNTER_TOP = EnumProperty.create("counter", CounterTop.class);
		static final IntegerProperty TYPE2 = IntegerProperty.create("type", 1, 2);
		static final IntegerProperty TYPE3 = IntegerProperty.create("type", 1, 3);
		static final IntegerProperty TYPE4 = IntegerProperty.create("type", 1, 4);
		static final IntegerProperty TYPE5 = IntegerProperty.create("type", 1, 5);
		static final IntegerProperty JARS = IntegerProperty.create("jars", 1, 3);
		static final IntegerProperty BOOKS = IntegerProperty.create("books", 1, 4);
		static final IntegerProperty SEED = IntegerProperty.create("seed", 1, 256);

		private static Property<?>[] PENDING;
		final String id;
		private final boolean solid;

		MockBlock(String id, boolean solid, Property<?>... props) {
			super(initProps(props));
			this.id = id;
			this.solid = solid;
		}

		private static Properties initProps(Property<?>[] props) {
			PENDING = props;
			return BlockBehaviour.Properties.of().noOcclusion();
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			if (PENDING != null) builder.add(PENDING);
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return solid ? Shapes.block() : Shapes.empty();
		}

		@Override
		protected BlockState rotate(BlockState state, Rotation rotation) {
			return state.hasProperty(FACING) ? state.setValue(FACING, rotation.rotate(state.getValue(FACING))) : state;
		}
	}

	private static Map<String, Block> createMockBlocks() {
		Map<String, Block> m = new HashMap<>();
		for (String w : List.of("spruce", "dark_oak", "birch")) {
			m.put("handcrafted:" + w + "_chair", new MockBlock("handcrafted:" + w + "_chair", true, MockBlock.FACING, MockBlock.OPT_COLOR, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_table", new MockBlock("handcrafted:" + w + "_table", true, MockBlock.OPT_COLOR, MockBlock.TABLE_SHAPE, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_desk", new MockBlock("handcrafted:" + w + "_desk", true, MockBlock.FACING, MockBlock.OPT_COLOR, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_nightstand", new MockBlock("handcrafted:" + w + "_nightstand", true, MockBlock.FACING, MockBlock.OPT_COLOR, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_side_table", new MockBlock("handcrafted:" + w + "_side_table", true, MockBlock.FACING, MockBlock.OPT_COLOR, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_couch", new MockBlock("handcrafted:" + w + "_couch", true, MockBlock.FACING, MockBlock.FULL_COLOR, MockBlock.ROW_SHAPE, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_dining_bench", new MockBlock("handcrafted:" + w + "_dining_bench", true, MockBlock.FACING, MockBlock.ROW_SHAPE, MockBlock.WATERLOGGED));
			m.put("handcrafted:" + w + "_drawer", new MockBlock("handcrafted:" + w + "_drawer", true, MockBlock.FACING, MockBlock.ROW_SHAPE, MockBlock.TYPE4));
			m.put("handcrafted:" + w + "_shelf", new MockBlock("handcrafted:" + w + "_shelf", true, MockBlock.FACING, MockBlock.ROW_SHAPE, MockBlock.TYPE5));
			m.put("handcrafted:" + w + "_counter", new MockBlock("handcrafted:" + w + "_counter", true, MockBlock.FACING, MockBlock.COUNTER_TOP, MockBlock.TYPE3));
			m.put("handcrafted:" + w + "_cupboard", new MockBlock("handcrafted:" + w + "_cupboard", true, MockBlock.FACING, MockBlock.TYPE2));
			m.put("handcrafted:" + w + "_fancy_bed", new MockBlock("handcrafted:" + w + "_fancy_bed", true, MockBlock.FACING, MockBlock.FULL_COLOR, BlockStateProperties.BED_PART, MockBlock.ROW_SHAPE, BlockStateProperties.OCCUPIED));
		}
		m.put("handcrafted:bench", new MockBlock("handcrafted:bench", true, MockBlock.FACING, MockBlock.ROW_SHAPE, MockBlock.WATERLOGGED));
		for (String c : List.of("white_crockery_combo", "wood_crockery_combo", "blue_crockery_combo", "terracotta_crockery_combo")) {
			m.put("handcrafted:" + c, new MockBlock("handcrafted:" + c, false, MockBlock.FACING, MockBlock.WATERLOGGED));
		}
		m.put("handcrafted:berry_jam_jar", new MockBlock("handcrafted:berry_jam_jar", false, MockBlock.FACING, MockBlock.JARS));
		m.put("handcrafted:stackable_book", new MockBlock("handcrafted:stackable_book", false, MockBlock.FACING, MockBlock.BOOKS, MockBlock.SEED));
		m.put("handcrafted:oven", new MockBlock("handcrafted:oven", true, MockBlock.FACING, BlockStateProperties.LIT));
		m.put("handcrafted:kitchen_hood", new MockBlock("handcrafted:kitchen_hood", false, MockBlock.FACING));

		m.put("slaviki_hide:locker", new MockBlock("slaviki_hide:locker", true, MockBlock.FACING, MockBlock.UPPER));
		m.put("slaviki_hide:cloth_table", new MockBlock("slaviki_hide:cloth_table", true, MockBlock.FACING, MockBlock.UPPER));
		m.put("slaviki_hide:crate", new MockBlock("slaviki_hide:crate", true, MockBlock.FACING, MockBlock.UPPER));

		m.put("slaviki_home:spruce_wardrobe", new MockBlock("slaviki_home:spruce_wardrobe", true, MockBlock.FACING, MockBlock.WX, MockBlock.WY, MockBlock.SHUT));
		m.put("slaviki_home:birch_wardrobe", new MockBlock("slaviki_home:birch_wardrobe", true, MockBlock.FACING, MockBlock.WX, MockBlock.WY, MockBlock.SHUT));
		return m;
	}
}
