package ru.slaviki.horror.intruder;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.home.AwningBlock;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.story.DeviceBlock;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;
import ru.slaviki.horror.story.build.PlacePiece;
import ru.slaviki.tests.story.BuildChecks;

/** Вышка глазами Intruder и руками двух игроков. В его пакете, потому что StairsAct.plan не открыт наружу. */
public final class TowerChecks {
	private TowerChecks() {
	}

	public static void run(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		AtomicInteger noises = new AtomicInteger();
		ServerPlayer inside = test.makeMockServerPlayerInLevel();
		ServerPlayer outside = test.makeMockServerPlayerInLevel();
		inside.setGameMode(GameType.SURVIVAL);
		outside.setGameMode(GameType.SURVIVAL);
		Noise.listen((world, at, source, loud) -> {
			if (source == inside || source == outside) {
				noises.incrementAndGet();
			}
		});
		try {
			towers(test, level, inside, outside, noises);
			slopes(test, level, inside);
			darkness(test, level, inside);
		} finally {
			// и при провале тоже: чужие тесты считают игроков на сервере
			level.getServer().getPlayerList().remove(inside);
			level.getServer().getPlayerList().remove(outside);
		}
		test.succeed();
	}

	private static void towers(GameTestHelper test, ServerLevel level, ServerPlayer inside, ServerPlayer outside, AtomicInteger noises) {
		for (int kind = 0; kind < 3; kind++) {
			int deck = 24;
			PlacePiece piece = BuildChecks.tower(level, kind, deck);
			BlockPos o = piece.origin;
			// восточное окно: три стекла в ширину и два в высоту
			BlockPos pane = o.offset(4, deck + 2, 0);
			BlockPos shutter = pane.east();
			Vec3 in = Vec3.atBottomCenterOf(o.offset(1, deck + 1, 0));
			inside.moveTo(in.x, in.y, in.z);
			Vec3 out = Vec3.atBottomCenterOf(o.offset(6, deck + 1, 0));
			outside.moveTo(out.x, out.y, out.z);
			boolean was = level.getBlockState(shutter).getValue(ShutterBlock.OPEN);
			noises.set(0);
			click(level, inside, pane);
			check(test, level, shutter, !was);
			test.assertTrue(noises.get() == 1, "скрип не услышан: " + noises.get());
			// второй снаружи руками закрывает то, что открыл первый
			level.getBlockState(shutter).useWithoutItem(level, outside, new BlockHitResult(Vec3.atCenterOf(shutter), Direction.EAST, shutter, false));
			check(test, level, shutter, was);
			// снаружи по стеклу и с Shift ничего не происходит
			click(level, outside, pane);
			inside.setShiftKeyDown(true);
			click(level, inside, pane);
			inside.setShiftKeyDown(false);
			check(test, level, shutter, was);
			test.assertTrue(level.getBlockState(shutter.above()).getValue(AwningBlock.TOP) && !level.getBlockState(shutter).getValue(AwningBlock.TOP), "петли ставни не сверху");

			// всё открыто: по одному проёму на сторону и дверь
			setAll(level, o, deck, true);
			House house = scan(level, o.offset(0, deck + 1, 0));
			test.assertTrue(house != null && house.contains(o.offset(1, deck + 1, 0)) && house.contains(o.offset(0, deck + 1, 0)), kind + ": комната не признана домом");
			long windows = house.openings.stream().filter(x -> x.kind() == House.Kind.WINDOW).count();
			test.assertTrue(windows == 4 && house.openings.size() == 5, kind + ": проёмы " + house.openings);
			test.assertTrue(house.openings.stream().allMatch(x -> x.floor() == o.getY() + deck + 1), kind + ": стоять не на мостике " + house.openings);
			setAll(level, o, deck, false);
			// тот же осмотр, но ставни уже закрыты: окон для него нет, осталась дверь
			test.assertTrue(house.open(level).size() == 1 && KnockAct.plan(level, inside, house, true, false) != null, kind + ": помнит окна за закрытыми ставнями " + house.open(level));
			House shut = scan(level, o.offset(0, deck + 1, 0));
			setAll(level, o, deck, true);
			test.assertTrue(shut.open(level).size() == 5, kind + ": осмотрел дом с закрытыми ставнями и не узнал окна, когда их открыли " + shut.open(level));
			setAll(level, o, deck, false);
			Vec3 eye = Vec3.atCenterOf(o.offset(1, deck + 2, 0));
			test.assertTrue(!Sight.clear(level, eye, Vec3.atCenterOf(o.offset(6, deck + 2, 0))), kind + ": закрытые ставни прозрачны");

			StairsAct act = StairsAct.plan(new Stage(level, inside, house, 3, 0, true, null));
			test.assertTrue(act != null, kind + ": StairsAct не нашёл люк или место под ним");
			Vec3 foot = act.stage(), top = act.top();
			test.assertTrue(foot.y < o.getY() + 3, kind + ": StairsAct начинает не с земли: " + foot.subtract(Vec3.atLowerCornerOf(o)));
			test.assertTrue(Math.hypot(top.x - (o.getX() - 5.5), top.z - (o.getZ() + 1.5)) < 2.6 && Math.abs(top.y - (o.getY() + deck - 2)) < 1.6,
					kind + ": стоит не под люком: " + top.subtract(Vec3.atLowerCornerOf(o)));
		}
	}

