package ru.slaviki.tests;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import ru.slaviki.horror.gear.FanBlock;
import ru.slaviki.horror.gear.HeaterBlock;
import ru.slaviki.horror.gear.HeaterEntity;
import ru.slaviki.horror.gear.PluggedEntity;
import ru.slaviki.horror.gear.SearchlightBlock;
import ru.slaviki.horror.gear.Things;
import ru.slaviki.horror.gear.WeatherStationBlock;
import ru.slaviki.horror.night.Storm;
import ru.slaviki.horror.story.Forecast;
import ru.slaviki.horror.story.Generator;
import ru.slaviki.horror.story.Story;
import ru.slaviki.horror.story.StoryInit;
import ru.slaviki.horror.story.Towers;

/** Уют и техника: обогреватель, метеостанция, прожектор */
public class ComfortTests implements FabricGameTest {
	@SuppressWarnings("removal")
	private static ServerPlayer player(GameTestHelper test, BlockPos at) {
		ServerPlayer player = test.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(at.getX() + .5, at.getY(), at.getZ() + 1.5);
		return player;
	}

	private static void leave(GameTestHelper test, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			test.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	private static void put(ServerLevel level, BlockPos pos, BlockState state) {
		level.getChunk(pos);
		level.setBlock(pos, state, 3);
	}

	/** Блок на каменной подставке */
	private static void stand(ServerLevel level, BlockPos pos, BlockState state) {
		put(level, pos.below(), Blocks.STONE.defaultBlockState());
		put(level, pos, state);
	}

	private static void use(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.serverLevel();
		level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
	}

	private static boolean lit(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getValue(PluggedEntity.LIT);
	}

	/** Чистая сеть и заведённый генератор */
	private static void power(ServerLevel level, ServerPlayer player, BlockPos generator) {
		stand(level, generator, StoryInit.GENERATOR.defaultBlockState());
		for (Item part : List.of(StoryInit.COIL, StoryInit.LAMP, StoryInit.FUSE)) {
			Generator.insert(player, generator, new ItemStack(part));
		}
		Generator.insert(player, generator, new ItemStack(Items.COAL, 8));
		Generator.crank(player, generator);
	}

	private static void network(ServerLevel level) {
		level.getDataStorage().set("slaviki_story", new Story());
		level.getDataStorage().set("slaviki_story_towers", new Towers());
	}

	private static void clear(ServerLevel level, BlockPos... all) {
		for (BlockPos pos : all) {
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
			level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), 3);
		}
		level.getEntitiesOfClass(ItemEntity.class, new AABB(all[0]).inflate(40)).forEach(ItemEntity::discard);
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comfort_heat", timeoutTicks = 200)
	public void heaterNeedsPowerAndWarmsAround(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		network(level);
		BlockPos heater = test.absolutePos(new BlockPos(2, 60, 2)), generator = heater.offset(0, 0, 6), far = heater.offset(40, 0, 0);
		ServerPlayer first = player(test, heater), second = player(test, heater);
		stand(level, heater, Things.HEATER.defaultBlockState());
		level.setChunkForced(far.getX() >> 4, far.getZ() >> 4, true);
		stand(level, far, Things.HEATER.defaultBlockState());
		use(first, heater);
		test.assertTrue(level.getBlockState(heater).getValue(PluggedEntity.ON) && !lit(level, heater), "без тока греет");
		test.assertTrue(!HeaterBlock.warms(level, heater), "без тока тепло");
		power(level, first, generator);
		use(second, far);
		test.runAfterDelay(30, () -> {
			test.assertTrue(lit(level, heater), "ток есть, а обогреватель холодный");
			test.assertTrue(!lit(level, far), "греет без вышки поблизости");
			for (BlockPos in : List.of(heater, heater.offset(5, 0, 0), heater.offset(0, 3, 0), heater.offset(0, -3, 0), heater.offset(3, 0, 4))) {
				test.assertTrue(HeaterBlock.warms(level, in), "внутри радиуса холодно: " + in.subtract(heater));
			}
			for (BlockPos out : List.of(heater.offset(6, 0, 0), heater.offset(0, 4, 0), heater.offset(4, 0, 4))) {
				test.assertTrue(!HeaterBlock.warms(level, out), "за радиусом тепло: " + out.subtract(heater));
			}
			// второй выключил и включил обратно
			use(second, heater);
			test.assertTrue(!lit(level, heater) && !HeaterBlock.warms(level, heater), "выключенный греет");
			use(second, heater);
			test.assertTrue(lit(level, heater) && HeaterBlock.warms(level, heater), "не включился обратно");
			level.setBlock(generator, Blocks.AIR.defaultBlockState(), 3);
		});
		test.runAfterDelay(60, () -> {
			test.assertTrue(!lit(level, heater) && !HeaterBlock.warms(level, heater), "генератора нет, а греет");
			// вне сети выручает батарейка
			ItemStack battery = new ItemStack(Things.BATTERY, 2);
			first.setItemInHand(InteractionHand.MAIN_HAND, battery);
			level.getBlockState(heater).useItemOn(battery, level, first, InteractionHand.MAIN_HAND, new BlockHitResult(heater.getCenter(), Direction.UP, heater, false));
			test.assertTrue(battery.getCount() == 1 && lit(level, heater) && HeaterBlock.warms(level, heater), "батарейка не греет");
		});
		test.runAfterDelay(100, () -> {
			HeaterEntity entity = (HeaterEntity) level.getBlockEntity(heater);
			test.assertTrue(entity.charge() < HeaterEntity.CAPACITY, "батарейка не тратится");
			HeaterEntity loaded = (HeaterEntity) BlockEntity.loadStatic(heater, entity.getBlockState(), entity.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
			test.assertTrue(loaded.charge() == entity.charge(), "заряд не пережил сохранение");
			level.destroyBlock(heater, true);
			test.assertTrue(!HeaterBlock.warms(level, heater), "сломан, а тепло осталось");
			test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(heater).inflate(4)).stream().anyMatch(e -> e.getItem().is(Things.HEATER_ITEM)), "не выпал");
			level.setChunkForced(far.getX() >> 4, far.getZ() >> 4, false);
			clear(level, heater, far, generator);
			leave(test, first, second);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comfort_beam", timeoutTicks = 100)
	public void searchlightStopsAtWalls(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		network(level);
		BlockPos lamp = test.absolutePos(new BlockPos(2, 60, 2)), generator = lamp.offset(0, 0, -6);
		ServerPlayer first = player(test, lamp), second = player(test, lamp);
		for (int z = 0; z <= 64; z += 16) {
			level.setChunkForced(lamp.getX() >> 4, (lamp.getZ() + z) >> 4, true);
			level.getChunk(lamp.offset(0, 0, z));
		}
		stand(level, lamp, Things.SEARCHLIGHT.defaultBlockState().setValue(SearchlightBlock.FACING, 0).setValue(SearchlightBlock.PITCH, 1));
		power(level, first, generator);
		use(first, lamp);
		test.runAfterDelay(30, () -> {
			BlockState state = level.getBlockState(lamp);
			test.assertTrue(lit(level, lamp), "прожектор не зажёгся");
			Vec3 lens = SearchlightBlock.lens(lamp, state), way = Vec3.directionFromRotation(SearchlightBlock.pitch(state), SearchlightBlock.yaw(state));
			Vec3 at = lens.add(way.scale(20));
			test.assertTrue(SearchlightBlock.lit(level, at), "точка в луче темна");
			test.assertTrue(!SearchlightBlock.lit(level, lens.add(way.scale(50))), "светит дальше 48");
			test.assertTrue(!SearchlightBlock.lit(level, lens.add(-20, 0, 0)), "светит вбок");
			BlockPos middle = BlockPos.containing(lens.add(way.scale(10)));
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-2, -3, 0), middle.offset(2, 3, 0))) {
				level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
			}
			test.assertTrue(!SearchlightBlock.lit(level, at), "светит сквозь стену");
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-2, -3, 0), middle.offset(2, 3, 0))) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
			}
			// наклон и выключение чужой рукой
			// два шага: на один (15 градусов) точка ещё в конусе
			SearchlightBlock.tilt(level, lamp, second);
			SearchlightBlock.tilt(level, lamp, second);
			test.assertTrue(level.getBlockState(lamp).getValue(SearchlightBlock.PITCH) == 3 && !SearchlightBlock.lit(level, at), "наклон не увёл луч");
			for (int i = 0; i < 2; i++) {
				SearchlightBlock.tilt(level, lamp, second);
			}
			test.assertTrue(SearchlightBlock.lit(level, at), "наклон не вернулся по кругу");
			use(second, lamp);
			test.assertTrue(!lit(level, lamp) && !SearchlightBlock.lit(level, at), "выключенный светит");
			use(second, lamp);
			level.destroyBlock(lamp, true);
			test.assertTrue(!SearchlightBlock.lit(level, at), "сломан, а светит");
			for (int z = 0; z <= 64; z += 16) {
				level.setChunkForced(lamp.getX() >> 4, (lamp.getZ() + z) >> 4, false);
			}
			clear(level, lamp, generator);
			leave(test, first, second);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comfort_sky", timeoutTicks = 300)
	public void weatherStationFollowsForecast(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		long before = level.getDayTime();
		level.setDayTime(1000);      // первые сутки ясные всегда
		BlockPos at = test.absolutePos(new BlockPos(2, 2, 2));
		put(level, at.north(), Blocks.STONE.defaultBlockState());
		put(level, at, Things.WEATHER_STATION.defaultBlockState().setValue(WeatherStationBlock.FACING, Direction.SOUTH)
				.setValue(WeatherStationBlock.SKY, 3));
		ServerPlayer first = player(test, at), second = player(test, at);
		test.runAfterDelay(15, () -> {
			test.assertTrue(level.getBlockState(at).getValue(WeatherStationBlock.SKY) == 0, "в ясный день стрелка не на «ясно»");
			long day = 1;
			while (Storm.front(level.getSeed(), day) == null) {
				day++;
			}
			level.setDayTime(day * 24000);
		});
		test.runAfterDelay(225, () -> {
			int code = Forecast.evening(level.getSeed(), level.getDayTime());
			int sky = level.getBlockState(at).getValue(WeatherStationBlock.SKY);
			test.assertTrue(code != 0 && sky == (code == 4 ? 1 : code), "прогноз " + code + ", а стрелка " + sky);
			use(first, at);
			use(second, at);
			level.setBlock(at.north(), Blocks.AIR.defaultBlockState(), 3);
			test.assertTrue(level.getBlockState(at).isAir(), "висит без стены");
			level.setDayTime(before);
			level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8)).forEach(ItemEntity::discard);
			leave(test, first, second);
			test.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void comfortThingsAreCraftable(GameTestHelper test) {
		var level = test.getLevel();
		for (Item item : List.of(Things.HEATER_ITEM, Things.WEATHER_STATION_ITEM, Things.SEARCHLIGHT_ITEM)) {
			boolean craft = level.getRecipeManager().getRecipes().stream().anyMatch(r -> r.value().getResultItem(level.registryAccess()).is(item));
			test.assertTrue(craft, "нет рецепта: " + item);
		}
		test.succeed();
	}

	/** Вентилятор: без тока стоит, без тепла достаёт только рядом, у обогревателя - через комнату, сквозь стену не дует */
	@GameTest(template = EMPTY_STRUCTURE, batch = "slaviki_comfort_fan", timeoutTicks = 900)
	public void fanSpreadsHeat(GameTestHelper test) {
		ServerLevel level = test.getLevel();
		network(level);
		BlockPos fan = test.absolutePos(new BlockPos(2, 90, 2)), generator = fan.offset(0, 0, 6), heater = fan.offset(-2, 0, 0);
		BlockPos near = fan.east(2), far = fan.east(7), side = fan.north(4);
		ServerPlayer player = player(test, fan);
		stand(level, fan, Things.FAN.defaultBlockState().setValue(FanBlock.FACING, Direction.EAST));
		stand(level, heater, Things.HEATER.defaultBlockState());
		use(player, fan);
		test.assertTrue(!lit(level, fan) && !FanBlock.blows(level, near), "без тока дует");
		power(level, player, generator);
		test.runAfterDelay(200, () -> {
			test.assertTrue(lit(level, fan) && level.getBlockState(fan).getValue(FanBlock.POWER) == 1, "холодный вентилятор не на первой ступени: " + level.getBlockState(fan));
			test.assertTrue(FanBlock.blows(level, near) && !FanBlock.blows(level, far), "без тепла достаёт не туда");
			use(player, heater);
			test.assertTrue(!FanBlock.blows(level, far), "разогнался мгновенно");
		});
		test.runAfterDelay(650, () -> {
			test.assertTrue(level.getBlockState(fan).getValue(FanBlock.POWER) >= 3 && FanBlock.blows(level, fan.east(5)), "тепло не разносит: " + level.getBlockState(fan));
			test.assertTrue(!FanBlock.blows(level, side) && !FanBlock.blows(level, fan.west(1)), "дует вбок или назад");
			level.setBlock(fan.east(3), Blocks.STONE.defaultBlockState(), 3);
			test.assertTrue(!FanBlock.blows(level, fan.east(5)) && FanBlock.blows(level, near), "дует сквозь стену");
			level.setBlock(generator, Blocks.AIR.defaultBlockState(), 3);
		});
		test.runAfterDelay(880, () -> {
			test.assertTrue(!lit(level, fan) && !FanBlock.blows(level, near), "тока нет, а дует");
			level.destroyBlock(fan, true);
			test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(fan).inflate(4)).stream().anyMatch(e -> e.getItem().is(Things.FAN_ITEM)), "не выпал");
			level.setBlock(fan.east(3), Blocks.AIR.defaultBlockState(), 3);
			clear(level, fan, heater, generator);
			leave(test, player);
			test.succeed();
		});
	}
}
