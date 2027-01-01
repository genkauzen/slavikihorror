package ru.slaviki.tests;

import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.night.Weather;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import ru.slaviki.horror.crawl.Crawl;
import ru.slaviki.horror.gear.Battery;
import ru.slaviki.horror.gear.Flashlight;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.intruder.Sight;
import ru.slaviki.horror.night.Cold;
import ru.slaviki.horror.night.Eyes;
import ru.slaviki.horror.night.Frost;
import ru.slaviki.horror.night.Haze;
import ru.slaviki.horror.night.Night;
import ru.slaviki.horror.night.Winter;
import ru.slaviki.horror.torch.Torches;

/** Ползание, ночь, факелы */
public class AtmosphereTests implements FabricGameTest {
	private static final BlockPos AT = new BlockPos(4, 2, 4);

	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		Vec3 pos = test.absoluteVec(Vec3.atBottomCenterOf(at));
		player.moveTo(pos.x, pos.y, pos.z);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			test.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void flashlightDrainsAndRefills(GameTestHelper test) {
		ServerPlayer player = player(test, AT);
		ItemStack stack = new ItemStack(Flashlight.ITEM);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		test.assertTrue(Battery.part(stack) == 1f && !Flashlight.on(stack), "новый фонарик должен быть заряжен и выключен");
		stack.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(Flashlight.on(stack), "фонарик не включился");
		Battery.drain(stack, Battery.capacity(stack));
		test.assertTrue(!Flashlight.on(stack), "севший фонарик светит");
		stack.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(!stack.getOrDefault(Flashlight.ON, false), "севший фонарик остался включённым");

		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Things.BATTERY, 2));
		stack.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(player.getOffhandItem().getCount() == 1 && Battery.part(stack) == 1f, "не заменилась батарейка фонарика");
		stack.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
		test.assertTrue(Flashlight.on(stack), "фонарик не включился после замены батарейки");
		leave(test, player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void cameraApiLivesOnServer(GameTestHelper test) {
		test.assertTrue(FabricLoader.getInstance().isModLoaded("drist-cam-api"), "drist-cam-api не загрузился");
		test.assertTrue(!FabricLoader.getInstance().isModLoaded("drist-cam"), "клиентский drist-cam попал на сервер");
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void crawlIsPersonal(GameTestHelper test) {
		ServerPlayer first = player(test, AT);
		ServerPlayer second = player(test, AT.east(2));
		Crawl.set(first, true);
		first.doTick();
		second.doTick();
		test.assertTrue(first.getPose() == Pose.SWIMMING && first.getBbHeight() < 1, "первый не лёг: " + first.getPose());
		test.assertTrue(second.getPose() == Pose.STANDING, "второй лёг вместе с первым");
		Crawl.set(first, false);
		first.doTick();
		test.assertTrue(first.getPose() == Pose.STANDING, "первый не встал");
		leave(test, first, second);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void noStandingUpInsideBlocks(GameTestHelper test) {
		test.setBlock(AT.above(), Blocks.STONE);
		ServerPlayer player = player(test, AT);
		Crawl.set(player, true);
		player.doTick();
		Crawl.set(player, false);
		player.doTick();
		test.assertTrue(player.getPose() == Pose.SWIMMING, "встал сквозь блок");
		test.setBlock(AT.above(), Blocks.AIR);
		player.doTick();
		test.assertTrue(player.getPose() == Pose.STANDING, "потолок убрали, а он всё лежит: " + player.getPose());
		leave(test, player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void noCrawlInFlight(GameTestHelper test) {
		ServerPlayer player = player(test, AT);
		player.getAbilities().flying = true;
		Crawl.set(player, true);
		player.doTick();
		test.assertTrue(player.getPose() != Pose.SWIMMING, "ползёт по воздуху");
		leave(test, player);
		test.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void nightIsSmooth(GameTestHelper test) {
		test.assertTrue(Night.daylight(6000) == 1 && Night.daylight(18000) == 0, "полдень или полночь");
		for (int t = 0; t < 48000; t++) {
			float jump = Math.abs(Night.daylight(t) - Night.daylight(t + 1));
			test.assertTrue(jump < .002f, "скачок света в " + t + ": " + jump);
		}
		test.assertTrue(Night.day(0) == 1 && Night.day(23999) == 1 && Night.day(24000) == 2, "счёт дней");
		test.succeed();
	}

	/** Зимой стекло на улицу в инее и непрозрачно для всех, у огня и летом - чистое */
	@GameTest(template = EMPTY_STRUCTURE, batch = "winter", skyAccess = true)
	public void frostHidesWindows(GameTestHelper test) {
		var level = test.getLevel();
		test.setBlock(AT, Blocks.GLASS);
		test.runAfterDelay(10, () -> {
			BlockPos pos = test.absolutePos(AT);
			Vec3 from = Vec3.atCenterOf(pos.west(2)), to = Vec3.atCenterOf(pos.east(2));
			test.assertTrue(Sight.clear(level, from, to), "летом стекло непрозрачно");
			Winter.set(1);
			boolean frozen = Frost.on(level, pos, level.getBlockState(pos)) && !Sight.clear(level, from, to);
			boolean early = Night.daylight(11300) < 1;
			for (int t = 0; t < 48000; t++) {
				test.assertTrue(Math.abs(Night.daylight(t) - Night.daylight(t + 1)) < .002f, "зимой скачок света в " + t);
			}
			test.setBlock(AT.north(), Blocks.GLOWSTONE);
			test.assertTrue(frozen, "зимой нет инея");
			test.assertTrue(early, "зимой не темнеет раньше");
			melts(test, level, pos, 70);
		});
	}

	/** Окно тает целиком: лампа у одного края отогревает и дальний, где света уже мало */
	@GameTest(template = EMPTY_STRUCTURE, batch = "winter", skyAccess = true)
	public void wholeWindowMelts(GameTestHelper test) {
		var level = test.getLevel();
		for (int x = 0; x < 5; x++) {
			test.setBlock(AT.east(x), Blocks.GLASS);
		}
		test.runAfterDelay(10, () -> {
			Winter.set(1);
			BlockPos far = test.absolutePos(AT.east(4));
			boolean frozen = Frost.on(level, far, level.getBlockState(far));
			// рядом с дальним стеклом света меньше 10: само по себе оно бы не растаяло
			test.setBlock(AT.north().west(2), Blocks.GLOWSTONE);
			if (!frozen) {
				Winter.set(0);
			}
			test.assertTrue(frozen, "зимой нет инея");
			melts(test, level, far, 70);
		});
	}

	/** Свет считает отдельный поток, под нагрузкой он опаздывает: ждём его, а не число тиков */
	private static void melts(GameTestHelper test, net.minecraft.server.level.ServerLevel level, BlockPos pos, int left) {
		test.runAfterDelay(2, () -> {
			boolean melted = !Frost.on(level, pos, level.getBlockState(pos));
			if (!melted && left > 0) {
				melts(test, level, pos, left - 2);
				return;
			}
			Winter.set(0);
			test.assertTrue(melted, "у огня иней не тает");
			test.succeed();
		});
	}

	/** Дождь общий на мир, поэтому отдельная партия */
	@GameTest(template = EMPTY_STRUCTURE, batch = "rain", timeoutTicks = 400, skyAccess = true)
	public void rainPutsOutTorches(GameTestHelper test) {
		var level = test.getLevel();
		level.setWeatherParameters(0, 6000, true, false);
		level.setRainLevel(1);
		BlockPos dry = AT.east(2);
		BlockPos wall = AT.south(3);
		test.setBlock(AT.below(), Blocks.STONE);
		test.setBlock(dry.below(), Blocks.STONE);
		test.setBlock(dry.above(2), Blocks.STONE);
		test.setBlock(wall.north(), Blocks.STONE);
		test.setBlock(AT, Blocks.TORCH);
		test.setBlock(dry, Blocks.TORCH);
		test.setBlock(wall, Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH));
		test.runAfterDelay(200, () -> {
			test.assertBlockPresent(Torches.UNLIT, AT);
			test.assertBlockPresent(Blocks.TORCH, dry);
			test.assertBlockPresent(Torches.UNLIT_WALL, wall);
			test.assertTrue(test.getBlockState(wall).getValue(WallTorchBlock.FACING) == Direction.SOUTH, "настенный повернулся");
			level.setWeatherParameters(6000, 0, false, false);
			level.setRainLevel(0);
			test.succeed();
		});
	}

	/** Погода меняет зрение и слух одинаково для всех, а под крышей её нет */
	@GameTest(template = EMPTY_STRUCTURE, batch = "blizzard", timeoutTicks = 100, skyAccess = true)
	public void weatherDullsSenses(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos open = test.absolutePos(AT), under = test.absolutePos(AT.east(3));
		test.setBlock(AT.east(3).above(2), Blocks.STONE);
		for (int x = 2; x <= 4; x++) {
			for (int z = -1; z <= 1; z++) {
				test.setBlock(AT.offset(x, 2, z), Blocks.STONE);
			}
		}
		// свет под крышей гаснет в фоне: ждём темноты, а не время
		test.startSequence().thenWaitUntil(() -> test.assertFalse(level.canSeeSky(under), "под крышей ещё светло")).thenExecute(() -> {
			level.setRainLevel(1);
			level.setThunderLevel(1);
			var storm = Storm.air(level, open);
			var roof = Storm.air(level, under);
			level.setThunderLevel(0);
			var rain = Storm.air(level, open);
			level.setRainLevel(0);
			var still = Storm.air(level, open);
			test.assertTrue(Weather.now() == Weather.Kind.THUNDER ? storm.hearing() == .6f && storm.sight() == (Storm.lit(level) ? 1.3f : .6f) : storm.sight() == .45f && storm.hearing() == .5f, "метель: " + storm);
			test.assertTrue(roof.sight() == 1 && roof.hearing() == 1, "под крышей: " + roof);
			test.assertTrue(rain.sight() == .8f && rain.hearing() < .9f, "осадки: " + rain);
			test.assertTrue(Weather.now() == Weather.Kind.FOG ? still.sight() == .52f && still.hearing() == .92f : still.sight() > .75f && still.sight() < 1.16f, "ясно или дымка: " + still);
		}).thenSucceed();
	}

	/** Зимой ночь длиннее на две с лишним минуты, и темнеет раньше */
	@GameTest(template = EMPTY_STRUCTURE)
	public void winterNightIsLonger(GameTestHelper test) {
		float winter = Winter.now();
		try {
			Winter.set(0);
			int summer = darkness();
			boolean bright = Night.daylight(11500) > .5f;
			Winter.set(1);
			int long_ = darkness();
			test.assertTrue(long_ - summer > 2000 && long_ - summer < 3100, "зимняя ночь длиннее на " + (long_ - summer));
			test.assertTrue(bright && Night.daylight(11500) < .5f, "зимой темнеет не раньше");
		} finally {
			Winter.set(winter);
		}
		test.succeed();
	}

	private static int darkness() {
		int dark = 0;
		for (int t = 0; t < 24000; t += 10) {
			dark += Night.daylight(24000 * 3 + t) < .5f ? 10 : 0;
		}
		return dark;
	}

	/** Иней стирается рукой: сквозь протёртое видно и ему, а через минуту затягивает */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1400, batch = "slaviki_wipe")
	public void frostWipesByHand(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos pos = test.absolutePos(AT);
		test.setBlock(AT, Blocks.GLASS);
		ServerPlayer player = player(test, AT.south(2));
		test.runAfterDelay(20, () -> {
			Winter.set(1);
			var hit = new BlockHitResult(pos.getCenter(), Direction.SOUTH, pos, false);
			Vec3 from = pos.south(2).getCenter(), to = pos.north(2).getCenter();
			test.assertTrue(Frost.on(level, pos, level.getBlockState(pos)) && !Sight.clear(level, from, to), "стекло без инея");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
			net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit);
			test.assertTrue(Frost.on(level, pos, level.getBlockState(pos)), "стёр палкой");
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, hit);
			test.assertTrue(!Frost.on(level, pos, level.getBlockState(pos)) && Sight.clear(level, from, to), "рукой не стёр");
		});
		test.runAfterDelay(1300, () -> {
			Winter.set(1);
			boolean back = Frost.on(level, pos, level.getBlockState(pos));
			Winter.set(0);
			leave(test, player);
			test.setBlock(AT, Blocks.AIR);
			test.assertTrue(back, "не затянуло обратно");
			test.succeed();
		});
	}

	/** Холод: до дрожи доводят только метель и вода, тихий мороз встаёт на инее, огонь отпускает за секунды */
	@GameTest(template = EMPTY_STRUCTURE)
	public void coldIsNoChore(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos open = test.absolutePos(AT), roof = test.absolutePos(AT.east(3)), fire = test.absolutePos(AT.west(3));
		for (int x = 2; x <= 4; x++) {
			for (int z = -1; z <= 1; z++) {
				test.setBlock(AT.offset(x, 2, z), Blocks.STONE);
			}
		}
		test.setBlock(AT.west(3).north(2), Blocks.LANTERN);
		test.runAfterDelay(20, () -> {
			float winter = Winter.now();
			long time = level.getDayTime();
			try {
				Winter.set(1);
				level.setDayTime(18000);
				level.setRainLevel(1);
				level.setThunderLevel(1);
				float storm = after(level, open, 0, false, 60);
				test.assertTrue(storm > .45f && storm < Cold.SHIVER, "минута метели: " + storm);
				test.assertTrue(after(level, open, 0, false, 120) >= Cold.SHIVER, "две минуты метели, а не дрожит");
				test.assertTrue(after(level, open, 0, true, 16) >= Cold.SHIVER, "в воде не мёрзнет");
				test.assertTrue(after(level, fire, 1, false, 9) == 0, "огонь в метель не греет");
				test.assertTrue(after(level, roof, 1, false, 31) == 0, "под крышей не отпускает");
				level.setRainLevel(0);
				level.setThunderLevel(0);
				test.assertTrue(after(level, open, 0, false, 3000) < Cold.SHIVER, "тихая ночь довела до дрожи");
				test.assertTrue(after(level, open, 1, false, 60) < Cold.SHIVER, "после метели дрожь не проходит сама");
				Winter.set(0);
				if (!Cold.bitter(level, open)) {
					test.assertTrue(after(level, open, 1, true, 20) == 0, "летом мёрзнет");
				}
			} finally {
				Winter.set(winter);
				level.setDayTime(time);
				level.setRainLevel(0);
				level.setThunderLevel(0);
			}
			test.setBlock(AT.west(3).north(2), Blocks.AIR);
			test.succeed();
		});
	}

	private static float after(net.minecraft.world.level.Level level, BlockPos head, float cold, boolean wet, int seconds) {
		for (int i = 0; i < seconds; i++) {
			cold = Cold.step(cold, level, head, wet);
		}
		return cold;
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void lighterBringsTorchBack(GameTestHelper test) {
		test.setBlock(AT.below(), Blocks.STONE);
		test.setBlock(AT, Torches.UNLIT);
		ServerPlayer player = player(test, AT.west(2));
		ItemStack lighter = new ItemStack(Items.FLINT_AND_STEEL);
		player.setItemInHand(InteractionHand.MAIN_HAND, lighter);
		BlockPos pos = test.absolutePos(AT);
		var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
		player.gameMode.useItemOn(player, test.getLevel(), lighter, InteractionHand.MAIN_HAND, hit);
		test.assertBlockPresent(Blocks.TORCH, AT);
		test.assertTrue(lighter.getDamageValue() == 1, "зажигалка не износилась");
		for (Block block : new Block[]{Torches.UNLIT, Torches.UNLIT_WALL}) {
			var drops = Block.getDrops(block.defaultBlockState(), test.getLevel(), pos, null);
			test.assertTrue(drops.size() == 1 && drops.getFirst().is(Torches.UNLIT_ITEM), "из " + block + " выпало " + drops);
		}
		leave(test, player);
		test.succeed();
	}

	private static boolean solid(GameTestHelper test, Entity entity) {
		return !test.getBlockState(AT).getCollisionShape(test.getLevel(), test.absolutePos(AT), CollisionContext.of(entity)).isEmpty();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void leavesLetOnlyPlayersThrough(GameTestHelper test) {
		test.setBlock(AT, Blocks.OAK_LEAVES);
		ServerPlayer player = player(test, AT.west());
		test.assertTrue(!solid(test, player), "сбоку крона не пускает");
		player.moveTo(player.getX(), test.absolutePos(AT).getY() + 1, player.getZ());
		test.assertTrue(solid(test, player), "сверху крона не держит");
		player.fallDistance = 10;
		test.assertTrue(!solid(test, player), "после долгого падения крона держит как камень");
		player.fallDistance = 0;
		player.setShiftKeyDown(true);
		test.assertTrue(!solid(test, player), "на Shift нельзя спуститься");
		var zombie = test.spawnWithNoFreeWill(EntityType.ZOMBIE, AT.west());
		test.assertTrue(solid(test, zombie), "моб проходит сквозь листву");
		leave(test, player);
		test.succeed();
	}

	/** Погода: первый день ясный, шторм не два дня подряд, приходит к вечеру и бывает не слишком часто */
	@GameTest(template = EMPTY_STRUCTURE)
	public void stormsComeSometimes(GameTestHelper test) {
		int storms = 0, rains = 0, days = 0;
		for (long seed = 1; seed < 40; seed++) {
			test.assertTrue(Storm.at(seed, 15000) == Storm.Sky.CLEAR, "шторм в первый же вечер");
			boolean before = false;
			for (long day = 1; day < 60; day++) {
				Storm.Front front = Storm.front(seed, day);
				boolean storm = front != null && front.storm() < front.to();
				test.assertTrue(!storm || !before, "два шторма подряд");
				test.assertTrue(!storm || Storm.at(seed, day * 24000 + front.from() + 10) == Storm.Sky.RAIN && Storm.at(seed, day * 24000 + front.storm() + 10) == Storm.Sky.STORM
						&& Storm.at(seed, day * 24000 + front.to() + 10) != Storm.Sky.STORM, "не по расписанию");
				before = storm;
				storms += storm ? 1 : 0;
				rains += front != null && !storm ? 1 : 0;
				days++;
			}
		}
		float share = storms / (float) days, wet = rains / (float) days;
		test.assertTrue(share > .18f && share < .32f && wet > .26f && wet < .42f, "штормов " + share + ", дождей " + wet);
		test.succeed();
	}

	/** Оттепелей две за месяц, гроза бывает только внутри метели, наст держится до утра, новый снег его отменяет */
	@GameTest(template = EMPTY_STRUCTURE)
	public void rareWeatherKeepsCalendar(GameTestHelper test) {
		for (long seed = 1; seed < 40; seed++) {
			int thaws = 0;
			for (long day = 0; day < 31; day++) {
				boolean thaw = Storm.thaw(seed, day) || ru.slaviki.horror.night.Winter.now() < .5f && Storm.front(seed, day) != null && Storm.front(seed, day).to() == 13500;
				thaws += thaw ? 1 : 0;
				Storm.Front front = Storm.front(seed, day);
				test.assertTrue(!thaw || front != null && front.storm() == front.to(), "метель в оттепель, день " + day);
			}
			test.assertTrue(thaws == 2, "оттепелей " + thaws + " при зерне " + seed);
		}
		test.succeed();
	}

	/** Фонарик щёлкает туда и обратно. Горит - видно издалека, погас - только вблизи */
	@GameTest(template = EMPTY_STRUCTURE)
	public void flashlightGivesYouAway(GameTestHelper test) {
		ServerPlayer player = player(test, AT);
		var stack = new net.minecraft.world.item.ItemStack(ru.slaviki.horror.gear.Flashlight.ITEM);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
		test.assertFalse(ru.slaviki.horror.gear.Flashlight.on(stack), "новый уже горит");
		stack.use(test.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
		test.assertTrue(ru.slaviki.horror.gear.Flashlight.on(player.getMainHandItem()), "не включился");
		test.assertTrue(ru.slaviki.horror.intruder.Senses.glows(player.getMainHandItem()), "горит, а он не видит");
		stack.use(test.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
		test.assertFalse(ru.slaviki.horror.intruder.Senses.glows(player.getMainHandItem()), "погас, а он видит");
		leave(test, player);
		test.succeed();
	}

	/** Гул: днём молчит, дома тише, чем снаружи, в шторм приходит чаще */
	@GameTest(template = EMPTY_STRUCTURE)
	public void dreadStaysOutside(GameTestHelper test) {
		test.assertTrue(Storm.mood(1, 0, 0) == 0, "гудит ясным днём");
		test.assertTrue(Storm.mood(0, 0, 1) < Storm.mood(0, 0, 0) * .4f, "дома так же страшно");
		test.assertTrue(Storm.mood(0, 1, 0) > .9f, "шторм ночью не страшен");
		test.assertTrue(Storm.pause(1, .5f) * 4 < Storm.pause(.3f, .5f), "в шторм не чаще");
		test.succeed();
	}

	/** Лампа гаснет к краю комнаты плавно, глаза привыкают около трёх секунд и не слепнут совсем */
	@GameTest(template = EMPTY_STRUCTURE)
	public void eyesGetUsedToTheDark(GameTestHelper test) {
		for (int i = 1; i < 16; i++) {
			test.assertTrue(Eyes.lamp(i) > Eyes.lamp(i - 1), "свет лампы не растёт на уровне " + i);
		}
		test.assertTrue(Eyes.lamp(15) == 1 && Eyes.lamp(8) < .6f && Eyes.lamp(6) > .25f, "нет пятна под лампой или край комнаты чёрный");
		float used = Eyes.lamp(13), night = .11f;
		test.assertTrue(Eyes.gain(used, used) == 1, "привыкший глаз меняет картинку");
		float first = Eyes.gain(used, night);
		test.assertTrue(first >= .5f && first < .7f, "вышел в ночь: " + first);
		for (int i = 0; i < 70; i++) {
			used = Eyes.adapt(used, night);
		}
		test.assertTrue(Eyes.gain(used, night) > .9f, "за три с половиной секунды не привык");
		test.succeed();
	}

	/** Экран не радар: за стеной и в темноте он ничего не выдаёт, на свету и в лоб - да */
	@GameTest(template = EMPTY_STRUCTURE)
	public void screenKeepsTheSecret(GameTestHelper test) {
		ServerPlayer player = player(test, new BlockPos(1, 2, 4));
		player.setYRot(-90);
		player.setYHeadRot(-90);
		player.setXRot(0);
		Vec3 face = player.getEyePosition().add(5, 0, 0), far = player.getEyePosition().add(20, 0, 0);
		boolean open = Sight.notices(player, face, 1), dark = Sight.notices(player, far, 0), back = Sight.notices(player, player.getEyePosition().add(-5, 0, 0), 1);
		for (int y = 1; y < 6; y++) {
			for (int z = 2; z < 7; z++) {
				test.setBlock(3, y, z, Blocks.STONE);
			}
		}
		boolean wall = Sight.notices(player, face, 1);
		leave(test, player);
		test.assertTrue(open, "в лоб на свету не разглядел");
		test.assertFalse(dark, "экран выдал его в темноте");
		test.assertFalse(back, "экран выдал его за спиной");
		test.assertFalse(wall, "экран выдал его за стеной");
		test.succeed();
	}

	/** Зимой погода есть всегда, меняется плавно, и за несколько дней встречаются все виды */
	@GameTest(template = EMPTY_STRUCTURE)
	public void winterAirNeverStops(GameTestHelper test) {
		var seen = java.util.EnumSet.noneOf(Haze.Kind.class);
		Haze.Air before = Haze.at(0, 0, 0, 0);
		for (int t = 1; t < 24000 * 8; t++) {
			Haze.Air now = Haze.at(t, 0, 0, 0);
			test.assertTrue(now.murk() > .3f && Math.max(now.flakes(), now.glitter()) > .1f, "пустой воздух в " + t);
			test.assertTrue(Math.abs(now.murk() - before.murk()) < .003f && Math.abs(now.wind() - before.wind()) < .01f, "скачок погоды в " + t);
			seen.add(Haze.kind(t));
			before = now;
		}
		test.assertTrue(seen.size() == Haze.Kind.values().length, "за восемь дней только " + seen);
		test.assertTrue(Haze.at(0, 0, 1, 1).murk() > Haze.at(0, 0, 1, 0).murk() && Haze.at(0, 0, 1, 0).murk() > 1, "метель не гуще снегопада");
		test.succeed();
	}

	/** Зимой ливня нет: любые осадки - снег */
	@GameTest(template = EMPTY_STRUCTURE)
	public void winterTurnsRainToSnow(GameTestHelper test) {
		var plains = test.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
		var at = new net.minecraft.core.BlockPos(0, 70, 0);
		float was = ru.slaviki.horror.night.Winter.now();
		try {
			ru.slaviki.horror.night.Winter.set(1);
			var winter = plains.getPrecipitationAt(at);
			ru.slaviki.horror.night.Winter.set(0);
			var summer = plains.getPrecipitationAt(at);
			test.assertTrue(winter == net.minecraft.world.level.biome.Biome.Precipitation.SNOW, "зимой на равнине " + winter);
			test.assertTrue(summer == net.minecraft.world.level.biome.Biome.Precipitation.RAIN, "летом на равнине " + summer);
		} finally {
			ru.slaviki.horror.night.Winter.set(was);
		}
		test.succeed();
	}

	/** Туман и предвестие: остаток тиков точный, Winter имеет сезонный запас, в тумане видно хуже обоим */
	@GameTest(template = EMPTY_STRUCTURE, batch = "fog_sync", skyAccess = true)
	public void fogAndNonWinterWeatherSync(GameTestHelper test) {
		var level = test.getLevel();
		BlockPos open = test.absolutePos(AT), under = test.absolutePos(AT.east(3));
		for (int x = 2; x <= 4; x++) {
			for (int z = -1; z <= 1; z++) {
				test.setBlock(AT.offset(x, 2, z), Blocks.STONE);
			}
		}
		test.startSequence().thenWaitUntil(() -> test.assertFalse(level.canSeeSky(under), "под крышей ещё светло")).thenExecute(() -> {
			float wasWinter = Winter.now();
			long wasTime = level.getDayTime();
			try {
				ru.slaviki.horror.night.Weather.clear();
				long t = level.getGameTime();
				ru.slaviki.horror.night.Weather.set(ru.slaviki.horror.night.Weather.Kind.PLAIN, t, ru.slaviki.horror.night.Weather.Kind.FOG, t + 1800);
				test.assertTrue(ru.slaviki.horror.night.Weather.coming(t) == ru.slaviki.horror.night.Weather.Kind.FOG, "предвестие не включилось на границе OMEN");
				test.assertTrue(ru.slaviki.horror.night.Weather.left(t) == 1800 && ru.slaviki.horror.night.Weather.left(t + 650) == 1150, "остаток предвестия: " + ru.slaviki.horror.night.Weather.left(t + 650));
				test.assertTrue(ru.slaviki.horror.night.Weather.left(t + 2000) == 0, "отрицательный остаток");

				ru.slaviki.horror.night.Weather.set(ru.slaviki.horror.night.Weather.Kind.FOG, t, ru.slaviki.horror.night.Weather.Kind.PLAIN, Long.MAX_VALUE);
				level.setRainLevel(0);
				level.setThunderLevel(0);
				test.assertTrue(Storm.air(level, open).sight() == .52f && Storm.air(level, under).sight() == 1f, "зрение в тумане: " + Storm.air(level, open));
				test.assertTrue(Storm.snowyOrFoggy(level, open) && !Storm.snowyOrFoggy(level, under), "признак тумана");
				var hazeFog = Haze.at(0, 0, 0, 0, ru.slaviki.horror.night.Weather.Kind.PLAIN, ru.slaviki.horror.night.Weather.Kind.FOG, 1);
				test.assertTrue(hazeFog.murk() > 2.4f && hazeFog.wind() < .3f, "дымка тумана: " + hazeFog);

				if (!FabricLoader.getInstance().isModLoaded("sereneseasons")) {
					level.setDayTime(6000);
					Winter.update(level);
					float day1 = Winter.now();
					level.setDayTime(24000L * 20 + 6000);
					Winter.update(level);
					float day21 = Winter.now();
					test.assertTrue(day1 > .2f && day1 < .5f && day21 > .9f, "запасной календарь зимы: " + day1 + " -> " + day21);
				}
			} finally {
				ru.slaviki.horror.night.Weather.clear();
				level.setDayTime(wasTime);
				Winter.set(wasWinter);
			}
		}).thenSucceed();
	}
}