	/** Склоны и снег не мешают найти ступени до земли */
	private static void slopes(GameTestHelper test, ServerLevel level, ServerPlayer inside) {
		for (int slope = 0; slope < 4; slope++) {
			for (boolean snow : new boolean[]{false, true}) {
				PlacePiece piece = BuildChecks.tower(level, slope, snow);
				BlockPos room = piece.origin.above(25);
				inside.moveTo(room.getX() + .5, room.getY(), room.getZ() + .5);
				StairsAct act = StairsAct.plan(new Stage(level, inside, scan(level, room), 3, 0, true, null));
				String place = "склон " + slope + (snow ? " в снегу" : "");
				test.assertTrue(act != null, place + ": не нашёл ступеней до земли");
				// лес вплотную: ствол у стены вышки и ствол прямо перед лестницей
				Vec3 foot = act.stage(), out = foot.subtract(Vec3.atBottomCenterOf(piece.origin)).multiply(1, 0, 1).normalize();
				trunk(level, piece.origin.offset(10, 0, 0));
				trunk(level, BlockPos.containing(foot.add(out.scale(2))));
				test.assertTrue(StairsAct.plan(new Stage(level, inside, scan(level, room), 3, 0, true, null)) != null, place + ": дерево рядом сбило с толку");
			}
		}
	}

	private static void trunk(ServerLevel level, BlockPos at) {
		for (int y = -6; y < 22; y++) {
			if (level.getBlockState(at.above(y)).canBeReplaced()) {
				level.setBlock(at.above(y), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
			}
		}
	}

	/** Тёмная вышка почти неинтересна, факел и лампа одинаково зовут, а шум в темноте выдаёт */
	private static void darkness(GameTestHelper test, ServerLevel level, ServerPlayer inside) {
		PlacePiece piece = BuildChecks.tower(level, 0, 24);
		BlockPos room = piece.origin.above(25);
		inside.moveTo(room.getX() + .5, room.getY(), room.getZ() + .5);
		setAll(level, piece.origin, 24, true);
		House house = scan(level, room);
		Memory.Person person = new Memory.Person();
		person.litAt = person.loudAt = -100000;
		Stage stage = new Stage(level, inside, house, 3, 0, false, person);
		double dark = stage.drawn();
		level.setBlock(room, Blocks.TORCH.defaultBlockState(), 3);
		level.getChunkSource().getLightEngine().checkBlock(room);
		for (int i = 0; i < 200 && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, room) < 14; i++) {
			((net.minecraft.server.level.ThreadedLevelLightEngine) level.getChunkSource().getLightEngine()).tryScheduleUpdate();
			level.getServer().managedBlock(() -> true);
			java.util.concurrent.locks.LockSupport.parkNanos(5_000_000);
		}
		double lit = stage.drawn();
		setAll(level, piece.origin, 24, false);
		double shut = stage.drawn();
		person.litAt = -100000;
		person.loudAt = level.getGameTime();
		level.setBlock(room, Blocks.AIR.defaultBlockState(), 3);
		test.assertTrue(dark == .15 && lit == 1 && shut > .5 && shut < .7, "тянет: темно " + dark + ", факел " + lit + ", ставни закрыты " + shut);
	}

