package ru.slaviki.horror.story.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import ru.slaviki.horror.home.MugsBlock;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.story.DeskLampBlock;
import ru.slaviki.horror.story.PropBlock;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.zip.Rope;
import ru.slaviki.horror.story.zip.ZipPostBlock;

import static net.minecraft.core.Direction.EAST;
import static net.minecraft.core.Direction.NORTH;
import static net.minecraft.core.Direction.SOUTH;
import static net.minecraft.core.Direction.WEST;
import static ru.slaviki.horror.story.build.Parts.AIR;

/** Места кольцевого маршрута: смотровая площадка со спуском, сторожка у шлагбаума, причал у пруда, стоянка с навесом. У каждого своя мелкая странность. */
final class ParkPlaces {
	private static final BlockState FENCE = Blocks.SPRUCE_FENCE.defaultBlockState();
	private static final Plan.Mix FLOOR = Plan.Mix.of(Blocks.SPRUCE_PLANKS, 8, Blocks.DARK_OAK_PLANKS, 1);
	private static final Plan.Mix ROAD = Plan.Mix.of(Blocks.DIRT_PATH, 5, Blocks.GRAVEL, 3, Blocks.COARSE_DIRT, 2);

	private ParkPlaces() {
	}

	private static BlockState hanging() {
		return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
	}

