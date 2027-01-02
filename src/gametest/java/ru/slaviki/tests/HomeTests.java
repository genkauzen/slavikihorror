package ru.slaviki.tests;

import java.util.List;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.api.Hiding;
import ru.slaviki.horror.home.Comeback;
import ru.slaviki.horror.home.Corpse;
import ru.slaviki.horror.home.HatchBlock;
import ru.slaviki.horror.home.HomeHiding;
import ru.slaviki.horror.home.HomeInit;
import ru.slaviki.horror.home.MudBlock;
import ru.slaviki.horror.home.RareMobs;
import ru.slaviki.horror.home.ShutterBlock;
import ru.slaviki.horror.home.Sleep;
import ru.slaviki.horror.home.WardrobeBlock;
import ru.slaviki.horror.home.WardrobeEntity;
import ru.slaviki.horror.home.WardrobeSpace;
import ru.slaviki.horror.home.Wardrobes;
import ru.slaviki.horror.home.Wood;
import ru.slaviki.horror.api.Noise;
import ru.slaviki.horror.intruder.IntruderTestAccess;
import ru.slaviki.horror.intruder.Act;
import ru.slaviki.horror.intruder.HuntAct;
import ru.slaviki.horror.intruder.Intruder;
import ru.slaviki.horror.intruder.IntruderInit;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.intruder.Stage;