	private static void click(ServerLevel level, ServerPlayer player, BlockPos pos) {
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(pos), Direction.WEST, pos, false));
	}

	/** Все шесть створок восточного окна разом */
	private static void check(GameTestHelper test, ServerLevel level, BlockPos middle, boolean open) {
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(0, 0, -1), middle.offset(0, 1, 1))) {
			test.assertTrue(level.getBlockState(pos).getValue(ShutterBlock.OPEN) == open, "окно открылось не целиком: " + pos);
		}
	}

	private static void setAll(ServerLevel level, BlockPos o, int deck, boolean open) {
		for (BlockPos pos : BlockPos.betweenClosed(o.offset(-5, deck + 2, -5), o.offset(5, deck + 3, 5))) {
			if (level.getBlockState(pos).getBlock() instanceof ShutterBlock) {
				level.setBlock(pos, level.getBlockState(pos).setValue(ShutterBlock.OPEN, open), 2);
			}
		}
	}

	private static House scan(ServerLevel level, BlockPos home) {
		House.Scan scan = new House.Scan(level, home);
		for (int i = 0; i < 1000 && !scan.tick(200); i++) {
			// порциями, как в игре
		}
		return scan.result();
	}

	/** Сам доходит до генератора и глушит его */
	public static void power(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.STONE);
			}
		}
		BlockPos machine = test.absolutePos(new BlockPos(6, 2, 4));
		level.setBlock(machine, StoryInit.GENERATOR.defaultBlockState().setValue(DeviceBlock.FACING, Direction.WEST), 3);
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(machine.getX() + .5, machine.getY() + 12, machine.getZ() + 3.5);
		for (var part : java.util.List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, machine, new ItemStack(part));
		}
		Generator.insert(player, machine, new ItemStack(Items.COAL, 4));
		Generator.crank(player, machine);
		Towers.Tower tower = Towers.of(level).byDevice(machine);
		PowerAct act = PowerAct.plan(new Stage(level, player, null, 1, 0, true, null));
		boolean ready = tower.engine() && act != null;
		Intruder body = IntruderInit.TYPE.create(level);
		if (ready) {
			Vec3 from = test.absoluteVec(new Vec3(1.5, 2, 4.5));
			body.moveTo(from.x, from.y, from.z, -90, 0);
			body.setOnGround(true);
			act.begin(body);
			level.addFreshEntity(body);
		}
		wait(test, player, body, machine, tower, ready ? 260 : 0);
	}

	private static void wait(GameTestHelper test, ServerPlayer player, Intruder body, BlockPos machine, Towers.Tower tower, int left) {
		if (tower.engine() && left > 0) {
			test.runAfterDelay(5, () -> wait(test, player, body, machine, tower, left - 5));
			return;
		}
		boolean cut = !tower.engine() && tower.fuel > 0;
		String where = body.position().subtract(Vec3.atLowerCornerOf(machine)).toString();
		body.discard();
		test.getLevel().getServer().getPlayerList().remove(player);
		test.getLevel().setBlock(machine, Blocks.AIR.defaultBlockState(), 3);
		test.assertTrue(cut, "генератор всё ещё работает, Intruder в " + where);
		test.succeed();
	}

	/** Завели генератор - горит всё, выключатель гасит комнату и мостик, рубильник - всё */
	public static void lights(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		level.getDataStorage().set("slaviki_story_towers", new Towers());
		PlacePiece piece = BuildChecks.tower(level, 0, 24);
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		BlockPos machine = piece.mark("generator");
		player.moveTo(machine.getX(), machine.getY(), machine.getZ());
		// места далеко от игроков, поэтому вышка узнаёт о своих приборах отсюда, а не из загрузки мира
		for (String mark : new String[]{"generator", "terminal", "radio", "fuse", "switch"}) {
			net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.invoker().onLoad(level.getBlockEntity(piece.mark(mark)), level);
		}
		Towers towers = Towers.of(level);
		Towers.Tower tower = towers.byDevice(machine);
		for (var part : java.util.List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, machine, new ItemStack(part));
		}
		Generator.insert(player, machine, new ItemStack(Items.COAL, 4));
		Generator.crank(player, machine);
		int all = glowing(level, piece, false), lit = glowing(level, piece, true);
		boolean one = towers.byDevice(piece.mark("switch")) == tower && towers.byDevice(piece.mark("fuse")) == tower && towers.byDevice(piece.mark("terminal")) == tower;
		towers.toggle(level, tower, piece.mark("switch"));
		int dark = glowing(level, piece, true);
		towers.toggle(level, tower, piece.mark("switch"));
		int again = glowing(level, piece, true);
		towers.pull(level, tower);
		int none = glowing(level, piece, true);
		level.getServer().getPlayerList().remove(player);
		test.assertTrue(one, "приборы вышки попали в разные сети");
		test.assertTrue(all >= 7 && lit == all, "горит " + lit + " из " + all);
		test.assertTrue(dark < all && dark > 0 && again == all && none == 0, "после выключателя " + dark + ", обратно " + again + ", без рубильника " + none);
		test.succeed();
	}

	private static int glowing(ServerLevel level, PlacePiece piece, boolean lit) {
		int count = 0;
		for (BlockPos pos : BlockPos.betweenClosed(piece.origin.offset(-12, -2, -12), piece.origin.offset(12, 40, 12))) {
			var state = level.getBlockState(pos);
			if (state.getBlock() instanceof net.minecraft.world.level.block.CopperBulbBlock && (!lit || state.getValue(net.minecraft.world.level.block.CopperBulbBlock.LIT))) {
				count++;
			}
		}
		return count;
	}
}