	/** Фонарь на шесте с перекладиной: шест на (x, z), фонарь на клетку в сторону dir */
	private static void lantern(Plan p, Plan.Ground ground, int x, int z, Direction dir) {
		int y = ground.at(x, z);
		p.drop(x, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
		p.fill(x, y, z, x, y + 2, z, FENCE);
		p.set(x + dir.getStepX(), y + 2, z + dir.getStepZ(), FENCE);
		p.set(x + dir.getStepX(), y + 1, z + dir.getStepZ(), hanging());
	}

	/**
	 * Спуск с опоры на (x, y, z) в сторону way: просека, трос, нижняя опора с площадкой и тюками сена за ней.
	 * Земля не пускает - остаётся одна опора без троса.
	 */
	static void zip(Plan p, Plan.Ground ground, int x, int y, int z, Direction way, int... lengths) {
		BlockState post = StoryInit.ZIP_POST.defaultBlockState().setValue(ZipPostBlock.FACING, way);
		BlockPos foot = new BlockPos(x, y, z);
		int length = Rope.fit(ground::at, Integer.MIN_VALUE, foot, way, lengths);
		p.set(x, y, z, post);
		p.set(x, y + 1, z, post.setValue(ZipPostBlock.HALF, DoubleBlockHalf.UPPER).setValue(ZipPostBlock.ROPE, length > 0));
		p.mark("zip", x, y, z);
		if (length == 0) {
			return;
		}
		int ex = x + way.getStepX() * length, ez = z + way.getStepZ() * length, ey = ground.at(ex, ez);
		Direction side = way.getClockWise();
		for (int along = -3; along <= 2; along++) {
			for (int w = -1; w <= 1; w++) {
				int px = ex + way.getStepX() * along + side.getStepX() * w, pz = ez + way.getStepZ() * along + side.getStepZ() * w;
				p.drop(px, ey - 1, pz, ROAD.pick(p.random));
				p.air(px, ey, pz, px, ey + 3, pz);
			}
		}
		p.drop(ex, ey - 1, ez, Blocks.COBBLESTONE.defaultBlockState());
		p.set(ex, ey, ez, post);
		p.set(ex, ey + 1, ez, post.setValue(ZipPostBlock.HALF, DoubleBlockHalf.UPPER));
		p.links.put(foot.above(), new BlockPos(ex, ey + 1, ez));
		p.mark("landing", ex - way.getStepX() * 2, ey, ez - way.getStepZ() * 2);
		// тюки за столбом: первые, кто ехал, тормозить не умели
		BlockState hay = Blocks.HAY_BLOCK.defaultBlockState().setValue(HayBlock.AXIS, side.getAxis());
		for (int w = -1; w <= 1; w++) {
			int px = ex + way.getStepX() * 2 + side.getStepX() * w, pz = ez + way.getStepZ() * 2 + side.getStepZ() * w;
			p.set(px, ey, pz, hay);
			if (w != 1) {
				p.set(px, ey + 1, pz, hay);
			}
		}
		int lx = ex + side.getStepX() * 2, lz = ez + side.getStepZ() * 2;
		lantern(p, ground, lx, lz, way.getOpposite());
		p.glade(Math.min(x, ex) - Math.abs(side.getStepX()) * 2 - Math.abs(way.getStepX()) * 2, Math.min(z, ez) - Math.abs(side.getStepZ()) * 2 - Math.abs(way.getStepZ()) * 2,
				Math.max(x, ex) + Math.abs(side.getStepX()) * 2 + Math.abs(way.getStepX()) * 2, Math.max(z, ez) + Math.abs(side.getStepZ()) * 2 + Math.abs(way.getStepZ()) * 2, y + 26);
	}

	// ---------- смотровая площадка ----------

	/** Настил 7x7 на девяти блоках, подъём изнутри через люк. Скамья стоит спинкой к виду, лицом к люку. */
	static void perch(Plan p, Plan.Ground ground) {
		int deck = Route.PERCH_DECK;
		p.glade(-6, -6, 6, 8, 34);
		for (int x = -3; x <= 3; x += 6) {
			for (int z = -3; z <= 3; z += 6) {
				p.drop(x, -1, z, Blocks.COBBLESTONE.defaultBlockState());
				p.set(x, 0, z, Blocks.STONE_BRICKS);
				p.fill(x, 1, z, x, deck - 1, z, Lookouts.LOG);
				p.fill(x, deck + 1, z, x, deck + 3, z, Lookouts.POLE);
			}
		}
		for (int y : new int[]{4, deck - 1}) {
			for (int i = -2; i <= 2; i++) {
				p.set(i, y, -3, Lookouts.BEAM_X);
				p.set(i, y, 3, Lookouts.BEAM_X);
				p.set(-3, y, i, Lookouts.BEAM_Z);
				p.set(3, y, i, Lookouts.BEAM_Z);
			}
			// косынки в углах под обвязкой
			for (int s = -1; s <= 1; s += 2) {
				for (int side = -3; side <= 3; side += 6) {
					p.set(s * 2, y - 1, side, Parts.bracket(Blocks.DARK_OAK_STAIRS, s > 0 ? EAST : WEST));
					p.set(side, y - 1, s * 2, Parts.bracket(Blocks.DARK_OAK_STAIRS, s > 0 ? SOUTH : NORTH));
				}
			}
		}
		p.fill(-3, deck, -3, 3, deck, 3, FLOOR);
		// торцы настила: доска в обрез смотрится картонкой
		for (int i = -3; i <= 3; i++) {
			for (Direction side : Direction.Plane.HORIZONTAL) {
				Direction along = side.getClockWise();
				p.set(side.getStepX() * 4 + along.getStepX() * i, deck, side.getStepZ() * 4 + along.getStepZ() * i, Parts.bracket(Blocks.SPRUCE_STAIRS, side.getOpposite()));
			}
		}
		for (int i = -2; i <= 2; i++) {
			p.set(i, deck + 1, -3, FENCE);
			p.set(i, deck + 1, 3, FENCE);
			p.set(-3, deck + 1, i, FENCE);
			p.set(3, deck + 1, i, FENCE);
		}
		// столб с лестницей под настилом, наверху люк
		int low = Math.min(0, ground.at(0, 2));
		p.drop(0, -1, 3, Blocks.COBBLESTONE.defaultBlockState());
		p.fill(0, low, 3, 0, deck - 1, 3, Lookouts.LOG);
		Parts.ladder(p, 0, low, deck - 1, 2, NORTH);
		Parts.hatch(p, 0, deck, 2, NORTH, Wood.SPRUCE);
		p.mark("start", 0, ground.at(0, 0), 0);
		p.mark("deck", 0, deck + 1, 0);
		// крыша
		for (int i = -3; i <= 3; i++) {
			p.set(i, deck + 4, -3, Lookouts.BEAM_X);
			p.set(i, deck + 4, 3, Lookouts.BEAM_X);
			p.set(-3, deck + 4, i, Lookouts.BEAM_Z);
			p.set(3, deck + 4, i, Lookouts.BEAM_Z);
		}
		for (int r = 4; r >= 1; r--) {
			Parts.eave(p, 0, 0, r, r, deck + 8 - r, Blocks.DARK_OAK_STAIRS);
		}
		// ярусы держатся друг за друга подшивкой изнутри
		for (int r = 2; r >= 1; r--) {
			Parts.ring(p, r, deck + 7 - r, Parts.slab(Blocks.DARK_OAK_SLAB, true), Parts.slab(Blocks.DARK_OAK_SLAB, true));
		}
		p.set(0, deck + 7, 0, Blocks.DARK_OAK_PLANKS);
		p.set(0, deck + 8, 0, Parts.slab(Blocks.DARK_OAK_SLAB, false));
		p.fill(0, deck + 5, 0, 0, deck + 6, 0, Blocks.CHAIN.defaultBlockState());
		p.set(0, deck + 4, 0, hanging());

		for (int x = -1; x <= 1; x++) {
			p.set(x, deck + 1, -1, Parts.stair(Blocks.SPRUCE_STAIRS, NORTH));
		}
		p.chest(2, deck + 1, -2, Parts.barrel(Direction.UP), Parts.loot("perch"));
		p.mark("chest", 2, deck + 1, -2);
		p.set(-2, deck + 1, -2, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		p.set(-2, deck + 2, -2, MugsBlock.of(1, 0));
		p.set(-2, deck + 1, 1, Blocks.SPRUCE_LOG);     // дрова, поднятые кем-то на настил, где нет печки
		zip(p, ground, 0, deck + 1, -3, NORTH, Route.SHORT);
	}

	// ---------- сторожка у шлагбаума ----------

	/** Дорога вдоль z, поперёк неё полосатая жердь, на западе будка окном к дороге. Засов у будки снаружи. */
	static void gate(Plan p, Plan.Ground ground) {
		p.glade(-11, -8, 6, 8, 30);
		for (int z = -8; z <= 8; z++) {
			for (int x = -1; x <= 2; x++) {
				if (Math.abs(z) < 7 || p.random.nextInt(3) > 0) {
					p.set(x, ground.at(x, z) - 1, z, ROAD.pick(p.random));
				}
			}
		}
		// жердь лежит на стойке у дороги, на коротком конце противовес
		int bar = Integer.MIN_VALUE;
		for (int x = -3; x <= 3; x++) {
			bar = Math.max(bar, ground.at(x, 0) + 1);
		}
		p.fill(-2, ground.at(-2, 0), 0, -2, bar, 0, Lookouts.POLE);
		p.drop(-2, ground.at(-2, 0) - 1, 0, Blocks.COBBLESTONE.defaultBlockState());
		p.set(-3, bar, 0, Blocks.POLISHED_ANDESITE);
		for (int x = -1; x <= 2; x++) {
			p.set(x, bar, 0, (x & 1) == 0 ? Blocks.MANGROVE_FENCE : Blocks.BIRCH_FENCE);
		}
		p.fill(3, ground.at(3, 0), 0, 3, bar, 0, FENCE);
		p.drop(3, ground.at(3, 0) - 1, 0, Blocks.COBBLESTONE.defaultBlockState());
		lantern(p, ground, 4, -2, WEST);

		int y = Places.pad(p, ground, -9, -3, -5, 2, 6, Blocks.COBBLESTONE);
		BlockState logZ = Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.Z), logX = Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X);
		for (int up = 0; up <= 2; up++) {
			for (int z = -3; z <= 2; z++) {
				p.set(-9, y + up, z, logZ);
				p.set(-5, y + up, z, logZ);
			}
			for (int x = -8; x <= -6; x++) {
				p.set(x, y + up, -3, logX);
				p.set(x, y + up, 2, logX);
			}
		}
		for (int x = -8; x <= -6; x++) {
			for (int z = -2; z <= 1; z++) {
				p.set(x, y - 1, z, FLOOR.pick(p.random));
			}
		}
		// двускатная крыша коньком вдоль дороги, свес над дверью
		for (int z = -4; z <= 3; z++) {
			for (int i = 0; i <= 2; i++) {
				p.set(-10 + i, y + 2 + i, z, Parts.stair(Blocks.DARK_OAK_STAIRS, EAST));
				p.set(-4 - i, y + 2 + i, z, Parts.stair(Blocks.DARK_OAK_STAIRS, WEST));
			}
			p.set(-7, y + 5, z, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(-7, y + 4, z, Blocks.DARK_OAK_PLANKS);
		}
		for (int z : new int[]{-3, 2}) {
			p.fill(-8, y + 3, z, -6, y + 3, z, Lookouts.PLANKS);
		}
		Parts.door(p, -5, y, -1, Blocks.SPRUCE_DOOR, WEST, false);
		// скобы по обе стороны двери и сам засов, прислонённый рядом: запирали снаружи
		for (int z : new int[]{-2, 0}) {
			p.set(-4, y + 1, z, Blocks.TRIPWIRE_HOOK.defaultBlockState().setValue(TripWireHookBlock.FACING, EAST));
		}
		Parts.steps(p, ground, -4, y, -1, EAST, 0, Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE);
		int beam = ground.at(-4, 1);
		p.set(-4, Math.min(beam, y), 1, Parts.log(Blocks.STRIPPED_DARK_OAK_LOG, Direction.Axis.Z));
		p.drop(-4, Math.min(beam, y) - 1, 1, Blocks.COARSE_DIRT.defaultBlockState());
		// окно к дороге, второе заколочено изнутри
		p.set(-5, y + 1, 1, Blocks.GLASS_PANE);
		p.set(-9, y + 1, -1, Blocks.GLASS_PANE);
		p.set(-8, y + 1, -1, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, EAST).setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true));
		// внутри: стол под окном с журналом, лампа горит, печка, койка
		p.set(-6, y, 1, StoryInit.DESK.defaultBlockState().setValue(PropBlock.FACING, WEST));
		p.set(-6, y + 1, 1, StoryInit.DESK_LAMP.defaultBlockState().setValue(DeskLampBlock.FACING, WEST).setValue(ru.slaviki.horror.story.CageLampBlock.LIT, true));
		p.chest(-7, y, 1, Parts.barrel(NORTH), Parts.loot("gate"));
		p.set(-7, y + 1, 1, StoryInit.FILES.defaultBlockState().setValue(PropBlock.FACING, NORTH));
		p.mark("chest", -7, y, 1);
		Parts.bed(p, -8, y, 1, SOUTH, Blocks.GRAY_BED);
		p.set(-8, y, -2, Parts.furnace(EAST));
		p.set(-8, y + 1, -2, Blocks.COBBLESTONE_WALL);
		p.set(-8, y + 2, -2, Blocks.COBBLESTONE_WALL);
		p.fill(-8, y + 3, -2, -8, y + 5, -2, Places.BASE);
		p.set(-8, y + 6, -2, Blocks.COBBLESTONE_WALL);
		p.set(-7, y + 3, -1, hanging());
		// половик от двери к койке, дрова, нитка над койкой. Кружек две, а койка одна
		p.add(-7, y, 0, Blocks.RED_CARPET.defaultBlockState());
		p.add(-7, y, -1, Blocks.RED_CARPET.defaultBlockState());
		p.set(-6, y, -2, logZ);
		p.set(-6, y + 1, -2, MugsBlock.of(2, 0));
		for (int z = -1; z <= 1; z++) {
			Parts.lights(p, -8, y + 2, z, EAST);
		}
		// щит у дороги: на нём все наши места
		p.fill(-5, y + 1, 0, -5, y + 1, 0, logZ);
		p.set(-6, y + 1, 0, StoryInit.CHART.defaultBlockState().setValue(PropBlock.FACING, WEST));
	}

	// ---------- причал у пруда ----------

	/** Пруд подо льдом, мостки, навес для лодок. Прорубь выпилена по линейке, под водой горит фонарь, и лестница ведёт оттуда наверх. */
	static void pier(Plan p, Plan.Ground ground) {
		p.glade(-9, -11, 9, 9, 30);
		for (int x = -13; x <= 13; x++) {
			for (int z = -16; z <= 8; z++) {
				// берег неровный: круг по циркулю выдал бы экскаватор
				double far = Math.pow(x / 7.2, 2) + Math.pow((z + 4) / 6.4, 2) + Math.sin(x * 1.7 + z * .9) * .07;
				if (far < 1) {
					int depth = far < .45 ? 4 : far < .75 ? 3 : 2;
					p.air(x, 0, z, x, 3, z);
					p.set(x, -1, z, Math.hypot(x - 4, z + 6) < 6 || p.random.nextInt(4) == 0 ? Blocks.PACKED_ICE : Blocks.ICE);
					p.fill(x, -depth, z, x, -2, z, Blocks.WATER.defaultBlockState());
					p.drop(x, -depth - 1, z, (p.random.nextInt(3) == 0 ? Blocks.CLAY : Blocks.GRAVEL).defaultBlockState());
				} else if (far < 1.5) {
					p.air(x, 0, z, x, 3, z);
					p.drop(x, -1, z, (far < 1.2 ? p.random.nextInt(3) == 0 ? Blocks.STONE : Blocks.GRAVEL : Blocks.COARSE_DIRT).defaultBlockState());
				} else {
					// на склоне нижний берег сходит к земле насыпью, а не обрывом; рельеф берём через колонку, он считается долго
					int top = -1 - (int) Math.ceil((far - 1.5) * 2.4);
					if (top >= -6 && ground.at(x & ~1, z & ~1) <= top) {
						p.drop(x, top - 1, z, Blocks.DIRT.defaultBlockState());
						p.set(x, top, z, Blocks.GRASS_BLOCK);
					}
				}
			}
		}
		// мостки
		for (int z = 3; z >= -5; z--) {
			for (int x = -1; x <= 1; x++) {
				p.set(x, 0, z, Parts.slab(p.random.nextInt(6) == 0 ? Blocks.DARK_OAK_SLAB : Blocks.SPRUCE_SLAB, false));
			}
		}
		for (int z : new int[]{-1, -5}) {
			for (int x : new int[]{-2, 2}) {
				p.fill(x, -4, z, x, 0, z, Lookouts.POLE);
				p.drop(x, -5, z, Blocks.GRAVEL.defaultBlockState());
			}
		}
		p.set(-2, 1, -5, FENCE);
		p.set(-2, 2, -5, Blocks.LANTERN);
		p.set(0, 0, 4, Parts.stair(Blocks.SPRUCE_STAIRS, NORTH));
		p.drop(0, -1, 4, Blocks.COARSE_DIRT.defaultBlockState());

		// прорубь два на два; лестница стоит на своей опоре под водой, верхняя ступенька у самого льда
		for (int x = 3; x <= 4; x++) {
			for (int z = -7; z <= -6; z++) {
				p.fill(x, -4, z, x, -2, z, Blocks.WATER.defaultBlockState());
				// просто воду сразу затянет льдом: светлую не затягивает
				p.set(x, -1, z, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 12).setValue(net.minecraft.world.level.block.LightBlock.WATERLOGGED, true));
				p.drop(x, -5, z, Blocks.GRAVEL.defaultBlockState());
			}
		}
		p.fill(5, -4, -6, 5, -2, -6, Places.OLD);
		p.drop(5, -5, -6, Blocks.GRAVEL.defaultBlockState());
		p.fill(4, -4, -6, 4, -1, -6, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, WEST).setValue(LadderBlock.WATERLOGGED, true));
		p.set(3, -4, -7, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.WATERLOGGED, true));
		// вырезанный лёд сложен рядом кубиками
		p.set(6, 0, -5, Blocks.PACKED_ICE);
		p.set(6, 0, -4, Blocks.PACKED_ICE);
		p.set(6, 1, -5, Blocks.PACKED_ICE);

		// навес для лодок: задняя стенка, столбы, односкатная крыша
		int y = Places.pad(p, ground, -7, 4, -3, 7, 5, Blocks.COARSE_DIRT);
		if (y < 0) {
			// ниже берега навес оказался бы в яме, и под свес было бы не зайти
			y = 0;
			for (int x = -7; x <= -3; x++) {
				for (int z = 4; z <= 7; z++) {
					p.drop(x, -1, z, Blocks.COARSE_DIRT.defaultBlockState());
					p.air(x, 0, z, x, 4, z);
				}
			}
		}
		for (int x : new int[]{-7, -3}) {
			p.fill(x, y, 4, x, y + 2, 4, Lookouts.POLE);
			p.fill(x, y, 7, x, y + 1, 7, Lookouts.POLE);
			p.fill(x, y, 5, x, y + 1, 6, Lookouts.PLANKS);
		}
		p.fill(-6, y, 7, -4, y + 1, 7, Lookouts.PLANKS);
		for (int x = -8; x <= -2; x++) {
			p.set(x, y + 3, 3, Parts.slab(Blocks.DARK_OAK_SLAB, true));
			p.set(x, y + 3, 4, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, y + 3, 5, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, y + 2, 5, Parts.slab(Blocks.DARK_OAK_SLAB, true));
			p.set(x, y + 2, 6, Parts.slab(Blocks.DARK_OAK_SLAB, true));
			p.set(x, y + 2, 7, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, y + 2, 8, Parts.slab(Blocks.DARK_OAK_SLAB, false));
		}
		p.set(-7, y + 2, 4, Lookouts.POLE);
		p.set(-3, y + 2, 4, Lookouts.POLE);
		p.chest(-6, y, 6, Parts.barrel(NORTH), Parts.loot("pier"));
		p.mark("chest", -6, y, 6);
		p.set(-5, y, 6, Parts.barrel(Direction.UP));
		p.set(-4, y, 6, Blocks.COMPOSTER);
		p.set(-5, y + 1, 6, Parts.slab(Blocks.SPRUCE_SLAB, false));
		// лодка на катках вверх дном
		int keel = ground.at(5, 5);
		for (int z = 4; z <= 6; z++) {
			keel = Math.max(keel, ground.at(5, z));
		}
		for (int z = 4; z <= 6; z++) {
			p.drop(5, keel - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
			p.drop(6, keel - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
			p.set(5, keel, z, Parts.stair(Blocks.SPRUCE_STAIRS, EAST));
			p.set(6, keel, z, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		}
		p.mark("start", 0, ground.at(0, 7), 7);
	}

	// ---------- стоянка ----------

	/** Навес, костёр с высоким дымом, четыре бревна. Костёр горит, хотя никого нет, а дрова разложены по толщине, как по линейке. */
	static void halt(Plan p, Plan.Ground ground) {
		p.glade(-9, -8, 8, 8, 34);
		int fire = Places.pad(p, ground, -1, -1, 1, 1, 3, Blocks.COBBLESTONE);
		p.set(0, fire - 1, 0, Blocks.HAY_BLOCK);     // от сена дым столбом: видно над лесом
		p.set(0, fire, 0, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, true));
		for (int i = 0; i < 3; i++) {
			Direction side = new Direction[]{EAST, SOUTH, WEST}[i], along = side.getClockWise();
			int bx = side.getStepX() * 3, bz = side.getStepZ() * 3, y = Math.max(ground.at(bx, bz), ground.at(bx + along.getStepX(), bz + along.getStepZ()));
			for (int w = 0; w <= 1; w++) {
				int x = bx + along.getStepX() * w, z = bz + along.getStepZ() * w;
				p.drop(x, y - 1, z, Blocks.COARSE_DIRT.defaultBlockState());
				p.set(x, y, z, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, along.getAxis()));
			}
		}
		// навес лицом к костру
		int y = Places.pad(p, ground, -4, -7, 4, -4, 5, Blocks.COARSE_DIRT);
		p.fill(-3, y - 1, -6, 3, y - 1, -5, FLOOR);
		for (int x = -4; x <= 4; x++) {
			p.set(x, y, -7, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.X));
			p.set(x, y + 1, -7, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
			p.set(x, y + 2, -6, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
			p.set(x, y + 3, -5, Parts.stair(Blocks.DARK_OAK_STAIRS, SOUTH));
			p.set(x, y + 3, -4, Lookouts.BEAM_X);
			p.set(x, y + 4, -4, Parts.slab(Blocks.DARK_OAK_SLAB, false));
			p.set(x, y + 3, -3, Parts.slab(Blocks.DARK_OAK_SLAB, true));
		}
		for (int x : new int[]{-4, 4}) {
			p.fill(x, y, -6, x, y + 1, -6, Lookouts.LOG);
			p.fill(x, y, -5, x, y + 2, -5, Lookouts.LOG);
			p.fill(x, y, -4, x, y + 2, -4, Lookouts.POLE);
		}
		p.set(0, y + 2, -4, hanging());
		Parts.bed(p, -3, y, -6, NORTH, Blocks.GREEN_BED);
		Parts.bed(p, -1, y, -6, NORTH, Blocks.BROWN_BED);
		p.chest(3, y, -6, Parts.barrel(SOUTH), Parts.loot("halt"));
		p.mark("chest", 3, y, -6);
		p.set(2, y, -6, Blocks.CRAFTING_TABLE);
		p.set(2, y + 1, -6, MugsBlock.of(4, 0));
		// между лежанками бочка со свечой, на досках половик
		p.set(-2, y, -6, Parts.barrel(Direction.UP));
		p.set(-2, y + 1, -6, Castle.candle(2, true));
		Parts.rug(p, 0, -6, 1, -5, y, Blocks.BROWN_CARPET);
		// поленница по толщине: от бревна до щепки, ряд к ряду
		Block[] sizes = {Blocks.SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_LOG, Blocks.SPRUCE_FENCE, Blocks.POTTED_DEAD_BUSH};
		int pile = Integer.MIN_VALUE;
		for (int z = -2; z <= 1; z++) {
			pile = Math.max(pile, ground.at(-7, z));
		}
		for (int i = 0; i < 4; i++) {
			p.drop(-7, pile - 1, i - 2, Blocks.COARSE_DIRT.defaultBlockState());
			BlockState one = i < 2 ? Parts.log(sizes[i], Direction.Axis.X) : sizes[i].defaultBlockState();
			p.fill(-7, pile, i - 2, -7, i == 3 ? pile : pile + 1, i - 2, one);
		}
		p.mark("start", 0, ground.at(0, 6), 6);
	}

	// ---------- лесной отрог с канатным спуском и началом тропы ----------

	/** Помост 9x7 на склоне с односкатным навесом, костром, канатный спуск вниз и короткая тропа со столбиками и картой. */
	static void ridge(Plan p, Plan.Ground ground) {
		int deck = Route.PERCH_DECK;
		p.glade(-6, -5, 6, 20, deck + 26);
		// опоры настила по краям и в середине длинных сторон
		for (int x : new int[]{-4, 0, 4}) {
			for (int z : new int[]{-3, 3}) {
				int base = Math.min(0, ground.at(x, z));
				p.drop(x, base - 1, z, Blocks.COBBLESTONE.defaultBlockState());
				p.set(x, base, z, Blocks.STONE_BRICKS);
				p.fill(x, base + 1, z, x, deck - 1, z, Lookouts.LOG);
			}
		}
		// обвязка и косынки под настилом
		for (int y : new int[]{4, deck - 1}) {
			for (int x = -3; x <= 3; x++) {
				if (x != 0) {
					p.set(x, y, -3, Lookouts.BEAM_X);
					p.set(x, y, 3, Lookouts.BEAM_X);
				}
			}
			for (int z = -2; z <= 2; z++) {
				p.set(-4, y, z, Lookouts.BEAM_Z);
				p.set(4, y, z, Lookouts.BEAM_Z);
			}
			for (int s : new int[]{-1, 1}) {
				for (int z : new int[]{-3, 3}) {
					p.set(s * 3, y - 1, z, Parts.bracket(Blocks.DARK_OAK_STAIRS, s > 0 ? EAST : WEST));
				}
				for (int x : new int[]{-4, 4}) {
					p.set(x, y - 1, s * 2, Parts.bracket(Blocks.DARK_OAK_STAIRS, s > 0 ? SOUTH : NORTH));
				}
			}
		}
		// настил и каменный очаг под костром
		p.fill(-4, deck, -3, 4, deck, 3, FLOOR);
		p.set(2, deck, 0, Blocks.COBBLESTONE);
		p.set(2, deck + 1, 0, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, false));

		// навес на западной половине помоста, открыт к костру и проходу на спуск
		for (int z = -3; z <= 3; z++) {
			p.set(-4, deck + 1, z, Parts.log(Blocks.SPRUCE_LOG, Direction.Axis.Z));
			p.set(-4, deck + 2, z, Parts.stair(Blocks.DARK_OAK_STAIRS, EAST));
			p.set(-3, deck + 3, z, Parts.stair(Blocks.DARK_OAK_STAIRS, EAST));
			p.set(-2, deck + 4, z, Parts.stair(Blocks.DARK_OAK_STAIRS, EAST));
			p.set(-1, deck + 4, z, Lookouts.BEAM_Z);
			p.set(-1, deck + 5, z, Parts.slab(Blocks.DARK_OAK_SLAB, false));
		}
		for (int z : new int[]{-3, 3}) {
			p.fill(-3, deck + 1, z, -3, deck + 2, z, Lookouts.LOG);
			p.fill(-2, deck + 1, z, -2, deck + 3, z, Lookouts.LOG);
			p.fill(-1, deck + 1, z, -1, deck + 3, z, Lookouts.POLE);
		}
		p.set(-1, deck + 3, -2, hanging());
		p.chest(-3, deck + 1, -2, Parts.barrel(EAST), Parts.loot("ridge"));
		p.mark("chest", -3, deck + 1, -2);
		p.set(-3, deck + 1, 0, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		p.set(-3, deck + 1, 1, Parts.stair(Blocks.SPRUCE_STAIRS, WEST));
		p.set(-3, deck + 1, 2, Parts.log(Blocks.STRIPPED_SPRUCE_LOG, Direction.Axis.Y));
		p.set(-3, deck + 2, 2, MugsBlock.of(2, 0));

		// перила по открытому краю, скамья у костра и угловой фонарь
		for (int x = 1; x <= 3; x++) {
			p.set(x, deck + 1, -3, FENCE);
			p.set(x, deck + 1, 3, FENCE);
		}
		for (int z = -3; z <= 2; z++) {
			p.set(4, deck + 1, z, FENCE);
		}
		p.fill(4, deck + 1, 3, 4, deck + 3, 3, FENCE);
		p.set(3, deck + 3, 3, FENCE);
		p.set(3, deck + 2, 3, hanging());
		p.set(2, deck + 1, 2, Parts.stair(Blocks.SPRUCE_STAIRS, SOUTH));
		p.set(1, deck + 1, 2, Parts.stair(Blocks.SPRUCE_STAIRS, SOUTH));

		// лестница к началу тропы на юге
		p.mark("deck", 0, deck + 1, 0);
		Parts.steps(p, ground, 0, deck + 1, 4, SOUTH, 0, Blocks.SPRUCE_STAIRS, Blocks.SPRUCE_PLANKS);
		BlockPos landing = p.marks.get("start");
		int landZ = landing == null ? 13 : landing.getZ();
		int endZ = landZ + 5;
		for (int z = landZ; z <= endZ; z++) {
			for (int x = -1; x <= 1; x++) {
				int gy = ground.at(x, z);
				p.drop(x, gy - 1, z, ROAD.pick(p.random));
				p.air(x, gy, z, x, gy + 3, z);
			}
		}
		// столбики тропы и щит с картой участка у подножия лестницы
		BlockState mark = StoryInit.WAYMARK.defaultBlockState().setValue(PropBlock.FACING, NORTH);
		for (int[] at : new int[][]{{-2, landZ + 1}, {2, landZ + 4}}) {
			int gy = ground.at(at[0], at[1]);
			p.drop(at[0], gy - 1, at[1], Blocks.COARSE_DIRT.defaultBlockState());
			p.air(at[0], gy, at[1], at[0], gy + 2, at[1]);
			p.set(at[0], gy, at[1], mark);
		}
		int boardY = ground.at(2, landZ);
		p.drop(2, boardY - 1, landZ, Blocks.COARSE_DIRT.defaultBlockState());
		p.fill(2, boardY, landZ, 2, boardY + 1, landZ, Lookouts.LOG);
		p.air(2, boardY, landZ + 1, 2, boardY + 2, landZ + 1);
		p.set(2, boardY + 1, landZ + 1, StoryInit.CHART.defaultBlockState().setValue(PropBlock.FACING, SOUTH));
		lantern(p, ground, -2, landZ, EAST);
		p.mark("start", 0, ground.at(0, landZ + 4), landZ + 4);

		// канатный спуск с северного края помоста
		zip(p, ground, 0, deck + 1, -3, NORTH, Route.SHORT);
	}
}
