package ru.slaviki.horror.intruder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;
import ru.slaviki.horror.home.WardrobeSpace;

/** Шкаф и охота: вечер 1 января 2027, замок. Двое молчали в одном шкафу пять минут, а он вытащил одного с трёх блоков */
public class ClosetTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(3, 2, 6);

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, double x) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = test.absoluteVec(new Vec3(AT.getX() + x, AT.getY() + WardrobeSpace.FLOOR / 16, AT.getZ() + .55));
		player.moveTo(pos.x, pos.y, pos.z, 180, 0);
		for (int i = 0; i < 70; i++) {
			player.tick();      // проходит неуязвимость после входа
		}
		return player;
	}

	private static WardrobeEntity room(GameTestHelper test) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.STONE);
			}
		}
		WardrobeBlock block = (WardrobeBlock) HomeInit.WARDROBES.values().iterator().next();
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				test.setBlock(AT.offset(x, y, 0), block.partState(Direction.NORTH, x, y));
			}
		}
		return (WardrobeEntity) test.getLevel().getBlockEntity(test.absolutePos(AT));
	}

	private static Intruder hunter(GameTestHelper test, BlockPos at, ServerPlayer target) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		body.moveTo(pos.x, pos.y, pos.z, 0, 0);
		test.getLevel().addFreshEntity(body);
		new HuntAct(Stage.of(test.getLevel(), target, null, true), body.position()).begin(body);
		return body;
	}

	private static void leave(GameTestHelper test, Intruder body, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			Hiding.leave(player);
			test.getLevel().getServer().getPlayerList().remove(player);
		}
		body.discard();
	}

	/** Двое толкаются плечами и молчат: ни толчки, ни хлопок дверцы человека не выдают */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 420, skyAccess = true)
	public void twoSilentInOneCloset(GameTestHelper test) {
		room(test);
		ServerPlayer first = player(test, .5), second = player(test, 1.5);
		Intruder[] body = {null};
		long[] tick = {0};
		test.onEachTick(() -> {
			if (++tick[0] == 3) {
				test.assertTrue(Hiding.of(first) != null && Hiding.of(second) != null, "не спрятались");
				body[0] = hunter(test, new BlockPos(4, 2, 2), first);
			}
			if (body[0] == null) {
				return;
			}
			if (tick[0] % 7 == 0) {
				first.gameEvent(net.minecraft.world.level.gameevent.GameEvent.STEP);      // тесно: сервер считает такой толчок шагом
			}
			test.assertTrue(body[0].act() == null || !IntruderTestAccess.holds(body[0].act()) && Hiding.of(first) != null, "вытащил молчащего: " + body[0].act());
			if (tick[0] == 390) {
				test.assertTrue(first.isAlive() && second.isAlive(), "кто-то погиб");
				leave(test, body[0], first, second);
				body[0] = null;
				test.succeed();
			}
		});
	}

	/** Скрип своей дверцы - шорох, а не голос */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, skyAccess = true)
	public void creakIsNotVoice(GameTestHelper test) {
		room(test);
		ServerPlayer first = player(test, .5);
		test.runAfterDelay(3, () -> {
			Intruder body = hunter(test, new BlockPos(4, 2, 3), first);
			HuntAct act = (HuntAct) body.act();
			body.senses().heard(first.position(), first, 12, Noise.Kind.DOOR);
			test.assertTrue(!act.talking(Hiding.of(first)), "скрип принял за голос");
			body.senses().heard(first.position(), first, 24, Noise.Kind.VOICE);
			test.assertTrue(act.talking(Hiding.of(first)), "не узнал голоса вплотную");
			leave(test, body, first);
			test.succeed();
		});
	}

	/** Заговорил при нём - вытащит, но вплотную, через распахнутые дверцы, и не раньше, чем его лицо стало видно */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 500, skyAccess = true)
	public void pullsOnlyUpClose(GameTestHelper test) {
		WardrobeEntity wardrobe = room(test);
		ServerPlayer first = player(test, .5);
		IntruderTestAccess.struck(test.getLevel(), first);
		Memory.Person person = Memory.of(test.getLevel()).person(first);
		person.resetNight(test.getLevel());
		person.pulled = true; // здесь проверяем повторный захват
		Intruder[] body = {null};
		long[] tick = {0}, wide = {0, 0};
		test.onEachTick(() -> {
			if (++tick[0] == 3) {
				body[0] = hunter(test, new BlockPos(4, 2, 2), first);
			}
			if (body[0] == null) {
				return;
			}
			if (tick[0] % 10 == 0 && Hiding.of(first) != null) {
				body[0].senses().heard(first.position(), first, 24, Noise.Kind.VOICE);
			}
			if (wide[0] == 0 && wardrobe.open(0) > .5f) {
				wide[0] = tick[0];
			}
			if (wide[1] == 0 && body[0].act() != null && IntruderTestAccess.holds(body[0].act())) {
				wide[1] = tick[0];
				double gap = body[0].distanceTo(first);
				test.assertTrue(gap < 2.4, "схватил с " + gap);
				test.assertTrue(wide[0] > 0 && wide[1] - wide[0] >= 7, "дверцы открылись в тот же миг: " + wide[0] + " и " + wide[1]);
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(wide[1] > 0, "не вытащил заговорившего, " + (body[0] != null && body[0].act() instanceof HuntAct act ? act.state() : "нет"));
			leave(test, body[0], first);
		});
	}

	/** Сквозь стену и закрытую дверь рук не тянет */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 60, skyAccess = true)
	public void neverGrabsThroughWall(GameTestHelper test) {
		room(test);
		ServerPlayer first = player(test, .5);
		Vec3 pos = test.absoluteVec(new Vec3(3.5, 2, 1.5));
		first.moveTo(pos.x, pos.y, pos.z);
		for (int x = 2; x < 6; x++) {
			for (int y = 2; y < 5; y++) {
				test.setBlock(x, y, 2, Blocks.STONE);
			}
		}
		Intruder body = hunter(test, new BlockPos(3, 2, 3), first);
		test.assertTrue(body.distanceTo(first) < 2.1, "далеко: " + body.distanceTo(first));
		test.assertTrue(!body.act().catchIfClose(first), "схватил сквозь стену");
		leave(test, body, first);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void firstPullLetsGo(GameTestHelper test) {
		room(test);
		ServerPlayer first = player(test, .5);
		Intruder body = hunter(test, new BlockPos(4, 2, 4), first);
		boolean[] out = {false};
		Hiding.Spot spot = new Hiding.Spot(first.blockPosition(), first.position(), .5f, p -> out[0] = true);
		Hiding.enter(first, spot);
		Act act = body.act();
		for (int i = 1; i < 38; i++) test.assertTrue(!act.opens(spot, i), "слишком рано");
		test.assertTrue(act.opens(spot, 58), "не открыл");
		test.assertTrue(!act.dragOut(first) && out[0] && !act.holding() && act.leaves() && Hiding.of(first) == null, "не отпустил");
		leave(test, body, first);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void newCoversReleaseTheirOccupant(GameTestHelper test) {
		room(test);
		ServerPlayer first = player(test, .5);
		var level = test.getLevel();
		var use = net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker();
		BlockPos base = test.absolutePos(new BlockPos(3, 2, 3));
		for (String id : java.util.List.of("locker", "cloth_table", "crate")) {
			var block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("slaviki_hide", id));
			var state = block.defaultBlockState();
			level.setBlock(base, state, 3);
			block.setPlacedBy(level, base, state, first, block.asItem().getDefaultInstance());
			first.setPos(Vec3.atBottomCenterOf(base.north()));
			first.setShiftKeyDown(true);
			BlockPos part = id.equals("locker") ? base.above() : base;
			var hit = new net.minecraft.world.phys.BlockHitResult(part.getCenter(), Direction.NORTH, part, false);
			use.interact(first, level, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
			test.assertTrue(Hiding.occupied(level, base) && Hiding.of(first) != null, "не вошёл в " + id);
			test.assertTrue(level.noCollision(first, first.getBoundingBox()), "застрял в " + id);
			first.setShiftKeyDown(false);
			use.interact(first, level, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
			test.assertTrue(Hiding.of(first) == null && first.blockPosition().equals(base.north()), "не вышел из " + id);
			level.removeBlock(base, false);
			test.assertTrue(level.isEmptyBlock(base.above()), "остался верх " + id);
		}
		level.getServer().getPlayerList().remove(first);
		test.succeed();
	}

	private static void local(GameTestHelper test, LocalAct.Scene scene) {
		var level = test.getLevel();
		room(test);
		ServerPlayer first = player(test, .5);
		BlockPos door = test.absolutePos(new BlockPos(2, 2, 2));
		var vehicle = scene == LocalAct.Scene.GARAGE || scene == LocalAct.Scene.HANDLES
				? ru.slaviki.horror.ride.Vehicles.spawn(level, "rover", test.absolutePos(new BlockPos(4, 2, 3)), 0, false, 0, false) : null;
		if (scene == LocalAct.Scene.HANDLES) test.assertTrue(first.startRiding(vehicle, true), "не сел");
		if (scene == LocalAct.Scene.TRAIN || scene == LocalAct.Scene.FLATS) {
			var state = Blocks.OAK_DOOR.defaultBlockState();
			level.setBlock(door, state, 18);
			level.setBlock(door.above(), state.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
					net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 18);
		}
		if (scene == LocalAct.Scene.CLASS) level.setBlock(door, Blocks.SPRUCE_STAIRS.defaultBlockState(), 3);
		if (scene == LocalAct.Scene.AISLE) level.setBlock(door, Blocks.BOOKSHELF.defaultBlockState(), 3);
		var area = new net.minecraft.world.phys.AABB(door).inflate(9);
		var before = level.getEntitiesOfClass(ru.slaviki.horror.hide.Prop.class, area);
		Act act = Trick.of(scene.id()).plan().apply(Stage.of(level, first, null, true));
		test.assertTrue(act != null, "нет плана " + scene);
		Intruder body = IntruderInit.TYPE.create(level);
		body.setPos(act.entry());
		level.addFreshEntity(body);
		act.begin(body);
		act.step();
		test.assertTrue(body.isInvisible() && act.fear() > 0, "нет предупреждения " + scene);
		boolean shown = false, opened = false;
		for (int i = 0; i < 800 && !body.isRemoved(); i++) {
			act.step();
			shown |= act.fear() >= .5f;
			if (scene == LocalAct.Scene.TRAIN) opened |= level.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.OPEN);
		}
		test.assertTrue(shown && body.isRemoved(), "не сыграл до конца " + scene);
		if (scene == LocalAct.Scene.TRAIN) test.assertTrue(opened && !level.getBlockState(door).getValue(net.minecraft.world.level.block.DoorBlock.OPEN), "дверь не вернулась");
		act.undo();
		test.assertTrue(level.getEntitiesOfClass(ru.slaviki.horror.hide.Prop.class, area).equals(before), "остался реквизит " + scene);
		first.stopRiding();
		if (vehicle != null) vehicle.discard();
		leave(test, body, first);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localTrain(GameTestHelper test) { local(test, LocalAct.Scene.TRAIN); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localFlats(GameTestHelper test) { local(test, LocalAct.Scene.FLATS); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localClass(GameTestHelper test) { local(test, LocalAct.Scene.CLASS); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localChimney(GameTestHelper test) { local(test, LocalAct.Scene.CHIMNEY); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localGarage(GameTestHelper test) { local(test, LocalAct.Scene.GARAGE); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localAisle(GameTestHelper test) { local(test, LocalAct.Scene.AISLE); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localHandles(GameTestHelper test) { local(test, LocalAct.Scene.HANDLES); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localWhiteout(GameTestHelper test) { local(test, LocalAct.Scene.WHITEOUT); }

	@GameTest(template = EMPTY_STRUCTURE, skyAccess = true)
	public void localSquelch(GameTestHelper test) { local(test, LocalAct.Scene.SQUELCH); }
}