/** Шкаф, кровать, ставни, люк, тело, возвращение, сон, редкие мобы */
public class HomeTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(2, 2, 3);

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		player.moveTo(pos.x, pos.y, pos.z);
		return player;
	}

	/** Игрок по тому же UUID: после возрождения это новый объект */
	private static ServerPlayer now(GameTestHelper test, ServerPlayer player) {
		return test.getLevel().getServer().getPlayerList().getPlayer(player.getUUID());
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			ServerPlayer live = now(test, player);
			if (live != null) {
				disconnect(test, live);
			}
		}
	}

	private static void disconnect(GameTestHelper test, ServerPlayer player) {
		var server = test.getLevel().getServer();
		ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.connection, server);
		server.getPlayerList().remove(player);
	}

	private static void floor(GameTestHelper test) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				test.setBlock(x, 1, z, Blocks.STONE);
			}
		}
	}

	/** Шкаф фасадом на север: занимает at..at+1 по x, два блока вверх. Дверцы закрыты. */
	private static WardrobeEntity wardrobe(GameTestHelper test, BlockPos at) {
		WardrobeBlock block = (WardrobeBlock) HomeInit.WARDROBES.get(Wood.OAK);
		for (int x = 0; x < 2; x++) {
			for (int y = 0; y < 2; y++) {
				test.setBlock(at.offset(x, y, 0), block.partState(Direction.NORTH, x, y));
			}
		}
		return (WardrobeEntity) test.getLevel().getBlockEntity(test.absolutePos(at));
	}

	/** Поставить игрока в точку шкафа (блоки от управляющего угла) */
	private static void stand(GameTestHelper test, ServerPlayer player, BlockPos at, double x, double z) {
		Vec3 pos = test.absoluteVec(new Vec3(at.getX() + x, at.getY() + WardrobeSpace.FLOOR / 16, at.getZ() + z));
		player.moveTo(pos.x, pos.y, pos.z, 0, 0);
	}

	private static double flat(GameTestHelper test, ServerPlayer player, BlockPos at) {
		Vec3 centre = test.absoluteVec(Vec3.atBottomCenterOf(at));
		return Math.hypot(player.getX() - centre.x, player.getZ() - centre.z);
	}

	private static BlockHitResult hit(GameTestHelper test, BlockPos at) {
		BlockPos pos = test.absolutePos(at);
		return new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false);
	}

	private static InteractionResult use(GameTestHelper test, ServerPlayer player, BlockPos at) {
		return UseBlockCallback.EVENT.invoker().interact(player, player.level(), InteractionHand.MAIN_HAND, hit(test, at));
	}

	// ---------- 1. шкаф ----------

	@GameTest(template = EMPTY_STRUCTURE)
	public void wardrobeItemUseKeepsRightClick(GameTestHelper test) {
		test.assertTrue(!WardrobeSpace.doorInput(true, false, false), "вещь в руке перехватывает дверца");
		test.assertTrue(WardrobeSpace.doorInput(true, true, false), "пустая рука не управляет дверью");
		test.assertTrue(WardrobeSpace.doorInput(true, false, true), "Shift+ПКМ не управляет дверью");
		test.assertTrue(WardrobeSpace.doorInput(false, false, false), "снаружи пропало управление дверьми");
		test.succeed();
	}

	/** Заходят ногами: закрытая дверца не пускает, открытая пускает; прикрыл рукой - спрятан */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
	public void wardrobeWalkInAndPullShut(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 3);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		ServerPlayer friend = player(test, at.north().west());
		ServerPlayer far = player(test, new BlockPos(0, 2, 0));
		Vec3 away = test.absoluteVec(new Vec3(.5, 2, -6));
		far.moveTo(away.x, away.y, away.z);
		stand(test, player, at, 1.5, -.6);
		player.setPos(player.getX(), player.getY() - WardrobeSpace.FLOOR / 16, player.getZ());
		player.move(MoverType.SELF, new Vec3(0, -.1, 0));
		player.move(MoverType.SELF, new Vec3(0, -.05, 1.6));
		test.assertTrue(!WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(), player.position()), "прошёл сквозь закрытую дверцу");
		test.assertTrue(!wardrobe.click(far, 1), "щелчок издалека");
		test.assertTrue(wardrobe.click(player, 1), "щелчок не принят");
		test.runAfterDelay(15, () -> {
			test.assertTrue(wardrobe.open(1) == 1 && wardrobe.open(0) == 0, "створка не открылась: " + wardrobe.open(1));
			test.assertTrue(!test.getBlockState(at.offset(1, 0, 0)).getValue(WardrobeBlock.SHUT), "стенка осталась");
			// обычным шагом, с притяжением: порожек и верх проёма не цепляют
			for (int step = 0; step < 12; step++) {
				player.move(MoverType.SELF, new Vec3(0, -.08, .13));
			}
			test.assertTrue(player.getBbHeight() > 1.7f, "вошёл не стоя");
			test.assertTrue(WardrobeSpace.inside(wardrobe.getBlockPos(), wardrobe.facing(), player.position()),
					"не вошёл ногами: " + player.position().subtract(Vec3.atLowerCornerOf(wardrobe.getBlockPos())));
			test.assertTrue(player.level().noCollision(player), "застрял в шкафу");
			test.assertTrue(Hiding.of(player) == null, "спрятан при открытой дверце");
		});
		test.onEachTick(() -> {
			if (test.getTick() > 16 && test.getTick() <= 30) {
				wardrobe.pull(player, 1, 0);
			}
		});
		test.runAfterDelay(19, () -> test.assertTrue(!wardrobe.pull(friend, 1, 1) && !wardrobe.click(friend, 1), "створку вырвали из руки"));
		test.runAfterDelay(34, () -> {
			test.assertTrue(wardrobe.open(1) == 0, "рукой не закрыл: " + wardrobe.open(1));
			Hiding.Spot spot = Hiding.of(player);
			test.assertTrue(spot != null && spot.muffle() == Wardrobes.MUFFLE && spot.block().equals(wardrobe.getBlockPos()), "Hiding не знает: " + spot);
			test.assertTrue(Hiding.of(friend) == null, "друг снаружи тоже спрятан");
			// выход посреди: кто держал, вышел из игры
			wardrobe.pull(friend, 0, 1);
			disconnect(test, friend);
		});
		test.runAfterDelay(50, () -> {
			float left = wardrobe.open(0);
			test.assertTrue(wardrobe.click(player, 0), "створка осталась в руке вышедшего: " + left);
			leave(test, player, far);
			test.succeed();
		});
	}

	/** Обе створки много раз подряд: щелчок открывает и закрывает до конца, отпущенную сразу берёт другой, распахнутая не уходит в соседнюю стену */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
	public void wardrobeOpensClosesRepeatedly(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 3);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		ServerPlayer friend = player(test, at.north().east());
		float[] wants = {1, 0, 1, 0};
		for (int side = 0; side < 2; side++) {
			test.assertTrue(wardrobe.click(player, side), "щелчок не принят: " + side);
		}
		for (int i = 0; i < wants.length; i++) {
			int round = i;
			test.runAfterDelay(13 * (i + 1), () -> {
				for (int side = 0; side < 2; side++) {
					float open = wardrobe.open(side);
					boolean shut = test.getBlockState(at.offset(side, 0, 0)).getValue(WardrobeBlock.SHUT);
					test.assertTrue(open == wants[round], "круг " + round + ", створка " + side + ": " + open);
					test.assertTrue(shut == (wants[round] == 0), "круг " + round + ", стенка " + side + ": " + shut);
					if (round + 1 < wants.length) {
						test.assertTrue(wardrobe.click(player, side), "щелчок не принят: круг " + round + ", створка " + side);
					}
				}
			});
		}
		test.runAfterDelay(13 * wants.length + 2, () -> {
			// тянул и отпустил: створка свободна сразу, а не через LOST
			test.assertTrue(wardrobe.pull(player, 0, .5f), "не взялся");
			test.assertTrue(!wardrobe.pull(friend, 0, 1), "створку вырвали из руки");
			test.assertTrue(!wardrobe.pull(friend, 0, Float.NaN), "отпустил чужую");
			test.assertTrue(wardrobe.pull(player, 0, Float.NaN), "не отпустил");
			test.assertTrue(wardrobe.pull(friend, 0, 1), "отпущенную не взять");
			for (int side = 0; side < 2; side++) {
				Vec3 local = WardrobeSpace.local(wardrobe.getBlockPos(), wardrobe.facing(),
						WardrobeSpace.door(wardrobe.getBlockPos(), wardrobe.facing(), side, 1));
				test.assertTrue(local.x >= 0 && local.x <= 2, "распахнутая створка " + side + " ушла в стену: " + local);
			}
			leave(test, player, friend);
			test.succeed();
		});
	}

	/** Прикрыто не до конца: в щель меньше трети не видно, шире - видно */
	@GameTest(template = EMPTY_STRUCTURE)
	public void wardrobePartlyShut(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 3);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		stand(test, player, at, 1.5, .55);
		Vec3 eye = test.absoluteVec(new Vec3(4.5, 3.6, .5));
		wardrobe.set(1, .2f);
		test.runAfterDelay(2, () -> {
			test.assertTrue(Hiding.of(player) != null, "приоткрытая на .2 должна прятать");
			test.assertTrue(!Sight.clear(test.getLevel(), eye, player.getEyePosition()), "сквозь прикрытую видно");
			wardrobe.set(1, .5f);
		});
		test.runAfterDelay(4, () -> {
			test.assertTrue(Hiding.of(player) == null, "открытая наполовину всё ещё прячет");
			test.assertTrue(Sight.clear(test.getLevel(), eye, player.getEyePosition()), "в открытую не видно");
			leave(test, player);
			test.succeed();
		});
	}

	/** Двое внутри, вытаскивают одного, потом смерть, поломка и перезагрузка */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
	public void wardrobeHoldsTwoAndCleansUp(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 3);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer first = player(test, at.north());
		ServerPlayer second = player(test, at.north().east());
		stand(test, first, at, .5, .55);
		stand(test, second, at, 1.5, .55);
		test.runAfterDelay(2, () -> {
			test.assertTrue(Hiding.of(first) != null && Hiding.of(second) != null, "двое не поместились");
			test.assertTrue(first.level().noCollision(first) && second.level().noCollision(second), "двоим тесно");
			Hiding.expel(first);
		});
		test.runAfterDelay(8, () -> {
			test.assertTrue(wardrobe.open(0) == 1 && wardrobe.open(1) == 1, "дверцы не распахнулись");
			test.assertTrue(flat(test, first, at) > .5 && first.getZ() < wardrobe.getBlockPos().getZ(), "не выставили наружу");
			test.assertTrue(Hiding.of(first) == null && Hiding.of(second) == null, "настежь, а спрятаны");
			wardrobe.set(0, 0);
			wardrobe.set(1, 0);
			stand(test, first, at, .5, .55);
		});
		test.runAfterDelay(10, () -> {
			// перезагрузка мира: углы в сохранении
			wardrobe.set(1, .2f);
			var registries = test.getLevel().registryAccess();
			var loaded = BlockEntity.loadStatic(wardrobe.getBlockPos(), wardrobe.getBlockState(), wardrobe.saveWithFullMetadata(registries), registries);
			test.assertTrue(loaded instanceof WardrobeEntity copy && copy.open(0) == 0 && copy.open(1) == .2f, "углы не пережили сохранение");
			first.kill();
		});
		test.runAfterDelay(13, () -> {
			test.assertTrue(Hiding.of(first) == null && Hiding.of(second) != null, "смерть одного задела другого");
			test.destroyBlock(at.offset(1, 1, 0));
		});
		test.runAfterDelay(16, () -> {
			for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(1, 1, 0))) {
				test.assertTrue(test.getBlockState(pos).isAir(), "остался кусок шкафа: " + pos);
			}
			test.assertTrue(Hiding.of(second) == null, "шкаф сломан, а он прячется");
			int dropped = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(at)).inflate(3),
					item -> item.getItem().is(HomeInit.WARDROBES.get(Wood.OAK).asItem())).stream().mapToInt(item -> item.getItem().getCount()).sum();
			test.assertTrue(dropped == 1, "выпало шкафов: " + dropped);
			leave(test, first, second);
			test.succeed();
		});
	}

	/** Ставится предметом целиком, в творческом ломается целиком без добычи */
	@GameTest(template = EMPTY_STRUCTURE)
	public void wardrobePlacesWhole(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 3);
		ServerPlayer player = player(test, at.north(2));
		player.setGameMode(GameType.CREATIVE);
		player.setYRot(0);
		ItemStack item = new ItemStack(HomeInit.WARDROBES.get(Wood.OAK));
		player.setItemInHand(InteractionHand.MAIN_HAND, item);
		BlockPos floor = test.absolutePos(at.below());
		item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(floor).add(0, .5, 0), Direction.UP, floor, false)));
		for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(1, 1, 0))) {
			test.assertTrue(test.getBlockState(pos).getBlock() instanceof WardrobeBlock, "не весь встал: " + pos);
		}
		test.assertTrue(test.getBlockEntity(at) instanceof WardrobeEntity, "нет блок-сущности");
		player.gameMode.destroyBlock(test.absolutePos(at.offset(1, 1, 0)));
		for (BlockPos pos : BlockPos.betweenClosed(at, at.offset(1, 1, 0))) {
			test.assertTrue(test.getBlockState(pos).isAir(), "остался кусок: " + pos);
		}
		test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(at)).inflate(3)).isEmpty(), "в творческом выпало");
		leave(test, player);
		test.succeed();
	}

	/** Звук от самого игрока: Noise доходит только до того Intruder, что на сцене у режиссёра, а это слышит любой */
	private static void voice(GameTestHelper test, ServerPlayer player) {
		IntruderTestAccess.speaks(player, 24);
	}

	private static Intruder hunter(GameTestHelper test, BlockPos at, ServerPlayer target) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		body.moveTo(pos.x, pos.y, pos.z, 0, 0);
		new HuntAct(Stage.of(test.getLevel(), target, null, true), pos).begin(body);
		test.getLevel().addFreshEntity(body);
		return body;
	}

	/** Заговорил в шкафу, а он в нескольких шагах: найдёт */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wardrobe_near", timeoutTicks = 300, skyAccess = true)
	public void talkingNearHimGetsFound(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 4);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		stand(test, player, at, 1, .55);
		for (int i = 0; i < 70; i++) {
			player.tick();
		}
		Intruder body = hunter(test, new BlockPos(4, 2, 0), player);
		test.runAfterDelay(3, () -> {
			test.assertTrue(Hiding.of(player) != null, "не спрятан");
			Noise.make(test.getLevel(), player.getEyePosition(), player, 20);
			voice(test, player);
			test.assertTrue(Math.abs(Wardrobes.loudness(player) - 20 * Wardrobes.MUFFLE) < .01, "шкала не слышит: " + Wardrobes.loudness(player));
		});
		test.succeedWhen(() -> {
			test.assertTrue(Hiding.of(player) == null, "не нашёл говорящего: " + body.position().distanceTo(player.position()));
			test.assertTrue(wardrobe.open(0) > .9f && wardrobe.open(1) > .9f, "вытащил сквозь дверцы");
			body.discard();
			leave(test, player);
		});
	}

	/** Шкала показывает место: шум друга в той же комнате засчитан, за стеной нет */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_din", timeoutTicks = 200, skyAccess = true)
	public void friendNoiseCounts(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 5);
		wardrobe(test, at);
		ServerPlayer player = player(test, at.north()), friend = player(test, new BlockPos(3, 2, 1));
		stand(test, player, at, 1, .55);
		test.runAfterDelay(3, () -> {
			Hiding.Spot spot = Hiding.of(player);
			test.assertTrue(spot != null, "не спрятан");
			Noise.make(test.getLevel(), friend.getEyePosition(), friend, 24);
			var open = ru.slaviki.horror.home.DinTestAccess.measure(player, spot);
			test.assertTrue(open.loud() > 8 && open.friend().equals(friend.getGameProfile().getName()), "друг рядом шумит, а шкала молчит: " + open);
			for (int x = 0; x < 7; x++) {
				for (int y = 2; y < 6; y++) {
					test.setBlock(new BlockPos(x, y, 3), net.minecraft.world.level.block.Blocks.STONE);
				}
			}
			var wall = ru.slaviki.horror.home.DinTestAccess.measure(player, spot);
			test.assertTrue(wall.friend().isEmpty(), "друг за стеной, а засчитан: " + wall);
			leave(test, player);
			leave(test, friend);
			test.succeed();
		});
	}

	/** Сидит тихо, и никто не видел, как он залез: не вытащат, сколько бы он ни стоял рядом */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wardrobe_silent", timeoutTicks = 700, skyAccess = true)
	public void silenceIsSafe(GameTestHelper test) {
		ServerPlayer player = hidden(test);
		Intruder[] body = new Intruder[1];
		test.runAfterDelay(5, () -> body[0] = hunter(test, new BlockPos(4, 2, 0), player));
		test.onEachTick(() -> test.assertTrue(body[0] == null || Hiding.of(player) != null && player.isAlive(), "вытащил молчащего на тике " + test.getTick()));
		test.runAfterDelay(620, () -> {
			body[0].discard();
			body[0] = null;      // в этот же тик проверка выше ещё сработает, а игрока уже нет
			leave(test, player);
			test.succeed();
		});
	}

	/** Один шорох только приводит его к дверце. Второй, когда он уже слушает, - конец */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wardrobe_rustle", timeoutTicks = 700, skyAccess = true)
	public void secondRustleGivesAway(GameTestHelper test) {
		ServerPlayer player = hidden(test);
		int[] near = new int[1];
		boolean[] again = new boolean[1];
		Intruder[] body = new Intruder[1];
		test.runAfterDelay(5, () -> body[0] = hunter(test, new BlockPos(4, 2, 1), player));
		test.runAfterDelay(10, () -> IntruderTestAccess.hears(body[0], player, 7));
		test.onEachTick(() -> {
			if (body[0] == null || again[0]) {
				return;
			}
			test.assertTrue(Hiding.of(player) != null, "вытащил по первому шороху на тике " + test.getTick());
			near[0] = body[0].act() instanceof HuntAct act && act.state().startsWith("LISTEN") && body[0].position().distanceTo(player.position()) < 2.6 ? near[0] + 1 : 0;
			if (near[0] == 30) {
				again[0] = true;
				IntruderTestAccess.hears(body[0], player, 12);      // тише пяти блоков сквозь доски - это ещё не человек
			}
		});
		test.succeedWhen(() -> {
			test.assertTrue(again[0], "не пришёл на шорох: " + (body[0] == null ? "" : body[0].position().distanceTo(player.position())));
			test.assertTrue(Hiding.of(player) == null, "не понял по второму шороху");
			body[0].discard();
			leave(test, player);
		});
	}

	/** Игрок в закрытом шкафу, которого никто не видел */
	private static ServerPlayer hidden(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 4);
		wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		stand(test, player, at, 1, .55);
		for (int i = 0; i < 70; i++) {
			player.tick();
		}
		return player;
	}

	/** Трюк у дома, не охота: в ранние дни постоит и уйдёт, в поздние перейдёт в охоту. Подсказка режиссёра голосом не считается. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wardrobe_near", timeoutTicks = 500, skyAccess = true)
	public void tricksAtTheHouseOverhear(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(3, 2, 4);
		WardrobeEntity wardrobe = wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		stand(test, player, at, 1, .55);
		var level = test.getLevel();
		long time = level.getDayTime();
		level.setDayTime(18000);
		Act[] early = {listener(test, new BlockPos(4, 2, 0), player)};
		Act[] late = new Act[1];
		test.runAfterDelay(8, () -> {
			test.assertTrue(!early[0].leaves() && early[0].followUp() == null, "сорвался без голоса");
			voice(test, player);
		});
		test.runAfterDelay(20, () -> test.assertTrue(early[0].followUp() == null, "в первые дни начал охоту"));
		test.runAfterDelay(250, () -> {
			test.assertTrue(early[0].leaves(), "не ушёл, послушав");
			test.assertTrue(player.isAlive() && Hiding.of(player) != null && wardrobe.open(0) == 0, "вытащил без охоты");
			level.setDayTime(24000 * 60 + 18000);
			late[0] = listener(test, new BlockPos(1, 2, 0), player);
		});
		test.runAfterDelay(253, () -> {
			test.assertTrue(late[0].followUp() == null, "охота без голоса");
			voice(test, player);
		});
		test.runAfterDelay(258, () -> {
			test.assertTrue(HuntAct.ID.equals(late[0].followUp()), "в поздние дни не начал охоту: " + late[0].followUp());
			level.setDayTime(time);
			level.getEntitiesOfClass(Intruder.class, new AABB(test.absolutePos(at)).inflate(8)).forEach(Intruder::discard);
			leave(test, player);
			test.succeed();
		});
	}

	/** Стоит на месте и слушает, как трюки у дома */
	private static Act listener(GameTestHelper test, BlockPos at, ServerPlayer target) {
		Intruder body = IntruderInit.TYPE.create(test.getLevel());
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		body.moveTo(pos.x, pos.y, pos.z, 0, 0);
		Act act = new Act("test", test.getLevel(), target) {
			@Override
			public Vec3 stage() {
				return pos;
			}

			@Override
			protected void run() {
			}

			@Override
			protected boolean listens() {
				return true;
			}
		};
		act.begin(body);
		test.getLevel().addFreshEntity(body);
		return act;
	}

	/** Тот же шум шёпотом издалека не выдаёт */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_wardrobe_far", timeoutTicks = 200, skyAccess = true)
	public void whisperFarAwayIsSafe(GameTestHelper test) {
		floor(test);
		BlockPos at = new BlockPos(5, 2, 5);
		wardrobe(test, at);
		ServerPlayer player = player(test, at.north());
		stand(test, player, at, 1, .55);
		for (int i = 0; i < 70; i++) {
			player.tick();
		}
		Intruder body = hunter(test, new BlockPos(0, 2, 0), player);
		Vec3 whisper = test.absoluteVec(new Vec3(6, 3, 5.5));
		test.runAfterDelay(3, () -> Noise.make(test.getLevel(), whisper, player, 6));
		test.runAfterDelay(60, () -> {
			test.assertTrue(player.isAlive() && Hiding.of(player) != null, "нашёл по шёпоту издалека");
			test.assertTrue(!body.senses().sees(player), "видит сквозь шкаф");
			body.discard();
			leave(test, player);
			test.succeed();
		});
	}

	// ---------- 2. под кроватью ----------

	private static void bed(GameTestHelper test, BlockPos foot) {
		BlockState state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
		test.setBlock(foot, state.setValue(BedBlock.PART, BedPart.FOOT));
		test.setBlock(foot.south(), state.setValue(BedBlock.PART, BedPart.HEAD));
	}

	/** Вещь в руке под кроватью работает, пустая рука вылезает, блок оттуда не поставить */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_bed_hands")
	public void heldItemWorksUnderBed(GameTestHelper test) {
		floor(test);
		bed(test, AT);
		ServerPlayer who = player(test, AT.east());
		who.getInventory().clearContent();
		who.setShiftKeyDown(true);
		use(test, who, AT);
		who.setShiftKeyDown(false);
		test.assertTrue(HomeHiding.has(who), "не залез под кровать");
		who.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 2));
		who.gameMode.useItem(who, test.getLevel(), who.getMainHandItem(), InteractionHand.MAIN_HAND);
		test.assertTrue(HomeHiding.has(who) && who.getMainHandItem().getCount() == 1, "вещь в руке не сработала под кроватью");
		who.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 2));
		test.assertTrue(use(test, who, AT) == InteractionResult.FAIL && HomeHiding.has(who), "из-под кровати ставится блок");
		who.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		use(test, who, AT);
		test.assertTrue(!HomeHiding.has(who) && Hiding.of(who) == null, "пустая рука не вылезла");
		leave(test, who);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void underTheBed(GameTestHelper test) {
		floor(test);
		bed(test, AT);
		ServerPlayer first = player(test, AT.east());
		ServerPlayer second = player(test, AT.west());
		test.assertTrue(use(test, first, AT) == InteractionResult.PASS, "обычный ПКМ должен остаться сном");
		first.setShiftKeyDown(true);
		first.setYRot(100);      // смотрит поперёк кровати на запад
		test.assertTrue(use(test, first, AT) == InteractionResult.SUCCESS, "Shift+ПКМ не сработал");
		test.assertTrue(Math.abs(first.getYRot() - 100) < 1, "взгляд развернуло: " + first.getYRot());
		first.doTick();
		test.assertTrue(first.getPose() == Pose.SWIMMING && first.getBbHeight() < .7f, "не лёг: " + first.getPose());
		test.assertTrue(flat(test, first, AT) < .6 && flat(test, first, AT.south()) < .6, "лежит не под кроватью");
		test.assertTrue(Hiding.of(first) != null && Hiding.of(first).muffle() == .5f, "Hiding не знает о кровати");
		second.setShiftKeyDown(true);
		use(test, second, AT.south());
		test.assertTrue(!HomeHiding.has(second), "под одной кроватью двое");
		test.runAfterDelay(3, () -> {
			test.assertTrue(HomeHiding.has(first), "Shift, зажатый при входе, не должен выгонять");
			first.setShiftKeyDown(false);
		});
		test.runAfterDelay(5, () -> first.setShiftKeyDown(true));
		test.runAfterDelay(7, () -> {
			test.assertTrue(Hiding.of(first) == null, "не вылез по Shift");
			test.assertTrue(flat(test, first, AT.east()) < .1, "вылез не с той стороны");
			first.doTick();
			test.assertTrue(first.getBbHeight() > 1, "не встал");
			second.setShiftKeyDown(true);
			use(test, second, AT);
			test.assertTrue(HomeHiding.has(second), "освободившаяся кровать не пускает");
			test.destroyBlock(AT);
		});
		test.runAfterDelay(9, () -> {
			test.assertTrue(!HomeHiding.has(second) && Hiding.of(second) == null, "кровать сломана, а он всё прячется");
			leave(test, first, second);
			test.succeed();
		});
	}

	// ---------- 3. ставни ----------

	@GameTest(template = EMPTY_STRUCTURE)
	public void shuttersWorkAsPairAndByRedstone(GameTestHelper test) {
		floor(test);
		BlockState shutter = HomeInit.SHUTTERS.get(Wood.SPRUCE).defaultBlockState();
		test.setBlock(AT, shutter);
		test.setBlock(AT.above(), shutter);
		ServerPlayer player = player(test, AT.north());
		Vec3 from = test.absoluteVec(new Vec3(2.5, 3.5, .5));
		Vec3 to = test.absoluteVec(new Vec3(2.5, 3.5, 5.5));
		test.assertTrue(!Sight.clear(test.getLevel(), from, to), "закрытые ставни прозрачны для взгляда");
		test.getBlockState(AT).useWithoutItem(test.getLevel(), player, hit(test, AT));
		test.assertTrue(test.getBlockState(AT).getValue(ShutterBlock.OPEN) && test.getBlockState(AT.above()).getValue(ShutterBlock.OPEN), "пара не открылась");
		test.assertTrue(Sight.clear(test.getLevel(), from, to), "открытые ставни закрывают взгляд");
		test.getBlockState(AT.above()).useWithoutItem(test.getLevel(), player, hit(test, AT.above()));
		test.assertTrue(!test.getBlockState(AT).getValue(ShutterBlock.OPEN), "пара не закрылась сверху");

		test.setBlock(AT.west(), Blocks.REDSTONE_BLOCK);
		test.assertTrue(test.getBlockState(AT).getValue(ShutterBlock.OPEN) && test.getBlockState(AT.above()).getValue(ShutterBlock.OPEN), "редстоун не открыл пару");
		test.setBlock(AT.west(), Blocks.AIR);
		test.assertTrue(!test.getBlockState(AT).getValue(ShutterBlock.OPEN) && !test.getBlockState(AT.above()).getValue(ShutterBlock.OPEN), "без сигнала не закрылись");
		leave(test, player);
		test.succeed();
	}

	/** Окно со ставнями остаётся ровным: стекло держится за раму и не тянется к створке, открытой или закрытой */
	@GameTest(template = EMPTY_STRUCTURE)
	public void glassIgnoresShutters(GameTestHelper test) {
		floor(test);
		test.setBlock(AT.east(), Blocks.OAK_PLANKS);
		test.setBlock(AT.west(), Blocks.OAK_PLANKS);
		BlockState shutter = HomeInit.SHUTTERS.get(Wood.SPRUCE).defaultBlockState().setValue(ShutterBlock.FACING, Direction.NORTH);
		test.setBlock(AT.north(), shutter);
		test.setBlock(AT, Blocks.GLASS_PANE);
		// ставим как человек: форма считается по соседям
		var level = test.getLevel();
		BlockPos at = test.absolutePos(AT);
		level.setBlock(at, net.minecraft.world.level.block.Block.updateFromNeighbourShapes(level.getBlockState(at), level, at), 3);
		ServerPlayer player = player(test, AT.south(2));
		for (int i = 0; i < 3; i++) {
			BlockState pane = test.getBlockState(AT);
			test.assertTrue(pane.getValue(net.minecraft.world.level.block.IronBarsBlock.EAST) && pane.getValue(net.minecraft.world.level.block.IronBarsBlock.WEST), "стекло отошло от рамы: " + pane);
			test.assertTrue(!pane.getValue(net.minecraft.world.level.block.IronBarsBlock.NORTH) && !pane.getValue(net.minecraft.world.level.block.IronBarsBlock.SOUTH), "стекло потянулось к ставне: " + pane);
			test.getBlockState(AT.north()).useWithoutItem(level, player, hit(test, AT.north()));
		}
		// окно из мира до 1.5: отросток уже записан в блок
		level.setBlock(at, level.getBlockState(at).setValue(net.minecraft.world.level.block.IronBarsBlock.NORTH, true), 2 | 16);
		test.assertTrue(ru.slaviki.horror.home.StraightPanes.straighten(level, test.absolutePos(AT.north())), "сосед не загружен");
		test.assertTrue(!test.getBlockState(AT).getValue(net.minecraft.world.level.block.IronBarsBlock.NORTH), "старое окно не выпрямилось");
		leave(test, player);
		test.succeed();
	}

	// ---------- 4. люк ----------

	@GameTest(template = EMPTY_STRUCTURE)
	public void hatchHasThreePositions(GameTestHelper test) {
		floor(test);
		for (int y = 2; y < 4; y++) {
			test.setBlock(new BlockPos(2, y, 4), Blocks.STONE);
			test.setBlock(new BlockPos(2, y, 3), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
		}
		BlockPos hatch = new BlockPos(2, 4, 3);
		BlockPos pos = test.absolutePos(hatch);
		test.setBlock(hatch, HomeInit.HATCHES.get(Wood.OAK).defaultBlockState());
		ServerPlayer below = player(test, AT);
		test.assertTrue(!test.getBlockState(hatch).getCollisionShape(test.getLevel(), pos).isEmpty(), "по закрытому нельзя ходить");

		HatchBlock.setAjar(test.getLevel(), pos, true);
		test.assertTrue(test.getBlockState(hatch).getValue(HatchBlock.AJAR), "щель не открылась");
		HatchBlock.setAjar(test.getLevel(), pos, false);
		below.setShiftKeyDown(true);
		use(test, below, hatch);
		test.assertTrue(test.getBlockState(hatch).getValue(HatchBlock.AJAR), "Shift+ПКМ снизу не приоткрыл");
		below.setShiftKeyDown(false);
		test.getBlockState(hatch).useWithoutItem(test.getLevel(), below, hit(test, hatch));
		BlockState state = test.getBlockState(hatch);
		test.assertTrue(state.getValue(HatchBlock.OPEN) && !state.getValue(HatchBlock.AJAR), "из щели не открылся настежь");
		HatchBlock.setAjar(test.getLevel(), pos, true);
		test.assertTrue(!test.getBlockState(hatch).getValue(HatchBlock.AJAR), "щель у открытого люка");

		Vec3 up = test.absoluteVec(new Vec3(2.5, 4, 3.5));
		below.moveTo(up.x, up.y, up.z);
		test.assertTrue(below.onClimbable(), "по открытому люку над лестницей не лезется");
		leave(test, below);
		test.succeed();
	}

	// ---------- 5. тело ----------

	private static List<Corpse> corpses(GameTestHelper test, BlockPos at) {
		return test.getLevel().getEntitiesOfClass(Corpse.class, new AABB(test.absolutePos(at)).inflate(.9));
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_corpse")
	public void corpseKeepsThingsInPlace(GameTestHelper test) {
		floor(test);
		var rules = test.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		boolean kept = rules.get();
		rules.set(false, test.getLevel().getServer());
		ServerPlayer first = player(test, new BlockPos(2, 2, 2));
		ServerPlayer second = player(test, new BlockPos(5, 2, 5));
		ServerPlayer empty = player(test, new BlockPos(6, 2, 1));
		ServerPlayer friend = player(test, new BlockPos(3, 2, 2));
		first.getInventory().setItem(3, new ItemStack(Items.TORCH, 17));
		first.getInventory().setItem(20, new ItemStack(Items.BREAD, 5));
		first.getInventory().setItem(39, new ItemStack(Items.IRON_HELMET));
		first.getInventory().setItem(40, new ItemStack(Items.SHIELD));
		first.giveExperienceLevels(5);
		second.getInventory().setItem(0, new ItemStack(Items.STONE, 8));
		second.containerMenu.setCarried(new ItemStack(Items.DIAMOND, 3));      // держал на курсоре, когда убили
		first.kill();
		second.kill();
		empty.kill();
		test.runAfterDelay(1, () -> {
			List<Corpse> one = corpses(test, new BlockPos(2, 2, 2));
			List<Corpse> two = corpses(test, new BlockPos(5, 2, 5));
			test.assertTrue(one.size() == 1 && two.size() == 1, "тел: " + one.size() + " и " + two.size());
			test.assertTrue(corpses(test, new BlockPos(6, 2, 1)).isEmpty(), "тело без вещей");
			test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(new BlockPos(3, 2, 3))).inflate(4)).isEmpty(), "вещи разлетелись");
			test.assertTrue(two.getFirst().items.countItem(Items.DIAMOND) == 3, "предмет с курсора не попал в тело");
			Corpse body = one.getFirst();
			test.assertTrue(body.owner().equals(first.getUUID()) && body.profile() != null, "тело не знает хозяина");
			test.assertTrue(body.experience() == Corpse.points(5, 0) && body.experience() == 55, "опыт: " + body.experience());

			// перезагрузка мира
			CompoundTag tag = new CompoundTag();
			body.saveWithoutId(tag);
			Corpse loaded = HomeInit.CORPSE.create(test.getLevel());
			loaded.load(tag);
			test.assertTrue(loaded.items.getItem(20).is(Items.BREAD) && loaded.items.getItem(20).getCount() == 5
					&& loaded.owner().equals(first.getUUID()) && loaded.experience() == 55, "не пережило сохранение");

			// чужой открывает
			friend.getInventory().setItem(3, new ItemStack(Items.APPLE));
			body.interact(friend, InteractionHand.MAIN_HAND);
			test.assertTrue(friend.containerMenu.slots.size() == 54 + 36 && friend.containerMenu.getSlot(3).getItem().is(Items.TORCH), "окно не 9x5");
			test.assertTrue(friend.experienceLevel == 5, "опыт не отдан");
			friend.closeContainer();
			friend.setShiftKeyDown(true);
			body.interact(friend, InteractionHand.MAIN_HAND);
			var inventory = friend.getInventory();
			test.assertTrue(inventory.getItem(20).is(Items.BREAD) && inventory.getItem(39).is(Items.IRON_HELMET) && inventory.getItem(40).is(Items.SHIELD), "не на прежние места");
			test.assertTrue(inventory.getItem(3).is(Items.APPLE) && inventory.countItem(Items.TORCH) == 17, "занятый слот: вещь потерялась");
			test.assertTrue(body.items.isEmpty(), "в теле что-то осталось");
			test.assertTrue(two.getFirst().items.getItem(0).getCount() == 8, "соседнее тело задето");

			one.getFirst().discard();
			two.getFirst().discard();
			rules.set(kept, test.getLevel().getServer());
			leave(test, first, second, empty, friend);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
	public void corpseSurvivesLavaAndVoid(GameTestHelper test) {
		floor(test);
		for (int y = 2; y < 6; y++) {
			for (BlockPos wall : new BlockPos[]{new BlockPos(2, y, 3), new BlockPos(4, y, 3), new BlockPos(3, y, 2), new BlockPos(3, y, 4)}) {
				test.setBlock(wall, Blocks.STONE);
			}
			if (y < 5) {
				test.setBlock(new BlockPos(3, y, 3), Blocks.LAVA);
			}
		}
		Corpse swimmer = HomeInit.CORPSE.create(test.getLevel());
		Vec3 deep = test.absoluteVec(new Vec3(3.5, 2.1, 3.5));
		swimmer.setPos(deep);
		test.getLevel().addFreshEntity(swimmer);
		Corpse fallen = HomeInit.CORPSE.create(test.getLevel());
		Vec3 over = test.absoluteVec(new Vec3(6.5, 2, 6.5));
		fallen.setPos(over.x, test.getLevel().getMinBuildHeight() - 5, over.z);
		test.getLevel().addFreshEntity(fallen);
		test.runAfterDelay(100, () -> {
			test.assertTrue(swimmer.isAlive() && swimmer.getY() > deep.y + 2, "не всплыл из лавы: " + (swimmer.getY() - deep.y));
			test.assertTrue(fallen.isAlive() && fallen.getY() > test.getLevel().getMinBuildHeight(), "остался в пустоте: " + fallen.getY());
			swimmer.discard();
			fallen.discard();
			test.succeed();
		});
	}

	// ---------- 6. возвращение ----------

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comeback", timeoutTicks = 400)
	public void deathBringsYouBackToBed(GameTestHelper test) {
		floor(test);
		// стена с дверью поперёк комнаты, кровать за ней
		for (int x = 0; x < 8; x++) {
			for (int y = 2; y < 4; y++) {
				test.setBlock(x, y, 2, Blocks.STONE);
			}
		}
		BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
		test.setBlock(new BlockPos(3, 2, 2), door);
		test.setBlock(new BlockPos(3, 3, 2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
		BlockPos foot = new BlockPos(3, 2, 5);
		bed(test, foot);
		ServerPlayer player = player(test, new BlockPos(5, 2, 5));
		ServerPlayer friend = player(test, new BlockPos(6, 2, 6));
		player.setRespawnPosition(test.getLevel().dimension(), test.absolutePos(foot), 0, false, false);
		player.setHealth(0);
		player.die(test.getLevel().damageSources().source(Comeback.INTRUDER));

		test.runAfterDelay(5, () -> {
			ServerPlayer back = now(test, player);
			test.assertTrue(back != player && back.isAlive(), "сервер не возродил сам");
			test.assertTrue(back.position().distanceTo(test.absoluteVec(Vec3.atBottomCenterOf(foot))) < 3, "очнулся не у кровати");
			test.assertTrue(Comeback.playing(back) && !Comeback.playing(friend), "сцена не та или не у того");
			test.assertTrue(!ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(back, back.damageSources().generic(), 5), "в сцене бьётся");
			test.assertTrue(ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage(friend, friend.damageSources().generic(), 5), "друг стал неуязвим");
			Comeback.skip(back);
			test.assertTrue(Comeback.playing(back), "в первый раз пропускать нельзя");
			test.assertTrue(test.getBlockState(new BlockPos(3, 2, 2)).getValue(DoorBlock.OPEN), "дверь закрыта");
			int mud = 0;
			for (int x = 0; x < 8; x++) {
				for (int z = 3; z < 8; z++) {
					mud += test.getBlockState(new BlockPos(x, 2, z)).is(HomeInit.MUD) ? 1 : 0;
				}
			}
			test.assertTrue(mud >= 2, "следов грязи: " + mud);
			test.assertTrue(test.getBlockState(new BlockPos(3, 2, 3)).is(HomeInit.MUD), "у двери чисто");
			test.assertTrue(test.getLevel().getBlockTicks().hasScheduledTick(test.absolutePos(new BlockPos(3, 2, 3)), HomeInit.MUD), "грязь не высохнет");
			// сколько длится, проверяется ниже: от Intruder длиннее короткой
		});
		test.runAfterDelay(Comeback.SHORT + 20, () -> {
			ServerPlayer back = now(test, player);
			test.assertTrue(Comeback.playing(back), "сцена после Intruder короче положенного");
		});
		test.runAfterDelay(Comeback.LONG + 10, () -> {
			ServerPlayer back = now(test, player);
			test.assertTrue(!Comeback.playing(back), "сцена не кончилась");
			back.kill();
		});
		test.runAfterDelay(Comeback.LONG + 15, () -> {
			ServerPlayer again = now(test, player);
			test.assertTrue(Comeback.playing(again), "вторая сцена не началась");
			Comeback.skip(again);
			test.assertTrue(!Comeback.playing(again), "во второй раз пропуск не сработал");
			again.kill();
		});
		test.runAfterDelay(Comeback.LONG + 20, () -> {
			// вышел посреди сцены
			ServerPlayer third = now(test, player);
			test.assertTrue(Comeback.playing(third), "третья сцена не началась");
			disconnect(test, third);
			test.assertTrue(!Comeback.playing(third), "сцена осталась после выхода");
			((MudBlock) HomeInit.MUD).defaultBlockState().tick(test.getLevel(), test.absolutePos(new BlockPos(3, 2, 3)), test.getLevel().getRandom());
			test.assertTrue(test.getBlockState(new BlockPos(3, 2, 3)).isAir(), "грязь не убралась");
			leave(test, friend);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comeback_short", timeoutTicks = 200)
	public void ordinaryDeathIsShort(GameTestHelper test) {
		ServerPlayer player = player(test, AT);
		player.kill();
		test.runAfterDelay(5, () -> test.assertTrue(Comeback.playing(now(test, player)), "сцены нет"));
		test.runAfterDelay(Comeback.SHORT + 15, () -> {
			test.assertTrue(!Comeback.playing(now(test, player)), "обычная смерть тянется дольше 5 секунд");
			leave(test, player);
			test.succeed();
		});
	}

	// ---------- 7. сон ----------

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_sleep", timeoutTicks = 200)
	public void sleepWindsTheNightAndCanBeBroken(GameTestHelper test) {
		floor(test);
		var level = test.getLevel();
		var server = level.getServer();
		var cycle = level.getGameRules().getRule(GameRules.RULE_DAYLIGHT);
		var percent = level.getGameRules().getRule(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
		boolean cycled = cycle.get();
		int needed = percent.get();
		long time = level.getDayTime();
		cycle.set(true, server);
		percent.set(0, server);
		level.setDayTime(18000);
		bed(test, new BlockPos(2, 2, 2));
		bed(test, new BlockPos(5, 2, 2));
		ServerPlayer first = player(test, new BlockPos(2, 2, 2));
		ServerPlayer second = player(test, new BlockPos(5, 2, 2));
		long[] started = new long[1];
		test.runAfterDelay(3, () -> {
			first.startSleeping(test.absolutePos(new BlockPos(2, 2, 2)));
			second.startSleeping(test.absolutePos(new BlockPos(5, 2, 2)));
			for (int i = 0; i < 101; i++) {
				first.doTick();
				second.doTick();
			}
			level.updateSleepingPlayerList();
			started[0] = level.getDayTime();
		});
		test.runAfterDelay(13, () -> {
			long passed = level.getDayTime() - started[0];
			test.assertTrue(Sleep.asleep(level), "спящих не заметили");
			test.assertTrue(passed >= 8 * Sleep.SPEED && passed <= 12 * Sleep.SPEED, "за 10 тиков прошло " + passed);
			test.assertTrue(first.isSleeping() && second.isSleeping(), "проснулись сами");
			Sleep.wake(level, null);
			test.assertTrue(!first.isSleeping() && !second.isSleeping() && !Sleep.asleep(level), "wake не разбудил всех");
			started[0] = level.getDayTime();
		});
		test.runAfterDelay(20, () -> {
			test.assertTrue(level.getDayTime() - started[0] <= 10, "после подъёма время всё ещё несётся");
			level.setDayTime(23990);
			Sleep.tick(level, true);
			test.assertTrue(level.getDayTime() == 23999, "мимо утра: " + level.getDayTime());
			Sleep.tick(level, false);
			level.setDayTime(time);
			cycle.set(cycled, server);
			percent.set(needed, server);
			leave(test, first, second);
			test.succeed();
		});
	}

	// ---------- 8. редкие мобы и крафт ----------

	@GameTest(template = EMPTY_STRUCTURE)
	public void monstersAreFiveTimesRarer(GameTestHelper test) {
		int cap = 0;
		while (RareMobs.room(cap, 289)) {
			cap++;
		}
		test.assertTrue(cap == 70 / RareMobs.DIVISOR, "потолок на одного игрока: " + cap);
		test.succeed();
	}

	private static ItemStack craft(GameTestHelper test, int width, ItemStack... grid) {
		var level = test.getLevel();
		var input = CraftingInput.of(width, grid.length / width, List.of(grid));
		return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
				.map(recipe -> recipe.value().assemble(input, level.registryAccess())).orElse(ItemStack.EMPTY);
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyWoodCraftsAndDrops(GameTestHelper test) {
		for (Wood wood : Wood.values()) {
			var sets = List.of(HomeInit.WARDROBES, HomeInit.SHUTTERS, HomeInit.HATCHES, HomeInit.AWNINGS);
			if (wood == Wood.CRIMSON || wood == Wood.WARPED) {
				ItemStack dye = new ItemStack(wood == Wood.CRIMSON ? Items.RED_DYE : Items.CYAN_DYE);
				for (var set : sets) {
					ItemStack result = craft(test, 2, dye, new ItemStack(set.get(Wood.OAK)));
					test.assertTrue(result.is(set.get(wood).asItem()) && result.getCount() == 1, "не красится " + set.get(wood));
				}
			} else {
				ItemStack p = new ItemStack(wood.planks);
				ItemStack t = new ItemStack(wood.trapdoor);
				ItemStack s = new ItemStack(Items.STICK);
				ItemStack n = new ItemStack(Items.IRON_NUGGET);
				test.assertTrue(craft(test, 3, p, p, p, t, ItemStack.EMPTY, t, p, p, p).is(HomeInit.WARDROBES.get(wood).asItem()), "нет шкафа: " + wood);
				test.assertTrue(craft(test, 2, p, s, p, s).is(HomeInit.SHUTTERS.get(wood).asItem()), "нет ставней: " + wood);
				test.assertTrue(craft(test, 3, p, p, p, p, n, p).is(HomeInit.HATCHES.get(wood).asItem()), "нет люка: " + wood);
				test.assertTrue(craft(test, 2, n, n, p, p, s, s).is(HomeInit.AWNINGS.get(wood).asItem()), "нет откидных ставней: " + wood);
			}
			for (var set : sets) {
				Block block = set.get(wood);
				var drops = Block.getDrops(block.defaultBlockState(), test.getLevel(), test.absolutePos(AT), null);
				test.assertTrue(drops.size() == 1 && drops.getFirst().is(block.asItem()), "не выпадает " + block);
			}
		}
		test.succeed();
	}

	/** Медленная дверь открывается целиком, железная и уже открытая - нет */
	@GameTest(template = EMPTY_STRUCTURE)
	public void doorOpensSlowly(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos low = new BlockPos(3, 2, 3);
		var half = net.minecraft.world.level.block.DoorBlock.HALF;
		var opened = net.minecraft.world.level.block.DoorBlock.OPEN;
		test.setBlock(low.below(), net.minecraft.world.level.block.Blocks.STONE);
		for (boolean wood : new boolean[]{true, false}) {
			var door = (wood ? net.minecraft.world.level.block.Blocks.SPRUCE_DOOR : net.minecraft.world.level.block.Blocks.IRON_DOOR).defaultBlockState();
			level.setBlock(test.absolutePos(low), door, 18);
			level.setBlock(test.absolutePos(low.above()), door.setValue(half, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 18);
			test.assertTrue(ru.slaviki.horror.home.SlowDoors.open(level, test.absolutePos(low.above()), null, 40) == wood, "дверь: " + door);
			for (BlockPos at : new BlockPos[]{low, low.above()}) {
				test.assertTrue(test.getBlockState(at).getValue(opened) == wood, "половина двери " + at + " " + door);
			}
			test.assertTrue(!ru.slaviki.horror.home.SlowDoors.open(level, test.absolutePos(low), null, 40), "открыл открытую");
		}
		test.succeed();
	}

	/** Отслеживание последней смерти, запрет утаскивания тела Интрудером, перезагрузка и команда /lastdeath (уровень прав 0) */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_death_track", timeoutTicks = 120)
	public void deathTracksNormalAndIntruderDraggedCorpse(GameTestHelper test) {
		floor(test);
		var level = test.getLevel();
		var rules = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		boolean kept = rules.get();
		rules.set(false, level.getServer());
		ServerPlayer player = player(test, new BlockPos(2, 2, 2));
		player.getInventory().setItem(0, new ItemStack(Items.TORCH, 5));
		player.die(level.damageSources().source(Comeback.INTRUDER));
		test.runAfterDelay(6, () -> {
			ServerPlayer back = now(test, player);
			var track = ru.slaviki.horror.home.DeathTrack.of(level.getServer());
			var rec = track.get(player.getUUID());
			test.assertTrue(rec != null && rec.byIntruder && rec.diedAt != null && rec.corpseId != null && !rec.looted, "запись смерти от Интрудера неполна");
			var list = level.getEntitiesOfClass(Corpse.class, new AABB(test.absolutePos(new BlockPos(2, 2, 2))).inflate(4));
			test.assertTrue(!list.isEmpty(), "тело не найдено");
			Corpse body = list.getFirst();
			// Интрудер больше не может уносить труп
			var intruder = ru.slaviki.horror.intruder.IntruderInit.TYPE.create(level);
			intruder.moveTo(body.position());
			test.assertTrue(!body.startRiding(intruder, true) && !body.isPassenger(), "труп сел на Интрудера");
			intruder.discard();
			// сохранение/загрузка
			CompoundTag saved = track.save(new CompoundTag(), level.registryAccess());
			var reloaded = ru.slaviki.horror.home.DeathTrack.load(saved, level.registryAccess());
			var r2 = reloaded.get(player.getUUID());
			test.assertTrue(r2 != null && r2.byIntruder && r2.corpseAt.equals(rec.corpseAt), "DeathTrack не пережил перезагрузку");
			// команда /lastdeath доступна с правами 0
			int res = 0;
			try {
				res = level.getServer().getCommands().getDispatcher().execute("lastdeath", back.createCommandSourceStack().withPermission(0));
			} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
				test.fail("/lastdeath упал: " + e);
			}
			test.assertTrue(res == 1, "/lastdeath вернул " + res);
			var jTag = ru.slaviki.horror.home.DeathTrack.journalTag(level, back);
			test.assertTrue(jTag != null && jTag.contains("X") && jTag.contains("Z"), "journalTag пуст");
			body.discard();
			rules.set(kept, level.getServer());
			leave(test, back);
			test.succeed();
		});
	}

	/** Умный импорт вещей из Corpse: броня (включая HeadCam), левая рука, меню 45+36 и автоудаление пустого тела */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_corpse_smart", timeoutTicks = 120)
	public void corpseSmartImportEquipsAndDiscardsWhenEmpty(GameTestHelper test) {
		floor(test);
		var level = test.getLevel();
		var rules = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
		boolean kept = rules.get();
		rules.set(false, level.getServer());
		ServerPlayer victim = player(test, new BlockPos(3, 2, 3));
		victim.getInventory().setItem(0, new ItemStack(Items.BREAD, 4));
		victim.getInventory().setItem(39, new ItemStack(ru.slaviki.horror.gear.Things.HEADCAM));
		victim.getInventory().setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
		victim.getInventory().setItem(40, new ItemStack(Items.TORCH, 8));
		victim.giveExperienceLevels(3);
		victim.kill();
		test.runAfterDelay(5, () -> {
			ServerPlayer back = now(test, victim);
			var list = level.getEntitiesOfClass(Corpse.class, new AABB(test.absolutePos(new BlockPos(3, 2, 3))).inflate(4));
			test.assertTrue(list.size() == 1, "тел: " + list.size());
			Corpse body = list.getFirst();
			// обычный ПКМ открывает CorpseMenu (54 + 36)
			body.interact(back, InteractionHand.MAIN_HAND);
			test.assertTrue(back.containerMenu instanceof ru.slaviki.horror.home.CorpseMenu && back.containerMenu.slots.size() == 54 + 36, "меню тела не CorpseMenu");
			back.closeContainer();
			// Shift+ПКМ забирает всё (включая HeadCam на голову!), опыт и удаляет пустое тело
			back.setShiftKeyDown(true);
			body.interact(back, InteractionHand.MAIN_HAND);
			test.assertTrue(ru.slaviki.horror.wear.Worn.device(back).is(ru.slaviki.horror.gear.Things.HEADCAM), "HeadCam не наделся обратно на голову");
			test.assertTrue(back.getInventory().getItem(38).is(Items.IRON_CHESTPLATE), "нагрудник не наделся");
			test.assertTrue(back.getInventory().getItem(40).is(Items.TORCH), "левая рука не вернулась");
			// бейдж выдают в любой миг, он мог занять первый слот раньше хлеба
			test.assertTrue(back.getInventory().countItem(Items.BREAD) == 4 && back.experienceLevel == 3, "еда/опыт не вернулись: " + back.getInventory().items.stream().filter(one -> !one.isEmpty()).toList() + ", уровень " + back.experienceLevel + " и " + back.experienceProgress + ", в теле " + body.experience());
			test.assertTrue(body.isRemoved(), "пустое тело не удалилось после takeAll");
			rules.set(kept, level.getServer());
			leave(test, back);
			test.succeed();
		});
	}
}
