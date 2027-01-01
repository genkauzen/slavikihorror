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
}
